package net.sprocketgames.mainframe.hardware.display;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.CpuLifecycle;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.hardware.wiring.CableRoutes;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.runtime.ControlEndpoint;

/** Dedicated display links. A bus fans out physical links; a graphics module owns the screen slots. */
public final class DisplaySystem {
    public enum Metric { POWER, TEMPERATURE, PROCESSING, RULE_CAPACITY, SENSOR, HISTORY, UNASSIGNED }
    public record PanelInfo(BlockPos panel, int width, int height, Metric metric,UUID board,UUID primary,DisplayProfile profile,int displayNumber) {
        public String name(){
            return profile.name().isBlank()?net.minecraft.network.chat.Component.translatable("mainframe.station.display_default",displayNumber).getString():profile.name();
        }
    }
    record Device(BlockPos anchor, int width, int height, List<BlockPos> members) {
        boolean terminal() { return width == 0; }
    }
    record Key(ServerLevel world, BlockPos pos) {}
    record Chunk(ServerLevel world, int x, int z) {
        Chunk(ServerLevel world, BlockPos pos) { this(world,pos.getX() >> 4,pos.getZ() >> 4); }
    }
    static final Map<Chunk,Set<Gpu>> watches = new HashMap<>();
    private static final Map<Key,Set<Gpu>> output = new HashMap<>();
    private static final Map<CpuEntity,List<Gpu>> machines = new HashMap<>();
    private static final LinkedHashSet<Gpu> queue = new LinkedHashSet<>();
    private static final Map<UUID,Integer> requests = new HashMap<>();

    private DisplaySystem() {}
    static void install(IEventBus bus) {
        CpuLifecycle.listen(DisplaySystem::formed, DisplaySystem::remove);
        AdvancedNetwork.displayRoute(DisplaySystem::atTerminal);
        NeoForge.EVENT_BUS.addListener(DisplaySystem::tick);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,DisplaySystem::usePanel);
        NeoForge.EVENT_BUS.addListener((BlockEvent.NeighborNotifyEvent e) -> changed(e));
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> changed(e));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e) -> chunk(e));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e) -> chunk(e));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {machines.clear(); output.clear(); watches.clear(); queue.clear(); requests.clear();});
        bus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToServer(DisplayPacket.Watch.TYPE,DisplayPacket.Watch.CODEC,(p,ctx) -> {
                    if (ctx.player() instanceof ServerPlayer actor) {
                        try (var access=AccessPolicy.interaction(actor)) { watch(actor,p); }
                    }
                }).playToServer(DisplayPacket.Touch.TYPE,DisplayPacket.Touch.CODEC,(p,ctx)->{
                    if(ctx.player() instanceof ServerPlayer player) {
                        try (var access=AccessPolicy.interaction(player)) { touch(player,p); }
                    }
                }).playToClient(DisplayPacket.Enlarge.TYPE,DisplayPacket.Enlarge.CODEC,(p,ctx)->PanelClient.enlarge(p.panel()))
                .playToClient(DisplayPacket.Reading.TYPE,DisplayPacket.Reading.CODEC,(p,ctx) -> PanelClient.receive(p)));
    }
    static boolean connects(BlockState state) {
        var b = state.getBlock();
        return HardwareBlocks.part(state) == Part.GRAPHICS_OUTPUT || b == DisplayRegistration.BUS.get()
                || b instanceof net.sprocketgames.mainframe.hardware.wiring.DisplayJunctionBlock
                || b == DisplayRegistration.CABLE.get() || b == DisplayRegistration.PANEL.get() || HardwareBlocks.isTerminal(b)
                || CableRoutes.displaySocket(state);
    }
    public static boolean panelPermits(ServerLevel level,BlockPos p,UUID actor) {
        return !(level.getBlockEntity(p) instanceof PanelEntity tile) || AccessPolicy.canUse(tile.owner,actor);
    }
    public static void wiringChanged(ServerLevel level,BlockPos pos) {
        var watching=watches.get(new Chunk(level,pos));
        if(watching!=null)for(var gpu:List.copyOf(watching))if(gpu.observed.contains(pos))gpu.invalidate();
    }
    public static void formed(CpuEntity cpu) {
        remove(cpu);
        if (!(cpu.getLevel() instanceof ServerLevel level) || cpu.formation() == null) return;
        var list = new ArrayList<Gpu>();
        cpu.formation().graphicsControllers().forEach((point,count) -> {
            var gpu = new Gpu(level,cpu,new BlockPos(point.x(),point.y(),point.z()),count);
            var card = cpu.formation().inspection().cards().get(point);
            if (card != null && card.valid()) {
                card.displayOutputs().forEach((socket, faces) ->
                        gpu.sockets.put(new BlockPos(socket.x(), socket.y(), socket.z()), faces));
            }
            list.add(gpu); queue.add(gpu);
        });
        if (!list.isEmpty()) machines.put(cpu,list);
    }
    public static void remove(CpuEntity cpu) {
        var list = machines.remove(cpu);
        if (list == null) return;
        for (var gpu : list) { gpu.clear(); queue.remove(gpu); }
    }
    public static String connectionFault(CpuEntity cpu, UUID viewer) {
        for (var controller : machines.getOrDefault(cpu,List.of())) {
            String fault=connectionFault(controller,viewer);
            if (fault!=null) return fault;
        }
        return null;
    }
    private static String connectionFault(Gpu card,UUID viewer){
        if(!routeAllowed(card,viewer))return "disconnected";
        return card.status.equals("ready") || card.status.equals("checking") ? null : card.status;
    }

    public record CardDisplays(String fault,int waiting) {}
    public static CardDisplays cardDisplays(CpuEntity cpu,BlockPos anchor,UUID viewer){
        for(var card:machines.getOrDefault(cpu,List.of()))if(card.pos.equals(anchor)){
            String fault=connectionFault(card,viewer);
            return new CardDisplays(fault,fault==null?card.pending:0);
        }
        return new CardDisplays(null,0);
    }

    public record Usage(int assigned,int waiting,boolean ready) {}
    public static Usage usage(CpuEntity cpu,UUID actor){
        int assigned=0,waiting=0;
        var controllers=machines.getOrDefault(cpu,List.of());
        boolean ready=controllers.size()==cpu.formation().graphicsControllers().size();
        for(var gpu:controllers){
            if(!gpu.status.equals("ready") || !routeAllowed(gpu,actor))return new Usage(0,0,false);
            assigned+=gpu.devices.size();
            waiting+=gpu.pending;
        }
        return new Usage(assigned,waiting,ready);
    }
    private static void changed(BlockEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        var watching = watches.get(new Chunk(level,e.getPos()));
        if (watching != null) for (var gpu : List.copyOf(watching)) if (gpu.observed.contains(e.getPos())) gpu.invalidate();
    }
    private static void chunk(ChunkEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        var cp = e.getChunk().getPos();
        var watching = watches.get(new Chunk(level,cp.getMinBlockX() >> 4,cp.getMinBlockZ() >> 4));
        if (watching != null) for (var gpu : List.copyOf(watching)) gpu.invalidate();
    }
    private static void tick(ServerTickEvent.Post e) {
        requests.clear();
        int budget = 256;
        while (budget > 0 && !queue.isEmpty()) {
            var gpu = queue.removeFirst();
            if (gpu.scan == null) { gpu.clear(); gpu.scan = new DisplayScan(gpu); }
            budget -= gpu.scan.advance(Math.min(64,budget));
            if (!gpu.scan.done) queue.addLast(gpu);
            else {
                gpu.finish(gpu.scan);
                gpu.scan = null;
            }
        }
    }
    public static CpuEntity atTerminal(ServerLevel level, BlockPos pos, UUID actor) {
        var cpu = linkedTerminal(level,pos,actor);
        return cpu != null && PowerSystem.canRun(level,cpu.getBlockPos()) ? cpu : null;
    }
    public static boolean terminalOnBranchedRoute(ServerLevel level,BlockPos pos,UUID actor){
        var watching=watches.get(new Chunk(level,pos));
        if(watching==null || !AccessPolicy.allowed(level,pos,actor)
                || !(level.getBlockEntity(pos) instanceof CpuEntity terminal)
                || !AccessPolicy.canUse(terminal.ownerId(),actor))return false;
        return watching.stream().anyMatch(gpu->gpu.status.equals("branch") && gpu.observed.contains(pos) && routeAllowed(gpu,actor));
    }
    /** A usable physical route can be identified even while its CPU has no power. */
    public static CpuEntity linkedTerminal(ServerLevel level, BlockPos pos, UUID actor) {
        var gpu = linked(level,pos,actor);
        if (gpu == null || !gpu.assigned.get(pos).terminal()) return null;
        return level.getBlockEntity(pos) instanceof CpuEntity terminal && AccessPolicy.canUse(terminal.ownerId(),actor) ? gpu.cpu : null;
    }
    private static Gpu reachable(ServerLevel level, BlockPos pos, UUID actor) {
        var gpu = linked(level,pos,actor);
        return gpu != null && PowerSystem.canRun(level,gpu.cpu.getBlockPos()) ? gpu : null;
    }
    private static Gpu linked(ServerLevel level, BlockPos pos, UUID actor) {
        var links = output.get(new Key(level,pos));
        if (links == null || links.size() != 1 || !AccessPolicy.allowed(level,pos,actor)) return null;
        var gpu = links.iterator().next();
        return routeAllowed(gpu,actor)?gpu:null;
    }
    private static boolean routeAllowed(Gpu gpu,UUID actor){
        var level=gpu.level;
        if (!AccessPolicy.allowed(level,gpu.pos,actor) || !AccessPolicy.allowed(level,gpu.cpu.getBlockPos(),actor) || !AccessPolicy.canUse(gpu.cpu.ownerId(),actor)) return false;
        for(var link:gpu.links)if(!link.valid(level,actor))return false;
        for(var sample:gpu.routeChunks.values())if(!AccessPolicy.allowed(level,sample,actor))return false;
        // The display must still be a working physical route for the computer itself.
        try (var access=AccessPolicy.automation()) {
            for(var link:gpu.links)if(!link.valid(level,gpu.cpu.ownerId()))return false;
            for(var sample:gpu.routeChunks.values())if(!AccessPolicy.allowed(level,sample,gpu.cpu.ownerId()))return false;
        }
        return true;
    }
    public static List<PanelInfo> panels(ServerLevel level, BlockPos terminal, UUID actor) {
        var cpu = atTerminal(level,terminal,actor);
        return cpu == null ? List.of() : panels(cpu, actor);
    }
    public static List<BlockPos> assignedTerminals(CpuEntity cpu, UUID actor) {
        var result=new ArrayList<BlockPos>();
        for(var gpu:machines.getOrDefault(cpu,List.of())){
            for(var device:gpu.devices){
                var pos=device.anchor();
                if(device.terminal() && gpu.level.hasChunkAt(pos) && linkedTerminal(gpu.level,pos,actor)==cpu)
                    result.add(pos);
            }
        }
        return result;
    }
    public static List<PanelInfo> panels(CpuEntity cpu, UUID actor) {
        var result = new ArrayList<PanelInfo>();
        for (var gpu : machines.getOrDefault(cpu,List.of())) {
            for (var device : gpu.devices) {
                if (device.terminal() || !gpu.level.hasChunkAt(device.anchor()) || reachable(gpu.level,device.anchor(),actor) != gpu) continue;
                if (gpu.level.getBlockEntity(device.anchor()) instanceof PanelEntity panel && AccessPolicy.canUse(panel.owner,actor))
                    result.add(new PanelInfo(device.anchor(),device.width(),device.height(),panel.metric,panel.current(),panel.board,panel.profile,panel.displayNumber));
            }
        }
        return List.copyOf(result);
    }
    public static boolean configurePanel(ServerLevel level, BlockPos terminal, UUID actor, BlockPos panel, Metric metric) {
        return configurePanel(atTerminal(level,terminal,actor),actor,panel,metric);
    }
    public static boolean configurePanel(CpuEntity cpu, UUID actor, BlockPos panel, Metric metric) {
        return configureChannel(cpu,actor,panel,metric,null);
    }
    public static boolean configureChannel(CpuEntity cpu, UUID actor, BlockPos panel, Metric metric, HistoryLog.Channel channel) {
        if (cpu == null || metric == null || !(cpu.getLevel() instanceof ServerLevel level)) return false;
        var gpu = reachable(level,panel,actor);
        if (gpu == null || gpu.cpu != cpu) return false;
        if (metric == Metric.SENSOR || metric == Metric.HISTORY) {
            if (sensor(cpu,actor,channel) == null || metric == Metric.HISTORY && cpu.storageCapacity(actor) <= 0) return false;
        } else if (channel != null) return false;
        var device = gpu.assigned.get(panel);
        if (device.terminal()) return false;
        for (var pos : device.members()) if (!AccessPolicy.allowed(level,pos,actor)
                || !(level.getBlockEntity(pos) instanceof PanelEntity tile) || !AccessPolicy.canUse(tile.owner,actor)) return false;
        for (var pos : device.members()) ((PanelEntity)level.getBlockEntity(pos)).configure(metric,channel);
        return true;
    }
    public static boolean settings(CpuEntity cpu,UUID actor,BlockPos pos,DisplayProfile change){
        return settings(cpu,actor,pos,change,null,false);
    }
    public static boolean configure(CpuEntity cpu,UUID actor,BlockPos pos,DisplayProfile.Configuration configuration){
        return settings(cpu,actor,pos,configuration.profile(),configuration.board(),true);
    }
    private static boolean settings(CpuEntity cpu,UUID actor,BlockPos pos,DisplayProfile change,UUID primary,boolean updateAssignment){
        if(change==null || !(cpu.getLevel() instanceof ServerLevel world) || !world.hasChunkAt(pos)
                || updateAssignment && primary!=null && cpu.controlRoom.get(primary)==null)return false;
        var gpu=reachable(world,pos,actor);
        if(gpu==null || gpu.cpu!=cpu || gpu.assigned.get(pos).terminal())return false;
        var device=gpu.assigned.get(pos);
        var members=device.members();
        for(var at:members)if(!world.hasChunkAt(at) || !AccessPolicy.allowed(world,at,actor) ||
                !(world.getBlockEntity(at) instanceof PanelEntity tile) || !AccessPolicy.canUse(tile.owner,actor))return false;
        var current=((PanelEntity)world.getBlockEntity(device.anchor())).profile;
        if(current.revision()!=change.revision() ||
                change.playlist().stream().anyMatch(id->!current.playlist().contains(id) && cpu.controlRoom.get(id)==null))return false;
        if(change.playlist().size()>Math.max(current.playlist().size(),net.sprocketgames.mainframe.runtime.NetworkConfig.controlRoom().playlist()))return false;
        var saved=change.saved(change.revision()+1,world.getGameTime());
        for(var at:members){
            var tile=(PanelEntity)world.getBlockEntity(at);
            tile.profile=saved;
            if(updateAssignment){
                tile.board=primary;
                tile.metric=Metric.UNASSIGNED;
                tile.channel=null;
            }
            tile.setChanged();
        }
        return true;
    }
    public static boolean assign(CpuEntity cpu,UUID actor,BlockPos panel,UUID board){
        if(board!=null && cpu.controlRoom.get(board)==null || !configurePanel(cpu,actor,panel,Metric.UNASSIGNED))return false;
        var level=(ServerLevel)cpu.getLevel();
        var gpu=reachable(level,panel,actor);
        if(gpu==null)return false;
        for(var pos:gpu.assigned.get(panel).members()){
            var tile=(PanelEntity)level.getBlockEntity(pos);tile.board=board;tile.setChanged();
        }
        return true;
    }
    private static ControlEndpoint sensor(CpuEntity cpu, UUID actor, HistoryLog.Channel channel) {
        if (channel == null) return null;
        var network = AdvancedNetwork.forCpu(cpu);
        var sensor = network == null ? null : network.endpoint(channel.device(),true,actor);
        return sensor != null && sensor.measurements(actor).contains(channel.input()) ? sensor : null;
    }
    private static void watch(ServerPlayer actor, DisplayPacket.Watch watch) {
        ServerLevel world = (ServerLevel)actor.level();
        if (requests.merge(actor.getUUID(),1,Integer::sum) > 12 || actor.distanceToSqr(watch.panel().getCenter()) > 48*48) return;
        var gpu = reachable(world,watch.panel(),actor.getUUID());
        if (gpu == null){clearWatch(actor,watch);return;}
        var device = gpu.assigned.get(watch.panel());
        if (device.terminal() || !AccessPolicy.allowed(world,device.anchor(),actor.getUUID())
                || !(world.getBlockEntity(device.anchor()) instanceof PanelEntity tile) || !AccessPolicy.canUse(tile.owner,actor.getUUID())){clearWatch(actor,watch);return;}
        var board = tile.current();
        var data = board == null ? dashboard(gpu.cpu,tile,actor.getUUID()) : new Dashboard(0,0,false,-1,List.of());
        PacketDistributor.sendToPlayer(actor,new DisplayPacket.Reading(watch.panel(),watch.token(),device.anchor(),device.width(),device.height(),
                tile.metric,data.value(),data.maximum(),data.available(),data.input(),data.graph(),picture(gpu.cpu,tile,board,actor.getUUID())));
    }
    private static void clearWatch(ServerPlayer actor,DisplayPacket.Watch watch){
        PacketDistributor.sendToPlayer(actor,new DisplayPacket.Reading(watch.panel(),watch.token(),watch.panel(),0,0,Metric.UNASSIGNED,0,0,false,-1,List.of(),""));
    }
    public static boolean isPanel(BlockState state){return state.getBlock() instanceof DisplayPanelBlock;}
    private static void usePanel(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event){
        if(!HardwareBlocks.mainHandClick(event) || !event.getLevel().hasChunkAt(event.getPos()) ||
                !(event.getLevel().getBlockEntity(event.getPos()) instanceof PanelEntity panel))return;
        boolean settings=event.getEntity().isShiftKeyDown();
        if(settings ? !HardwareBlocks.bothHandsEmpty(event.getEntity()) : !HardwareBlocks.menuClick(event,panel.getBlockState()))return;
        if(settings && event.getEntity() instanceof ServerPlayer player){
            net.sprocketgames.mainframe.terminal.StationRoom.openPanel(player,event.getPos());
        }else if(!settings && event.getLevel().isClientSide()){
            PanelClient.click(panel);
        }
        HardwareBlocks.consumeClick(event);
    }
    public static BlockPos anchor(ServerLevel world,BlockPos pos,UUID actor){
        var gpu=reachable(world,pos,actor);return gpu==null?null:gpu.assigned.get(pos).anchor();
    }
    public static AdvancedNetwork panelNetwork(ServerLevel level,BlockPos pos,UUID actor){
        if(!level.hasChunkAt(pos))return null;
        var gpu=reachable(level,pos,actor);
        if(gpu==null || gpu.assigned.get(pos).terminal() || !panelPermits(level,pos,actor))return null;
        return AdvancedNetwork.forViewer(gpu.cpu,actor);
    }
    private static void touch(ServerPlayer player,DisplayPacket.Touch touch){
        var level=(ServerLevel)player.level();var actor=player.getUUID();var pos=touch.panel();
        if(requests.merge(actor,1,Integer::sum)>12 || player.isSpectator() || !level.hasChunkAt(pos) ||
                player.distanceToSqr(pos.getCenter())>Math.pow(player.blockInteractionRange()+1,2))return;
        var hit=player.pick(player.blockInteractionRange(),1,false);
        if(!(hit instanceof net.minecraft.world.phys.BlockHitResult block) || hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK ||
                !level.hasChunkAt(block.getBlockPos()))return;
        var gpu=reachable(level,pos,actor);if(gpu==null)return;
        var screen=gpu.assigned.get(pos);
        if(screen.terminal() || !screen.members().contains(block.getBlockPos()) || !AccessPolicy.allowed(level,block.getBlockPos(),actor)
                || !panelPermits(level,block.getBlockPos(),actor) || !AccessPolicy.allowed(level,screen.anchor(),actor) ||
                !(level.getBlockEntity(screen.anchor()) instanceof PanelEntity tile) || !AccessPolicy.canUse(tile.owner,actor))return;
        var board=gpu.cpu.controlRoom.get(tile.current());
        if(board==null || !board.id().equals(touch.board()) || board.revision()!=touch.revision() ||
                tile.profile.revision()!=touch.profile()){
            if(!touch.fullscreen())PacketDistributor.sendToPlayer(player,new DisplayPacket.Enlarge(pos));
            return;
        }
        double width=screen.width()-.19,height=screen.height()-.12;
        var map=tile.profile.mapping(width,height,board.width(),board.height());
        double x=touch.x(),y=touch.y();
        if(!touch.fullscreen()){
            var facing=tile.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
            var delta=hit.getLocation().subtract(screen.anchor().getCenter());
            var horizontal=DisplayPanelBlock.horizontal(facing);var vertical=DisplayPanelBlock.vertical(facing);
            x=((delta.x*horizontal.getStepX()+delta.y*horizontal.getStepY()+delta.z*horizontal.getStepZ()+.405)-map.x())/map.sx();
            y=((.445-delta.x*vertical.getStepX()-delta.y*vertical.getStepY()-delta.z*vertical.getStepZ())-map.y())/map.sy();
            if(block.getDirection()!=facing){x=-1;y=-1;}
        }
        int action=map.contains(x,y)?board.commandAt(x,y):-1;
        if(action<0 || !tile.profile.interactive()){
            if(!touch.fullscreen())PacketDistributor.sendToPlayer(player,new DisplayPacket.Enlarge(pos));
            return;
        }
        var network=AdvancedNetwork.forCpu(gpu.cpu);
        if(network==null || !net.sprocketgames.mainframe.runtime.RoutedControl.widget(network,board,action,actor))
            net.sprocketgames.mainframe.runtime.PlayerFeedback.actionBar(player,"mainframe.station.bindings");
    }
    private static String picture(CpuEntity cpu,PanelEntity panel,UUID boardId,UUID actor){
        if(boardId==null)return "";
        var board=cpu.controlRoom.get(boardId);var network=AdvancedNetwork.forViewer(cpu,actor);
        if(board==null || network==null)return "null";
        return net.sprocketgames.mainframe.hardware.ControlRoomLibrary.picture(board,network.dashboardValues(board.id(),actor),panel.profile,network.chartWidgets(board,actor));
    }
    public record Dashboard(long value, int maximum, boolean available, int input, List<HistoryLog.Point> graph) {}
    public static Dashboard readPanel(CpuEntity cpu, UUID actor, BlockPos position) {
        if(cpu == null || !(cpu.getLevel() instanceof ServerLevel world)) return null;
        var gpu = reachable(world,position,actor);
        if(gpu == null || gpu.cpu != cpu) return null;
        var device = gpu.assigned.get(position);
        if(device.terminal() || !AccessPolicy.allowed(world,device.anchor(),actor)
                || !(world.getBlockEntity(device.anchor()) instanceof PanelEntity tile) || !AccessPolicy.canUse(tile.owner,actor)) return null;
        return dashboard(cpu,tile,actor);
    }
    private static Dashboard dashboard(CpuEntity cpu, PanelEntity tile, UUID actor) {
        if (tile.metric == Metric.UNASSIGNED) return new Dashboard(0,0,false,-1,List.of());
        var power = PowerSystem.status(cpu);
        if (tile.metric == Metric.HISTORY || tile.metric == Metric.SENSOR) {
            var network = AdvancedNetwork.forCpu(cpu);
            if (network == null || tile.channel == null) return new Dashboard(0,0,false,-1,List.of());
            int input = tile.channel.input().ordinal();
            if (tile.metric == Metric.HISTORY) {
                var samples = network.recent(tile.channel,32,actor);
                var last = samples.isEmpty() ? null : samples.getLast();
                return new Dashboard(last == null ? 0 : last.value(),0,last != null && last.available(),input,samples);
            }
            var sample = network.inspectSample(tile.channel.device(),tile.channel.input(),tile.channel.resource(),actor);
            return new Dashboard(sample.value(),0,sample.available(),input,List.of());
        }
        int value = switch (tile.metric) {
            case POWER -> power.supplied();
            case TEMPERATURE -> (int)Math.round(power.temperature());
            case PROCESSING -> power.workDone();
            case RULE_CAPACITY -> cpu.formation().memoryMb();
            default -> throw new IllegalStateException("Unexpected metric");
        };
        int limit = switch (tile.metric) { case POWER -> power.deliveryLimit(); case PROCESSING -> power.workLimit(); default -> 0; };
        return new Dashboard(value,limit,true,-1,List.of());
    }

    public static net.minecraft.world.phys.AABB locateBounds(net.minecraft.world.level.BlockGetter level,BlockPos anchor,int width,int height){
        var state=level.getBlockState(anchor);
        if(!(state.getBlock() instanceof DisplayPanelBlock) || width<1 || width>8 || height<1 || height>8)return null;
        var shape=state.getShape(level,anchor).bounds();
        var face=state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
        var far=anchor.relative(DisplayPanelBlock.horizontal(face),width-1).relative(DisplayPanelBlock.vertical(face),1-height);
        return shape.move(anchor.getX(),anchor.getY(),anchor.getZ()).minmax(shape.move(far.getX(),far.getY(),far.getZ())).inflate(.015);
    }

    private static void assignDisplayNumbers(CpuEntity cpu,ServerLevel level){
        var anchors=new java.util.TreeSet<BlockPos>();
        for(var gpu:machines.getOrDefault(cpu,List.of()))
            for(var device:gpu.devices)if(!device.terminal())anchors.add(device.anchor());
        for(var pos:anchors){
            if(!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof PanelEntity panel)
                    || !AccessPolicy.teammate(panel.owner,cpu.ownerId()) || !AccessPolicy.allowed(level,pos,cpu.ownerId()))continue;
            int number=net.sprocketgames.mainframe.hardware.AssemblyIdentity.number(cpu,"display",pos);
            if(panel.displayNumber!=number){
                panel.displayNumber=number;
                panel.setChanged();
            }
        }
    }

    static final class Gpu {
        final ServerLevel level;
        final CpuEntity cpu;
        final BlockPos pos;
        final int capacity;
        final Map<BlockPos,Integer> sockets = new HashMap<>();
        final Set<BlockPos> observed = new HashSet<>();
        final Set<Chunk> watched = new HashSet<>();
        final Map<Chunk,BlockPos> routeChunks = new HashMap<>();
        final Set<CableRoutes.Link> links = new HashSet<>();
        final Map<BlockPos,Device> assigned = new HashMap<>();
        final List<Device> devices = new ArrayList<>();
        final Set<BlockPos> previous = new HashSet<>();
        String status = "checking";
        int pending;
        DisplayScan scan;
        Gpu(ServerLevel level, CpuEntity cpu, BlockPos pos, int capacity) {
            this.level=level; this.cpu=cpu; this.pos=pos; this.capacity=capacity;
        }
        void observe(BlockPos p) {
            observed.add(p);
            var chunk = new Chunk(level,p);
            if (watched.add(chunk)) watches.computeIfAbsent(chunk,k->new HashSet<>()).add(this);
        }
        void invalidate() {
            if (!devices.isEmpty()) {
                previous.clear();
                for (var d : devices) previous.add(d.anchor());
            }
            clear(); scan=null; status="checking"; queue.add(this);
        }
        void clear() {
            for (var pos : assigned.keySet()) {
                var key = new Key(level,pos);
                var links = output.get(key);
                if (links != null) { links.remove(this); if (links.isEmpty()) output.remove(key); }
            }
            for (var k : watched) { var set = watches.get(k); if (set != null) { set.remove(this); if(set.isEmpty()) watches.remove(k); } }
            watched.clear(); observed.clear(); routeChunks.clear(); links.clear(); assigned.clear(); devices.clear(); pending=0;
        }
        void finish(DisplayScan completed) {
            status = completed.status;
            if (!completed.valid) return;
            var found = completed.found;
            found.sort(Comparator.comparing((Device d) -> !previous.contains(d.anchor())).thenComparing(Device::anchor));
            for (Device d : found) {
                if (devices.size() >= capacity) { pending++; continue; }
                devices.add(d);
                for (var member : d.members()) {
                    assigned.put(member,d);
                    output.computeIfAbsent(new Key(level,member),k->new HashSet<>()).add(this);
                }
            }
            assignDisplayNumbers(cpu,level);
        }
    }
}
