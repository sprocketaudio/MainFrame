package net.sprocketgames.mainframe.terminal;

import net.sprocketgames.mainframe.watch.Abilities;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.runtime.WirelessBridges;
import com.google.gson.Gson;
import net.sprocketgames.mainframe.hardware.AssemblyIdentity;
import net.sprocketgames.mainframe.hardware.AssemblyLocation;
import net.sprocketgames.mainframe.runtime.NetworkConfig;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.SaveResult;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.sprocketgames.mainframe.manufacturing.ManufacturingService;
import net.sprocketgames.mainframe.manufacturing.MachineBlock;
import net.sprocketgames.mainframe.manufacturing.MachineAttachment;
import net.sprocketgames.mainframe.manufacturing.MachineInventory;
import net.sprocketgames.mainframe.hardware.MiningService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import static net.sprocketgames.mainframe.terminal.WirelessPairing.paired;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.core.ProgramBook;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.CpuLifecycle;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.hardware.display.DisplaySystem;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.runtime.ControlEndpoint;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;
import net.sprocketgames.mainframe.runtime.RoutedControl;

public final class StationRoom {
    static final Gson JSON = new Gson();
    private static final int DIRECTORY_BATCH=48;
    private static final int LOG_PAGE=64, DISPLAY_PAGE=16;
    private static final Map<UUID,Session> OPEN = new HashMap<>();

    public static boolean remoteDesktop(ServerPlayer player){
        var session=OPEN.get(player.getUUID());
        return session!=null && session.remote;
    }
    private static final Map<UUID,String> TABLET_STATE = new HashMap<>();
    private record Located(Session session,ServerLevel world,UUID device,boolean sensor,boolean platter,BlockPos pos,long expires,
                           String pinnedOrder) {}
    private record AssemblyMarker(ServerLevel world,List<BlockPos> chunks,long expires,Session session){}
    private static final Map<UUID,AssemblyMarker> ASSEMBLY_MARKERS=new HashMap<>();
    private static final Map<UUID,Located> LOCATED=new HashMap<>();
    private static final class Session {
        final UUID ticket = UUID.randomUUID(),previewTicket=UUID.randomUUID();
        final UUID draftTicket=UUID.randomUUID();
        UUID recipeDevice;
        final Map<Integer,LogicProgram.Output> draftRecipes=new HashMap<>();
        Board draftPreview;
        BlockPos previewPanel;
        final ServerLevel level;
        final BlockPos terminal;
        final UUID computer;
        boolean remote,panelSession,localMachine;
        final ProductionSession industry=new ProductionSession();
        final OrderChannel orders=new OrderChannel();
        MachineInventory inventory;
        FloppyInventory floppy;
        StationPacket.MachineSlots lastMachineSlots;
        ProductionView.MachineDetail machineDetail;
        List<StationPacket.Work> lastMachineWork=List.of();
        long inventoryTick=-1;
        int inventoryClicks;
        UUID localSensor,inspectedBridge;
        boolean localBridge;
        int nextDevice, programPage;
        List<AdvancedNetwork.Entry> deviceSources=List.of();
        int loggingPage,displayPage;
        LoggerDirectory loggerDirectory;
        String displaySort="name";
        boolean displayDescending;
        String previewBoard="";
        String loggingSearch="";
        UUID selected;
        UUID selectedPort,dashboard,chart;
        long plotEnd=-1,followEnd;
        StationView.Plot previousPlot;
        int detailSeries=-1;
        long detailFrom,detailTo;
        int range;
        String searchText="";
        String directorySort="";
        ProcessReport.Query processQuery=ProcessReport.Query.initial();
        DeviceCapability directoryFilter=DeviceCapability.ALL;
        int directoryStart,scan,views;
        long lastRead=-1;
        boolean directoryOpen,rechecking;
        final java.util.LinkedHashMap<String,AdvancedNetwork.Entry> known=new java.util.LinkedHashMap<>();
        final java.util.Map<AdvancedNetwork.Entry,StationView.Device> matches=new java.util.HashMap<>();
        UUID inspected;
        boolean inspectingSensor;
        StarterRule.Input preview;
        String previewResource="";
        long lastEdit = -1, lastNotice = -1, lastProduction = -10, expires;
        int windowRequest, lastUnavailableRequest;
        String notice = "";
        String folder="";
        HistoryLog.Channel channel,datasetAfter,lastDataset,searchCursor;
        String archiveQuery="";
        net.sprocketgames.mainframe.core.RecordingPool searchedPool;
        final List<HistoryLog.Channel> foundDatasets=new ArrayList<>();
        boolean searchFinished,searchingChartSources;
        HistoryLog.Channel chartAfter;
        long fillSampleAt=-1,fillTicks;
        int fillCount,fillCapacity;
        void resetArchive(HistoryLog.Channel after){
            datasetAfter=after;searchCursor=after;foundDatasets.clear();searchFinished=false;
        }
        AdvancedNetwork subscribed;
        void unsubscribe(){
            if(subscribed!=null){subscribed.previewDashboard(draftTicket,null,null);subscribed.subscribe(ticket,null);subscribed.subscribe(previewTicket,null);subscribed=null;}
        }
        boolean historic;
        Session(ServerLevel level, BlockPos terminal, UUID computer) {
            this.level = level; this.terminal = terminal.immutable(); this.computer = computer;
        }
    }
    private StationRoom() {}
    static void install(IEventBus bus) {
        OrderChannel.install(bus);
        bus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("3")
                .playToServer(StationPacket.Edit.ID,StationPacket.Edit.CODEC,(p,ctx) -> {
                    if (ctx.player() instanceof ServerPlayer player) {
                        try (var access=AccessPolicy.interaction(player)) { handle(player,p); }
                    }
                })
                .playToClient(StationPacket.Marker.ID,StationPacket.Marker.CODEC,(p,ctx)->
                        {
                    if(!p.boxes().isEmpty())net.sprocketgames.mainframe.hardware.wiring.DeviceMarker.showAssembly(p.dimension(),p.boxes());
                    else net.sprocketgames.mainframe.hardware.wiring.DeviceMarker.receive(p.visible(),p.dimension(),p.position(),p.width(),p.height());
                })
                .playToClient(StationPacket.View.ID,StationPacket.View.CODEC,(p,ctx) -> StationClient.receive(p))
                .playToClient(StationPacket.Production.ID,StationPacket.Production.CODEC,(p,ctx) -> StationClient.production(p))
                .playToClient(StationPacket.MachineWork.ID,StationPacket.MachineWork.CODEC,(p,ctx) -> StationClient.machineWork(p))
                .playToClient(StationPacket.Migration.ID,StationPacket.Migration.CODEC,(p,ctx) -> StationClient.migration(p))
                .playToClient(StationPacket.LoggerSources.ID,StationPacket.LoggerSources.CODEC,(p,ctx)->StationClient.loggerSources(p))
                .playToClient(StationPacket.FloppySlots.ID,StationPacket.FloppySlots.CODEC,(p,ctx)->StationClient.floppySlots(p))
                .playToClient(StationPacket.MachineSlots.ID,StationPacket.MachineSlots.CODEC,(p,ctx) -> StationClient.machineSlots(p))
                .playToServer(StationPacket.StockRecipe.ID,StationPacket.StockRecipe.CODEC,(p,ctx)->{
                    if(ctx.player() instanceof ServerPlayer player)try(var access=AccessPolicy.interaction(player)){
                        var s=OPEN.get(player.getUUID());
                        if(s==null || !s.localMachine || s.remote || s.inventory==null || !s.ticket.equals(p.session())
                                || !s.computer.equals(p.machine()) || !s.inventory.machineId().equals(p.machine())
                                || s.level.getGameTime()>s.expires || !s.inventory.stillValid(player))return;
                        s.inventory.transfer(p.request());
                        sendProduction(player,s,null,4096);
                    }
                })
                .playToServer(StationPacket.InventoryClick.ID,StationPacket.InventoryClick.CODEC,(p,ctx)->{
                    if(ctx.player() instanceof ServerPlayer player) {
                        try (var access=AccessPolicy.interaction(player)) { inventoryClick(player,p); }
                    }
                }));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,StationRoom::open);
        NeoForge.EVENT_BUS.addListener(StationRoom::tablet);
        NeoForge.EVENT_BUS.addListener(StationRoom::notifyTablet);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event)->{
            if(event.getEntity() instanceof ServerPlayer player){
                var session=OPEN.get(player.getUUID());
                if(session!=null && session.localMachine && session.machineDetail!=null
                        && player.level()==session.level && Abilities.menuRange(player,session.terminal)){
                    try(var access=AccessPolicy.interaction(player)){
                        if(session.inventory.stillValid(player))sendMachineWork(player,session);
                    }
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event)->{
            if(!(event.getEntity() instanceof ServerPlayer player) || (player.tickCount+player.getId())%10!=0)return;
            var id=player.getUUID();
            if(!OPEN.containsKey(id) && !LOCATED.containsKey(id) && !ASSEMBLY_MARKERS.containsKey(id))return;
            try (var access=AccessPolicy.interaction(player)) {
                checkMarker(player);
                var s=OPEN.get(id); if(s==null || s.remote)return;
                if(player.level()!=s.level || !Abilities.menuRange(player,s.terminal)){close(player);return;}
                if(s.localBridge){
                    if(localBridge(player,s)==null)close(player);
                    return;
                }
                if(s.localMachine){
                    if(!s.inventory.stillValid(player))close(player);
                    return;
                }
                var network=localSession(s,id);
                if(network==null)networkUnavailable(player,s);
                else if(!network.cpu().computerId().equals(s.computer))close(player);
                else if(s.rechecking){s.rechecking=false;send(player,s,network);}
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e)->{
            if(e.getEntity() instanceof ServerPlayer player)FloppyInventory.recover(player);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e)->{
            if(e.getEntity() instanceof ServerPlayer player){
                var session=OPEN.get(player.getUUID());
                if(session!=null && session.floppy!=null)replaceSession(player.getUUID(),null);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            replaceSession(e.getEntity().getUUID(),null); LOCATED.remove(e.getEntity().getUUID()); ASSEMBLY_MARKERS.remove(e.getEntity().getUUID()); TABLET_STATE.remove(e.getEntity().getUUID());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e)->
                e.getServer().getPlayerList().getPlayers().forEach(player->replaceSession(player.getUUID(),null)));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { OPEN.clear(); LOCATED.clear(); ASSEMBLY_MARKERS.clear(); TABLET_STATE.clear(); });
    }
    private static boolean canAccessHardware(ServerPlayer player,Session s,net.sprocketgames.mainframe.hardware.CpuEntity host){
        return !s.remote && host.advanced()!=null && host.getLevel()==player.level() && host.getBlockPos().equals(s.terminal);
    }
    private static BlockPos location(ServerPlayer player,Session s,AdvancedNetwork network,UUID id,boolean sensor){
        var endpoint=network.endpoint(id,sensor,player.getUUID());
        if(endpoint instanceof net.minecraft.world.level.block.entity.BlockEntity entity){
            return entity.getLevel()==player.level() && LoadedWorld.loaded((ServerLevel)player.level(),entity.getBlockPos())
                    && endpoint.inspectionVisible(player.getUUID())?entity.getBlockPos():null;
        }
        if(!sensor){
            var pad=network.recallPad(id,player.getUUID());
            if(pad!=null && pad.getLevel()==player.level())return pad.getBlockPos();
            var machine=network.machine(id,player.getUUID());
            if(machine!=null && machine.getLevel()==player.level())return machine.getBlockPos();
            var port=interfaceLocation(player,network,id);
            if(port!=null)return port;
        }
        var known=s.known.get((sensor?"sensor":"actuator")+id);
        return known!=null && known.dimension().equals(StationPlatform.dimension((ServerLevel)player.level()))
                && disconnected(player,s,network,known)!=null?known.pos():null;
    }
    private static BlockPos interfaceLocation(ServerPlayer player,AdvancedNetwork network,UUID id){
        var port=configurationPorts(network,player.getUUID()).get(id);
        return port instanceof net.minecraft.world.level.block.entity.BlockEntity block && block.getLevel()==player.level()
                && LoadedWorld.loaded((ServerLevel)player.level(),block.getBlockPos())?block.getBlockPos():null;
    }
    private static void showMarker(ServerPlayer player,Session s,UUID id,boolean sensor,BlockPos pos){
        showMarker(player,s,id,sensor,pos,0,0);
    }
    private static void showMarker(ServerPlayer player,Session s,UUID id,boolean sensor,BlockPos pos,int width,int height){
        showMarker(player,s,id,sensor,pos,width,height,false);
    }
    private static void showMarker(ServerPlayer player,Session s,UUID id,boolean sensor,BlockPos pos,int width,int height,boolean platter){
        var world=(ServerLevel)player.level();
        ASSEMBLY_MARKERS.remove(player.getUUID());
        LOCATED.put(player.getUUID(),new Located(s,world,id,sensor,platter,pos,world.getGameTime()+600,""));
        PacketDistributor.sendToPlayer(player,new StationPacket.Marker(true,StationPlatform.dimension(world),pos.asLong(),width,height));
    }
    /** Send only server-resolved outlines after authorizing the current viewer and dimension. */
    public static void sendAssemblyMarker(ServerPlayer player,List<AssemblyLocation.Box> boxes){
        if(!sendAssemblyMarker(player,boxes,null))clearMarker(player);
    }
    private static boolean sendAssemblyMarker(ServerPlayer player,List<AssemblyLocation.Box> boxes,Session session){
        var world=(ServerLevel)player.level();
        var chunks=new java.util.HashMap<net.minecraft.world.level.ChunkPos,BlockPos>();
        for(var box:boxes){
            var min=BlockPos.of(box.min());var max=BlockPos.of(box.max());
            for(int x=min.getX()>>4;x<=max.getX()>>4;x++)for(int z=min.getZ()>>4;z<=max.getZ()>>4;z++){
                var p=new BlockPos(Math.max(min.getX(),x<<4),min.getY(),Math.max(min.getZ(),z<<4));
                chunks.putIfAbsent(new net.minecraft.world.level.ChunkPos(x,z),p);
            }
        }
        if(boxes.isEmpty() || chunks.values().stream().anyMatch(p->!AccessPolicy.allowed(world,p,player.getUUID()))){
            return false;
        }
        LOCATED.remove(player.getUUID());
        ASSEMBLY_MARKERS.put(player.getUUID(),new AssemblyMarker(world,List.copyOf(chunks.values()),world.getGameTime()+600,session));
        PacketDistributor.sendToPlayer(player,new StationPacket.Marker(true,StationPlatform.dimension(world),boxes.getFirst().min(),0,0,boxes));
        return true;
    }
    private static void clearMarker(ServerPlayer player){
        LOCATED.remove(player.getUUID());
        ASSEMBLY_MARKERS.remove(player.getUUID());
        PacketDistributor.sendToPlayer(player,new StationPacket.Marker(false,"",0,0,0));
    }
    private static void locateResult(ServerPlayer player,Session session,boolean found,String success,String failure){
        if(!found)clearMarker(player);
        session.notice=found?success:failure;
    }
    private static void locateDevice(ServerPlayer player,Session session,UUID id,boolean sensor,BlockPos pos){
        if(pos!=null)showMarker(player,session,id,sensor,pos);
        locateResult(player,session,pos!=null,"located_device","locate_unavailable");
    }
    private static void checkMarker(ServerPlayer player){
        var assembly=ASSEMBLY_MARKERS.get(player.getUUID());
        if(assembly!=null){
            var world=assembly.world();
            var session=assembly.session();
            if(player.level()!=world || world.getGameTime()>=assembly.expires()
                    || assembly.chunks().stream().anyMatch(p->!AccessPolicy.allowed(world,p,player.getUUID()))
                    || session!=null && assemblyNetworkUnavailable(player,session))clearMarker(player);
            return;
        }
        var marker=LOCATED.get(player.getUUID());
        if(marker==null)return;
        var s=marker.session();
        if(player.level()!=marker.world() || marker.world().getGameTime()>=marker.expires()){clearMarker(player);return;}
        AdvancedNetwork network;
        if(s.remote){
            var tablet=heldTablet(player);var cpu=tablet.isEmpty()?null:paired(player,tablet);
            network=cpu==null?null:AdvancedNetwork.remote(cpu,player);
        }else network=localSession(s,player.getUUID());
        if(network==null || !network.cpu().computerId().equals(s.computer)){
            clearMarker(player);
        }else if(marker.platter()){
            if(!marker.pos().equals(MiningService.locate(network.cpu(),player.getUUID(),marker.device())))clearMarker(player);
        }else if(marker.device()==null){
            if(DisplaySystem.panelNetwork(marker.world(),marker.pos(),player.getUUID())!=network
                    || !marker.pos().equals(DisplaySystem.anchor(marker.world(),marker.pos(),player.getUUID())))clearMarker(player);
        }else if(!marker.pos().equals(location(player,s,network,marker.device(),marker.sensor()))){
            clearMarker(player);
        }
    }
    private static boolean assemblyNetworkUnavailable(ServerPlayer player,Session session){
        var cpu=session.remote?paired(player,heldTablet(player)):null;
        var network=session.remote?(cpu==null?null:AdvancedNetwork.remote(cpu,player)):localSession(session,player.getUUID());
        return network==null || !network.cpu().computerId().equals(session.computer)
                || !CpuLifecycle.structureAllowed(network.cpu(),player.getUUID());
    }
    public static void openPanel(ServerPlayer player,BlockPos pos){
        try (var access=AccessPolicy.interaction(player)) {
            var level=(ServerLevel)player.level();var network=DisplaySystem.panelNetwork(level,pos,player.getUUID());
            if(network==null)return;
            var s=new Session(level,pos,network.cpu().computerId());s.panelSession=true;s.previewPanel=DisplaySystem.anchor(level,pos,player.getUUID());s.views=64;
            replaceSession(player.getUUID(),s);send(player,s,network);
        }
    }
    private static AdvancedNetwork localSession(Session s,UUID actor){
        return s.localSensor!=null?AdvancedNetwork.atSensor(s.level,s.terminal,actor):s.panelSession?DisplaySystem.panelNetwork(s.level,s.terminal,actor):AdvancedNetwork.atTerminal(s.level,s.terminal,actor);
    }
    private static boolean wiringTool(ItemStack stack){
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("mainframe:wiring_tool");
    }
    private static void open(PlayerInteractEvent.RightClickBlock event) {
        var level=event.getLevel();var pos=event.getPos();
        if(!HardwareBlocks.mainHandClick(event) || !level.hasChunkAt(pos))return;
        var state=level.getBlockState(pos);
        boolean bridge=net.sprocketgames.mainframe.hardware.NetworkHardware.kind(state.getBlock())==net.sprocketgames.mainframe.runtime.WiredNetwork.Node.BRIDGE;
        boolean advanced=HardwareBlocks.advanced(state.getBlock());
        if(advanced && event.getEntity().isShiftKeyDown() && event.getItemStack().isEmpty()){
            HardwareBlocks.consumeClick(event);
            if(event.getEntity() instanceof ServerPlayer actor && level.getBlockEntity(pos) instanceof CpuEntity cpu){
                try(var interaction=AccessPolicy.interaction(actor)){
                    net.sprocketgames.mainframe.hardware.HardwareMenu.open(actor,cpu);
                }
            }
            return;
        }
        boolean attachment=MachineAttachment.part(state);
        boolean machine=attachment || state.getBlock() instanceof MachineBlock;
        if(machine && event.getItemStack().getItem() instanceof net.minecraft.world.item.BlockItem item
                && item.getBlock() instanceof MachineAttachment module
                && module.getStateForPlacement(new net.minecraft.world.item.context.BlockPlaceContext(
                        event.getEntity(),event.getHand(),event.getItemStack(),event.getHitVec()))!=null)return;
        boolean sensor=HardwareBlocks.sensor(state);
        boolean peripheral=sensor || HardwareBlocks.actuator(state);
        if(peripheral && (wiringTool(event.getEntity().getMainHandItem()) || wiringTool(event.getEntity().getOffhandItem())))return;
        if((!advanced && !bridge && !machine && !peripheral && !HardwareBlocks.isTerminal(state.getBlock())) || !HardwareBlocks.menuClick(event,state))return;
        HardwareBlocks.consumeClick(event);
        if(!(event.getEntity() instanceof ServerPlayer player) || !(level instanceof ServerLevel world))return;
        try (var access=AccessPolicy.interaction(player)) {
            if(bridge){
                if(world.getBlockEntity(pos) instanceof CpuEntity endpoint && WirelessBridges.accessible(endpoint,player.getUUID())){
                    var session=new Session(world,pos,endpoint.deviceId());
                    session.localBridge=true;session.inspectedBridge=endpoint.deviceId();
                    replaceSession(player.getUUID(),session);sendStandalone(player,session,endpoint);
                }
                return;
            }
            if(machine){
                if(attachment){
                    var assembly=MachineAttachment.connection(world,pos,player.getUUID());
                    if(assembly==null)return;
                    pos=assembly.host();
                }
                if(world.getBlockEntity(pos) instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity endpoint && !endpoint.readable()){
                    PlayerFeedback.actionBar(player,"mainframe.machine.unreadable");
                    return;
                }
                if(world.getBlockEntity(pos) instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity machineEntity
                        && !machineEntity.allowed(player.getUUID())){
                    PlayerFeedback.accessDenied(player);
                    return;
                }
                var inventory=ManufacturingService.inventory(player,pos);
                if(inventory==null || !inventory.stillValid(player))return;
                var id=inventory.machineId();
                var session=new Session(world,pos,id);
                session.localMachine=true;session.views=4096;session.industry.machine=id;session.inventory=inventory;
                replaceSession(player.getUUID(),session);sendLocalMachine(player,session);
                return;
            }
            if(peripheral){
                net.sprocketgames.mainframe.runtime.PeripheralConfig.open(player,world,pos,sensor);
                return;
            }
            var network=AdvancedNetwork.atTerminal(world,pos,player.getUUID());
            if(network==null)reportTerminalFailure(player,world,pos);
            else{
                var session=new Session(world,pos,network.cpu().computerId());
                replaceSession(player.getUUID(),session);send(player,session,network);
            }
        }
    }
    private static void reportTerminalFailure(ServerPlayer player, ServerLevel level, BlockPos pos) {
        var actor = player.getUUID();
        if (!AdvancedNetwork.mayUseTerminal(level,pos,actor)) {
            PlayerFeedback.accessDenied(player);
            return;
        }
        var cpu = level.getBlockEntity(pos) instanceof CpuEntity integrated && integrated.advanced()!=null
                ? integrated : DisplaySystem.linkedTerminal(level,pos,actor);
        if (cpu == null) {
            String key=DisplaySystem.terminalOnBranchedRoute(level,pos,actor)?"display_branch":"disconnected";
            player.sendSystemMessage(Component.translatable("mainframe.station."+key));
            return;
        }
        if (cpu.advanced()!=null || (CpuLifecycle.structureAllowed(cpu,actor) && CpuLifecycle.structureAllowed(cpu,cpu.ownerId()))) {
            var power = PowerSystem.status(cpu);
            if (!power.online()) {
                String reason=switch(PowerSystem.stopReason(cpu)){
                    case MEMORY -> "no_memory";
                    case DELIVERY -> "power_delivery";
                    case THERMAL -> "thermal_trip";
                    default -> power.supplied()==0 ? "no_power" : "insufficient_power";
                };
                PlayerFeedback.actionBar(player,"mainframe.station."+reason);
                return;
            }
        }
        player.sendSystemMessage(Component.translatable("mainframe.station.cpu_unavailable"));
    }
    private static ItemStack heldTablet(ServerPlayer player) {
        for(var hand:InteractionHand.values()) if(player.getItemInHand(hand).is(StationPlatform.TABLET.get())) return player.getItemInHand(hand);
        return ItemStack.EMPTY;
    }
    private static void tablet(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if(!event.getItemStack().is(StationPlatform.TABLET.get()))return;
        try (var access=AccessPolicy.interaction(player)) {
            var cpu=paired(player,event.getItemStack());var network=cpu==null?null:AdvancedNetwork.remote(cpu,player);
            if(network==null) player.sendSystemMessage(Component.translatable("mainframe.station.no_signal"));
            else {
                var s=new Session((ServerLevel)cpu.getLevel(),cpu.getBlockPos(),cpu.computerId());s.remote=true;
                replaceSession(player.getUUID(),s);send(player,s,network);
                if(player.level()!=s.level)net.sprocketgames.mainframe.hardware.MainframeMilestones.award(s.level,player.getUUID(),net.sprocketgames.mainframe.hardware.MainframeMilestones.ACROSS_THE_VOID);
            }
            event.setCancellationResult(InteractionResult.SUCCESS);event.setCanceled(true);
        }
    }
    private static void notifyTablet(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || Math.floorMod(player.level().getGameTime()+player.getUUID().hashCode(),80)!=0) return;
        var held=heldTablet(player);var id=player.getUUID();
        if(held.isEmpty() || StationPlatform.pairing(held).isEmpty()) {TABLET_STATE.remove(id);return;}
        try (var access=AccessPolicy.interaction(player)) {
            var cpu=paired(player,held);var network=cpu==null?null:AdvancedNetwork.remote(cpu,player);
            String state=network==null?"tablet_signal_lost":(PowerSystem.status(cpu).temperature()>=70?"hot":"tablet_signal_restored");
            String old=TABLET_STATE.put(id,state);
            if(old!=null && !old.equals(state)) PlayerFeedback.actionBar(player,"mainframe.station."+state);
        }
    }
    private static void handle(ServerPlayer player, StationPacket.Edit p) {
        Session s = OPEN.get(player.getUUID());
        if (s == null || !s.ticket.equals(p.session())) return;
        if (p.action() == StationPacket.Action.CLOSE) { replaceSession(player.getUUID(),null); return; }
        long now = s.level.getGameTime();
        if (now > s.expires || !s.remote && (s.level != player.level() || !Abilities.menuRange(player,s.terminal))) {
            close(player); return;
        }
        boolean productionLive=p.action()==StationPacket.Action.PRODUCTION_LIVE;
        if(productionLive && now-s.lastProduction<3)return;
        if(productionLive)s.lastProduction=now;
        boolean read=productionLive || p.action()==StationPacket.Action.RECIPE_TARGETS || p.action()==StationPacket.Action.NOTIFICATIONS_SYNC || p.action()==StationPacket.Action.REFRESH || p.action()==StationPacket.Action.DIRECTORY || p.action()==StationPacket.Action.INSPECT;
        // Reading a notice and opening its destination can arrive together.
        if(p.action()==StationPacket.Action.NOTIFICATION_READ || p.action()==StationPacket.Action.NOTIFICATIONS_CLEAR
                || p.action()==StationPacket.Action.NOTIFICATIONS_READ_ALL){
            if(s.lastNotice==now)return;
            s.lastNotice=now;
        }else if(read){
            // Retain selection changes even when a simultaneous refresh already used this tick's reply.
            if(p.action()==StationPacket.Action.RECIPE_TARGETS && p.page()>=0 && p.page()<LogicProgram.MAX_NODES){
                s.recipeDevice=p.target();
                if(net.sprocketgames.mainframe.core.TransferProfile.validId(p.text()))
                    s.draftRecipes.put(p.page(),new LogicProgram.Output(p.target(),p.text()));
                else s.draftRecipes.remove(p.page());
            }
            if(s.lastRead==now)return;
            s.lastRead=now;
        }else{
            if(s.lastEdit==now)return;
            s.lastEdit=now;
        }
        if(s.localBridge){
            var bridge=localBridge(player,s);
            if(bridge==null){close(player);return;}
            s.notice="";
            if(p.action()==StationPacket.Action.BRIDGE_CONFIG && bridge.deviceId().equals(p.target()))
                s.notice=WirelessBridges.configure(bridge,player.getUUID(),p.page(),p.text())?"bridge_saved":"invalid";
            else if(p.action()!=StationPacket.Action.REFRESH && p.action()!=StationPacket.Action.INSPECT)return;
            s.windowRequest=p.windowRequest();
            sendStandalone(player,s,bridge);return;
        }
        if(s.localMachine){
            if(!s.inventory.stillValid(player)){close(player);return;}
            if(productionLive){sendProduction(player,s,null,4096);return;}
            s.notice="";
            if(p.action()==StationPacket.Action.PRODUCTION)s.notice=s.industry.handle(null,player,s.terminal,p);
            else if(p.action()!=StationPacket.Action.REFRESH)return;
            s.windowRequest=p.windowRequest();
            sendLocalMachine(player,s);return;
        }
        if(s.localSensor!=null){
            boolean renamePort=p.action()==StationPacket.Action.PORT_RENAME && s.localSensor.equals(s.inspected);
            if(!renamePort && p.action()!=StationPacket.Action.REFRESH && (p.action()!=StationPacket.Action.INSPECT && p.action()!=StationPacket.Action.RENAME &&
                    p.action()!=StationPacket.Action.POLL && p.action()!=StationPacket.Action.DETECTION_RANGE || !s.localSensor.equals(p.target())))return;
            s.views=0;
        }else if(s.panelSession){
            var anchor=DisplaySystem.anchor(s.level,s.terminal,player.getUUID());
            if(anchor==null){close(player);return;}
            if(p.action()!=StationPacket.Action.REFRESH && (p.action()!=StationPacket.Action.DISPLAY_SETTINGS &&
                    p.action()!=StationPacket.Action.DISPLAY_ASSIGN && p.action()!=StationPacket.Action.DISPLAY_LOCATE && p.action()!=StationPacket.Action.DISPLAY_SELECT ||
                    p.target().getLeastSignificantBits()!=anchor.asLong()))return;
            s.views=64;
        }else if(!productionLive){
            s.views=p.views() & (0x3ffff|StationPacket.FLOPPY_VIEW|StationPacket.LOGGER_VIEW|StationPacket.HELP_STORAGE_VIEW|StationPacket.AUTOMATION_VIEW|StationPacket.INBOX_VIEW);
            if(p.action()==StationPacket.Action.REFRESH && (s.views&32)!=0 && !p.text().isEmpty())
                s.processQuery=ProcessReport.Query.parse(p.text());
        }
        if((s.views&StationPacket.AUTOMATION_VIEW)==0 || p.action()==StationPacket.Action.SELECT){
            s.recipeDevice=null;
            s.draftRecipes.clear();
        }
        if((s.views&128)==0)s.draftPreview=null;
        if((s.views&StationPacket.LOGGER_VIEW)==0)s.loggerDirectory=null;
        AdvancedNetwork network;
        if(s.remote) {
            var tablet=heldTablet(player);var cpu=tablet.isEmpty()?null:paired(player,tablet);
            network=cpu==null?null:AdvancedNetwork.remote(cpu,player);
        } else network=localSession(s,player.getUUID());
        if(!productionLive)s.windowRequest=p.windowRequest();
        if(network==null){networkUnavailable(player,s);return;}
        if(!network.cpu().computerId().equals(s.computer)){close(player);return;}
        if(productionLive){
            var cpu=network.cpu();
            if(!CpuLifecycle.structureAllowed(cpu,player.getUUID()) || !AccessPolicy.canUse(cpu.ownerId(),player.getUUID())){
                close(player);return;
            }
            sendProduction(player,s,cpu,s.views & p.views() & (2048|4096|8192));
            return;
        }
        s.rechecking=false;
        var book = network.cpu().programs();
        boolean changed = false;
        s.notice = "";
        switch (p.action()) {
            case HARDWARE_ACCESS -> {
                var host=network.cpu();
                if(!canAccessHardware(player,s,host))return;
                close(player);
                try(var scope=AccessPolicy.interaction(player)){
                    net.sprocketgames.mainframe.hardware.HardwareMenu.open(player,host);
                }
                return;
            }
            case BRIDGE_CONFIG -> {
                var bridge=network.wirelessBridges(player.getUUID()).get(p.target());
                s.notice=bridge!=null && p.target().equals(s.inspectedBridge) && WirelessBridges.configure(bridge,player.getUUID(),p.page(),p.text())?"bridge_saved":"device_inaccessible";
            }
            case LOGGER_OPEN -> s.loggerDirectory=null;
            case SAVE_CONFIGURATION,RESTORE_CONFIGURATION -> {
                if(!canUseFloppy(player,s,network) || s.floppy==null || !s.floppy.stillValid(player)
                        || !s.floppy.token().equals(p.target()) || p.revision()!=book.revision()){
                    s.notice="backup_changed";break;
                }
                ItemStack disk=s.floppy.disk();
                boolean restoring=p.action()==StationPacket.Action.RESTORE_CONFIGURATION;
                if(!ConfigurationFloppy.isFloppy(disk) || restoring && !ConfigurationFloppy.isBackup(disk)
                        || (restoring || ConfigurationFloppy.occupied(disk)) && p.page()!=1){
                    s.notice="backup_changed";break;
                }
                try{
                    if(restoring){
                        ConfigurationFloppy.restore(disk,network.cpu(),player.getUUID());
                        refreshRestoredComputer(s,network);
                    }else ConfigurationFloppy.save(disk,network.cpu());
                    s.floppy.changed();
                    sendFloppy(player,s);
                    s.notice=restoring?"configuration_restored":"configuration_saved";
                }catch(IllegalArgumentException invalid){
                    s.notice=restoring?"restore_refused":"backup_refused";
                }
            }
            case PRODUCTION -> {
                s.notice=s.industry.handle(network.cpu(),player,null,p);
                if(s.notice.equals("platter_locate")){
                    var pos=MiningService.locate(network.cpu(),player.getUUID(),p.target());
                    boolean found=pos!=null && player.level()==network.cpu().getLevel();
                    if(found)showMarker(player,s,p.target(),false,pos,0,0,true);
                    locateResult(player,s,found,"platter_located","production_refused");
                }
            }
            case RESTORE -> {
                s.selected=book.get(p.target())==null?null:p.target();
                try{
                    var port=UUID.fromString(p.text());
                    s.selectedPort=network.port(port,player.getUUID())==null?null:port;
                }catch(IllegalArgumentException invalid){s.selectedPort=null;}
            }
            case SELECT -> s.selected = book.get(p.target()) == null ? null : p.target();
            case DEVICES -> {}
            case RECIPE_TARGETS, NOTIFICATIONS_SYNC -> {}
            case NOTIFICATIONS_CLEAR -> {
                try{net.sprocketgames.mainframe.hardware.NotificationService.clear(s.level,s.computer,player.getUUID(),Long.parseLong(p.text()));}
                catch(NumberFormatException ignored){}
            }
            case NOTIFICATION_READ -> {
                try{net.sprocketgames.mainframe.hardware.NotificationService.read(s.level,s.computer,player.getUUID(),Long.parseLong(p.text()));}
                catch(NumberFormatException ignored){}
            }
            case NOTIFICATIONS_READ_ALL -> net.sprocketgames.mainframe.hardware.NotificationService.readAll(s.level,s.computer,player.getUUID());
            case MIGRATION_REPORT -> {
                try{
                    long notice=Long.parseLong(p.text());
                    sendMigration(player,s,notice);
                    net.sprocketgames.mainframe.hardware.NotificationService.read(s.level,s.computer,player.getUUID(),notice);
                }catch(NumberFormatException ignored){}
            }
            case PROGRAMS -> s.programPage = Math.clamp(p.page(),0,16);
            case FOLDER -> {
                if(p.text().isEmpty() || book.programs().stream().anyMatch(graph->graph.folder().equals(p.text()))) {
                    s.folder=p.text();s.programPage=0;
                }
            }
            case DIRECTORY -> {
                s.directoryOpen=p.page()>=0;
                int split=p.text().indexOf('\n');
                String query=split<0?p.text():p.text().substring(split+1);
                s.directorySort=split<0?"":p.text().substring(0,split);
                var filter=DeviceCapability.decode(p.program());
                if(!s.directoryOpen || !s.searchText.equals(query) || !s.directoryFilter.equals(filter)){
                    s.directoryFilter=filter;
                    s.matches.clear();s.scan=0;s.searchText=query;
                }
                s.directoryStart=Math.max(0,p.page());
                s.inspected=null;s.inspectedBridge=null;s.preview=null;s.previewResource="";
            }
            case INSPECT -> {
                s.inspected=null;s.inspectedBridge=null;s.preview=null;s.previewResource="";
                if(p.page()==-2){
                    if(network.wirelessBridges(player.getUUID()).containsKey(p.target()))s.inspectedBridge=p.target();
                    break;
                }
                if(!StationPacket.EMPTY.equals(p.target())){
                    boolean sensor=p.page()>=0;
                    var endpoint=network.endpoint(p.target(),sensor,player.getUUID());
                    if(endpoint!=null || !sensor && network.recallPad(p.target(),player.getUUID())!=null){
                        s.inspected=p.target();s.inspectingSensor=sensor;
                        if(sensor && p.page()<StarterRule.Input.values().length){
                            var input=StarterRule.Input.values()[p.page()];
                            if(endpoint.measurements(player.getUUID()).contains(input) && StationPlatform.resourceExists(input,p.text())){
                                s.preview=input;s.previewResource=p.text();
                            }
                        }
                    }
                }
                var marker=LOCATED.get(player.getUUID());
                if(marker!=null && marker.session()==s && marker.device()!=null && !marker.device().equals(p.target())){
                    var pos=s.inspected==null?null:location(player,s,network,s.inspected,s.inspectingSensor);
                    if(pos==null)clearMarker(player);else showMarker(player,s,s.inspected,s.inspectingSensor,pos);
                }
            }
            case REFRESH -> {
                if((s.views&128)!=0 && p.program().length>0 && p.program().length<=net.sprocketgames.mainframe.runtime.ControlRoomLimits.BOARD_BYTES){
                    try{
                        var draft=JSON.fromJson(new String(p.program(),java.nio.charset.StandardCharsets.UTF_8),Board.class);
                        var saved=draft==null?null:network.cpu().controlRoom.get(draft.id());
                        if(draft!=null && draft.widgets().size()<=Math.max(NetworkConfig.controlRoom().widgets(),saved==null?0:saved.widgets().size()))
                            s.draftPreview=draft;
                    }catch(RuntimeException invalid){s.draftPreview=null;}
                }
            }
            case ASSEMBLY_LOCATE -> {
                var cpu=network.cpu();
                var pos=BlockPos.of(p.target().getLeastSignificantBits());
                var kind=AssemblyIdentity.targetKind(p.target());
                List<AssemblyLocation.Box> boxes=List.of();
                if(player.level()==cpu.getLevel())boxes=p.text().equals("fault")
                        ?AssemblyLocation.fault(cpu,p.page(),pos,player.getUUID())
                        :AssemblyLocation.boxes(cpu,kind,pos,player.getUUID());
                locateResult(player,s,sendAssemblyMarker(player,boxes,s),"assembly_located","assembly_locate_unavailable");
            }
            case LOCATE -> {
                boolean sensor=p.page()==0;
                var pos=p.page()==2?interfaceLocation(player,network,p.target()):location(player,s,network,p.target(),sensor);
                locateDevice(player,s,p.target(),sensor,pos);
            }
            case CONFIGURE_DEVICE -> {
                var actor=player.getUUID();
                if(p.page()==2){
                    var ports=configurationPorts(network,actor);
                    var port=ports.get(p.target());
                    if(port instanceof net.minecraft.world.level.block.entity.BlockEntity block && block.getLevel() instanceof ServerLevel world){
                        net.sprocketgames.mainframe.runtime.PeripheralConfig.openInterface(player,world,block.getBlockPos(),viewer->{
                            var active=configurationNetwork(viewer,s);
                            return active!=null && configurationPorts(active,viewer.getUUID()).get(p.target())==port;
                        });
                        return;
                    }
                }else{
                    boolean sensor=p.page()==0;
                    var endpoint=network.endpoint(p.target(),sensor,actor);
                    if(endpoint instanceof net.minecraft.world.level.block.entity.BlockEntity block && block.getLevel() instanceof ServerLevel world
                            && endpoint.peripheralName()!=null && endpoint.inspectionVisible(actor)){
                        net.sprocketgames.mainframe.runtime.PeripheralConfig.openDevice(player,world,block.getBlockPos(),sensor,viewer->{
                            var active=configurationNetwork(viewer,s);
                            return active!=null && active.endpoint(p.target(),sensor,viewer.getUUID())==endpoint;
                        });
                        return;
                    }
                }
                s.notice="device_inaccessible";
            }
            case PORT_SELECT -> s.selectedPort=network.port(p.target(),player.getUUID())==null?null:p.target();
            case PORT_EDIT -> {
                if(!p.target().equals(s.selectedPort))break;
                var port=network.port(p.target(),player.getUUID());
                if (p.page()==net.sprocketgames.mainframe.runtime.PortMenuData.RELEASE
                        && !RoutedControl.authority(network,p.target(),player.getUUID()).isEmpty()) s.notice="active_port";
                else {
                    boolean edited=p.text().isEmpty()
                            ?net.sprocketgames.mainframe.runtime.PortEditor.edit(port,p.page(),player.getMainHandItem(),player.getUUID(),()->{})
                            :net.sprocketgames.mainframe.runtime.PortEditor.setLimit(port,p.page(),p.text());
                    if(!edited)s.notice="bindings";
                }
            }
            case HISTORY_SELECT -> {
                var inputs=StarterRule.Input.values();
                var sensor=network.endpoint(p.target(),true,player.getUUID());
                if (p.page() >= 0 && p.page()<inputs.length && sensor!=null
                        && StationPlatform.resourceExists(inputs[p.page()],p.text()) && sensor.measurements(player.getUUID()).contains(inputs[p.page()])) {s.channel=new HistoryLog.Channel(p.target(),inputs[p.page()],p.text());s.historic=false;}
            }
            case LOG_CREATE -> {
                int inputIndex=StationView.readingIndex(p.page());
                int interval=StationView.readingOption(p.page());
                var inputs=StarterRule.Input.values();
                var actor=player.getUUID();
                var sensor=network.endpoint(p.target(),true,actor);
                if(interval<20 || interval>72000 || inputIndex>=inputs.length || sensor==null || !sensor.inspectionVisible(actor)
                        || !sensor.measurements(actor).contains(inputs[inputIndex]) || !StationPlatform.resourceExists(inputs[inputIndex],p.text())){
                    s.notice="logger_unavailable";break;
                }
                if(network.cpu().storageCapacity(actor)==0){s.notice="install_storage";break;}
                var channel=new HistoryLog.Channel(p.target(),inputs[inputIndex],p.text());
                var settings=network.cpu().loggingSettings();
                if(settings.interval(channel)>0)s.notice="logger_exists";
                else if(settings.scheduleCount()>=NetworkConfig.controlRoom().logs())s.notice="logging_limit";
                else if(!settings.configure(channel,interval))s.notice="logger_unavailable";
                else{
                    s.channel=channel;s.historic=false;s.loggingSearch="";
                    // Reveal the new schedule in the list even when other loggers fill earlier pages.
                    int preceding=(int)settings.channels().stream().filter(key->HistoryLog.CHANNEL_ORDER.compare(key,channel)<0).count();
                    s.loggingPage=preceding/LOG_PAGE;s.notice="logger_started";
                }
            }
            case HISTORY_RECORD -> {
                if(s.channel==null || !p.target().equals(s.channel.device()) || (p.page()!=0 && !canReadSeries(network,s.channel,player.getUUID()))){
                    s.notice="bindings";break;
                }
                var settings=network.cpu().loggingSettings();
                if(p.page()!=0 && settings.interval(s.channel)==0 && settings.scheduleCount()>=NetworkConfig.controlRoom().logs())
                    s.notice="logging_limit";
                else if(!settings.configure(s.channel,p.page()))s.notice="bindings";
            }
            case LOG_LIST -> {
                s.loggingPage=Math.max(0,p.page());
                s.loggingSearch=p.text().strip().toLowerCase(java.util.Locale.ROOT);
            }
            case CHART_SELECT -> {s.detailSeries=-1;s.chart=p.target();s.plotEnd=-1;s.followEnd=0;s.range=0;}
            case CHART_SAVE -> {
                s.detailSeries=-1;
                try{
                    var chart=JSON.fromJson(new String(p.program(),java.nio.charset.StandardCharsets.UTF_8),net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Chart.class);
                    if(chart==null || !chart.id().equals(p.target())){s.notice="invalid_chart";break;}
                    var saved=network.cpu().controlRoom.save(chart,NetworkConfig.controlRoom());
                    if(saved!=SaveResult.SAVED){s.notice=saved==SaveResult.LIMIT?"chart_limit":"chart_conflict";break;}
                    s.chart=chart.id();s.range=0;s.followEnd=0;network.cpu().setChanged();
                }catch(RuntimeException invalid){s.notice="invalid_chart";}
            }
            case CHART_DELETE -> {
                s.detailSeries=-1;
                try{
                    if(!p.target().equals(s.chart) || !network.cpu().controlRoom.deleteChart(s.chart,Long.parseLong(p.text())))s.notice="chart_conflict";
                    else{s.chart=null;network.cpu().setChanged();}
                }catch(NumberFormatException invalid){s.notice="invalid_chart";}
            }
            case CHART_RANGE -> {
                s.detailSeries=-1;s.previousPlot=null;
                try{
                    var fields=p.text().split(",",2);
                    long end=Long.parseLong(fields[0]);int range=fields.length==2?Integer.parseInt(fields[1]):0;
                    s.plotEnd=end<0?-1:Math.clamp(end,1,s.level.getGameTime()+1);
                    s.range=Math.clamp(range,20,24000000);s.followEnd=0;
                }catch(NumberFormatException invalid){s.notice="invalid_chart";}
            }
            case CHART_DETAILS -> {
                s.detailSeries=-1;
                var chart=network.cpu().controlRoom.chart(s.chart);
                if(chart==null || !chart.id().equals(p.target()) || p.page()<0 || p.page()>=chart.series().size() || (s.views&2)==0)break;
                var fields=p.text().split(",",2);
                try{
                    long from=Long.parseLong(fields[0]),to=fields.length!=2?0:Long.parseLong(fields[1]);
                    if(from>=0 && to>from && to<=now+1 && to-from<=24000000){
                        s.detailFrom=from;s.detailTo=to;s.detailSeries=p.page();
                    }
                }catch(NumberFormatException invalid){s.notice="invalid_chart";}
            }
            case BOARD_SELECT -> {
                if(network.cpu().controlRoom.get(p.target())==null)break;
                if(p.page()==0)s.dashboard=p.target();
            }
            case BOARD_SAVE -> {
                try{
                    var board=JSON.fromJson(new String(p.program(),java.nio.charset.StandardCharsets.UTF_8),net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board.class);
                    if(board==null || !board.id().equals(p.target())){s.notice="invalid";break;}
                    var saved=network.cpu().controlRoom.save(board,NetworkConfig.controlRoom());
                    if(saved!=SaveResult.SAVED){
                        s.notice=switch(saved){case LIMIT->"dashboard_limit";case SIZE->"dashboard_size";default->"board_conflict";};break;
                    }
                    s.dashboard=board.id();
                    network.finishPreview(s.draftTicket,network.cpu().controlRoom.get(board.id()));
                    s.draftPreview=null;
                    s.views=(s.views & ~128) | 1;
                    network.cpu().setChanged();
                }catch(RuntimeException invalid){s.notice="invalid";}
            }
            case BOARD_DELETE -> {
                try{
                    if(!p.target().equals(s.dashboard) || !network.cpu().controlRoom.remove(s.dashboard,Long.parseLong(p.text())))s.notice="board_conflict";
                    else{s.dashboard=null;network.cpu().setChanged();}
                }catch(NumberFormatException invalid){s.notice="invalid";}
            }
            case DISPLAY_SETTINGS -> {
                try{
                    String json=new String(p.program(),java.nio.charset.StandardCharsets.UTF_8);
                    var pos=BlockPos.of(p.target().getLeastSignificantBits());
                    boolean saved="configuration".equals(p.text())
                            ? DisplaySystem.configure(network.cpu(),player.getUUID(),pos,JSON.fromJson(json,net.sprocketgames.mainframe.hardware.display.DisplayProfile.Configuration.class))
                            : DisplaySystem.settings(network.cpu(),player.getUUID(),pos,JSON.fromJson(json,net.sprocketgames.mainframe.hardware.display.DisplayProfile.class));
                    s.notice=saved?"display_saved":"display_changed";
                }catch(RuntimeException invalid){s.notice="invalid";}
            }
            case DISPLAY_SELECT -> {
                s.previewPanel=p.page()<0?null:BlockPos.of(p.target().getLeastSignificantBits());
                s.previewBoard=p.text();
            }
            case DISPLAY_PAGE -> {
                s.previewPanel=null;s.previewBoard="";s.displayPage=Math.max(0,p.page());
                var sort=p.text().split(",",-1);
                if(sort.length==2 && List.of("name","dimensions","content","status").contains(sort[0])){
                    s.displaySort=sort[0];s.displayDescending=Boolean.parseBoolean(sort[1]);
                }
            }
            case DISPLAY_LOCATE -> {
                var pos=BlockPos.of(p.target().getLeastSignificantBits());
                var panels=displayDirectory(DisplaySystem.panels(network.cpu(),player.getUUID()));
                var row=panels.stream().filter(panel->panel.panel().panel().equals(pos)).findFirst().orElse(null);
                boolean found=network.cpu().getLevel()==player.level() && row!=null;
                if(found){
                    showMarker(player,s,null,false,pos,row.panel().width(),row.panel().height());
                    PlayerFeedback.actionBar(player,"mainframe.station.highlighting_display",displayName(row));
                }
                locateResult(player,s,found,"located_display","display_locate_unavailable");
            }
            case DISPLAY_ASSIGN -> {
                try{
                    UUID board=p.text().isEmpty()?null:UUID.fromString(p.text());
                    if(!DisplaySystem.assign(network.cpu(),player.getUUID(),BlockPos.of(p.target().getLeastSignificantBits()),board))s.notice="bindings";
                }catch(IllegalArgumentException invalid){s.notice="invalid";}
            }
            case BOARD_CONTROL -> {
                try{
                    var board=network.cpu().controlRoom.get(p.target());
                    boolean visible=(s.views&1)!=0 && p.target().equals(s.dashboard);
                    if(!visible || board==null || board.revision()!=Long.parseLong(p.text()) || p.page()<0 || p.page()/3>=board.widgets().size()){s.notice="board_conflict";break;}
                    if(!RoutedControl.widget(network,board,p.page(),player.getUUID()))s.notice="bindings";
                }catch(NumberFormatException invalid){s.notice="invalid";}
            }
            case ARCHIVE_CLEAR -> {
                if(s.channel==null || !s.channel.device().equals(p.target()) || !p.text().equals(s.channel.resource()) ||
                        s.channel.input().ordinal()!=StationView.readingIndex(p.page()) || p.page()<0 || StationView.readingOption(p.page())>2){s.notice="bindings";break;}
                long age=switch(StationView.readingOption(p.page())){case 1->24000;case 2->168000;default->0;};
                if(!network.clearArchive(s.channel,player.getUUID(),s.level.getGameTime()-age+1))s.notice="archive_busy";
            }
            case PROCESS_GROUP -> {s.processQuery=ProcessReport.Query.parse(p.text());}
            case ARCHIVE_FIRST -> {s.chartAfter=null;s.archiveQuery=p.text().strip().toLowerCase(java.util.Locale.ROOT);s.resetArchive(null);}
            case ARCHIVE_NEXT -> s.resetArchive(s.lastDataset);
            case ARCHIVE_SELECT -> {
                var pool=network.cpu().recordingPool(player.getUUID());
                var settings=network.cpu().loggingSettings();
                if(p.page()<0 || p.page()>=StarterRule.Input.values().length)break;
                try{
                    var key=new HistoryLog.Channel(p.target(),StarterRule.Input.values()[p.page()],p.text());
                    if(pool!=null && pool.span(key).count()>0 || settings.interval(key)>0){
                        s.channel=key;s.historic=true;
                    }
                }catch(IllegalArgumentException invalid){s.notice="invalid";}
            }
            case LOG_PAUSE, LOG_RETENTION -> {
                var settings=network.cpu().loggingSettings();
                if(s.channel==null || !s.channel.device().equals(p.target()) || settings.interval(s.channel)==0){s.notice="bindings";break;}
                if(p.action()==StationPacket.Action.LOG_PAUSE){
                    if(p.page()!=0 || canReadSeries(network,s.channel,player.getUUID()))settings.pause(s.channel,p.page()!=0);
                }else try{
                    settings.retention(s.channel,new HistoryLog.Retention(Long.parseLong(p.text()),p.page()));
                }catch(IllegalArgumentException invalid){s.notice="invalid";}
            }
            case PANEL -> {
                var modes=DisplaySystem.Metric.values();
                if(p.page()<0 || p.page()>=modes.length) return;
                var mode=modes[p.page()];
                var panel=BlockPos.of(p.target().getLeastSignificantBits());
                boolean changedPanel=mode==DisplaySystem.Metric.HISTORY || mode==DisplaySystem.Metric.SENSOR
                        ? s.channel!=null && canReadSeries(network,s.channel,player.getUUID()) && DisplaySystem.configureChannel(
                                network.cpu(),player.getUUID(),panel,mode,s.channel)
                        : DisplaySystem.configurePanel(network.cpu(),player.getUUID(),panel,mode);
                if(!changedPanel) s.notice="bindings";
            }
            default -> {
                if (book.revision() != p.revision()) { s.notice = "changed"; break; }
                var program = s.selected == null ? null : book.get(s.selected);
                ProgramBook.EditResult result = null;
                try {
                    switch (p.action()) {
                        case NEW -> {
                            var entry = template(p.text().isBlank() ? Component.translatable("mainframe.station.default_automation",book.programs().size()+1).getString() : p.text());
                            result = book.saveResult(entry.describe(entry.name(),s.folder,entry.priority()),0);
                            if (result == ProgramBook.EditResult.APPLIED) s.selected = entry.id();
                        }
                        case SAVE, SAVE_ENABLE -> {
                            var submitted = ProgramBook.decode(p.program(),false);
                            if (submitted.programs().size() != 1) { s.notice = "invalid"; break; }
                            if (program == null) { s.notice = "changed"; break; }
                            var edit = submitted.programs().iterator().next();
                            if (!program.id().equals(edit.id())) { s.notice = "changed"; break; }
                            boolean enable=p.action()==StationPacket.Action.SAVE_ENABLE;
                            if (enable && edit.validation().fault()!=LogicProgram.Fault.NONE) {
                                s.notice="fault."+edit.validation().fault().name().toLowerCase(java.util.Locale.ROOT); break;
                            }
                            if (enable && (!permitted(network,edit,player.getUUID()) || !permitted(network,edit,network.cpu().ownerId()))) { s.notice="bindings"; break; }
                            result = book.saveResult(edit.enabled(enable),network.cpu().formation().memoryMb());
                            if(result == ProgramBook.EditResult.APPLIED && enable) s.notice="enabled_edit";
                        }
                        case TOGGLE -> {
                            if (program == null) { s.notice = "changed"; break; }
                            if (!program.enabled() && (!permitted(network,program,player.getUUID())
                                    || program.validation().fault() != LogicProgram.Fault.NONE)) { s.notice = "bindings"; break; }
                            result = book.saveResult(program.enabled(!program.enabled()),network.cpu().formation().memoryMb());
                        }
                        case DELETE -> {
                            if (program == null || !program.id().equals(p.target())) { s.notice = "changed"; break; }
                            book.remove(program.id());
                            s.selected = null;
                            s.notice = "deleted";
                            changed = true;
                        }
                        case ASSEMBLY_RENAME -> {
                            var cpu=network.cpu();
                            var kind=AssemblyIdentity.targetKind(p.target());
                            var pos=BlockPos.of(p.target().getLeastSignificantBits());
                            if(!cpu.readable() || AssemblyLocation.boxes(cpu,kind,pos,player.getUUID()).isEmpty())s.notice="device_inaccessible";
                            else result=book.renameResult(AssemblyIdentity.id(cpu,kind,pos),p.text());
                        }
                        case DETECTION_RANGE -> {
                            var endpoint=network.endpoint(p.target(),true,player.getUUID());
                            s.notice=net.sprocketgames.mainframe.runtime.PeripheralSettings.updateRange(endpoint,player,p.page());
                        }
                        case PORT_RENAME -> {
                            var endpoint=s.inspected==null?null:network.endpoint(s.inspected,s.inspectingSensor,player.getUUID());
                            s.notice=net.sprocketgames.mainframe.runtime.PeripheralSettings.renamePort(endpoint,player,p.target(),p.text());
                        }
                        case RENAME -> {
                            var endpoint = network.endpoint(p.target(),true,player.getUUID());
                            if (endpoint == null) endpoint = network.endpoint(p.target(),false,player.getUUID());
                            if(network.recallPad(p.target(),player.getUUID())!=null)result=book.renameResult(p.target(),p.text());
                            else if(endpoint==null || !endpoint.inspectionVisible(player.getUUID()))s.notice="device_inaccessible";
                            else if(endpoint.peripheralName()!=null && endpoint instanceof net.minecraft.world.level.block.entity.BlockEntity block){
                                if(!endpoint.peripheralName().rename(p.text(),block::setChanged))s.notice="invalid_device_name";
                                else if(!book.name(p.target()).isEmpty())book.renameResult(p.target(),"");
                            }else result=book.renameResult(p.target(),p.text());
                        }
                        case POLL -> {
                            var endpoint=network.endpoint(p.target(),true,player.getUUID());
                            s.notice=net.sprocketgames.mainframe.runtime.PeripheralSettings.updatePolling(network,endpoint,player,p.page());
                        }
                        case EXPORT, IMPORT -> {
                            ItemStack disk = ConfigurationFloppy.held(player);
                            if (disk.isEmpty()) { s.notice = "disk"; break; }
                            if (p.action() == StationPacket.Action.EXPORT) {
                                if(ConfigurationFloppy.occupied(disk)){s.notice="blank_disk_required";break;}
                                ConfigurationFloppy.exportPrograms(disk,network.cpu()); s.notice = "exported";
                            } else {
                                if(ConfigurationFloppy.isBackup(disk)){s.notice="automation_disk_required";break;}
                                result = ConfigurationFloppy.importPrograms(disk,book);
                                if (result == ProgramBook.EditResult.APPLIED) s.notice = "imported";
                            }
                        }
                        default -> s.notice = "invalid";
                    }
                } catch (IllegalArgumentException malformed) { s.notice = "invalid"; }
                if (result != null) {
                    changed = result == ProgramBook.EditResult.APPLIED;
                    if (!changed) s.notice = result.noticeKey();
                    if(result==ProgramBook.EditResult.RAM_LIMIT && program!=null
                            && (p.action()==StationPacket.Action.SAVE_ENABLE || p.action()==StationPacket.Action.TOGGLE)){
                        var cpu=network.cpu();
                        cpu.faults.inspect(program.id(),program.name(),now,e->net.sprocketgames.mainframe.hardware.NotificationService.fault(cpu,e))
                                .observe("admission","admission",1,0,"");
                    }
                }
            }
        }
        if (changed) network.settingsChanged();
        send(player,s,network);
    }
    private record DisplayRow(DisplaySystem.PanelInfo panel,int number){}
    private static List<DisplayRow> displayDirectory(List<DisplaySystem.PanelInfo> panels){
        var sorted=panels.stream().sorted(java.util.Comparator.comparing(DisplaySystem.PanelInfo::panel)).toList();
        var rows=new ArrayList<DisplayRow>(sorted.size());
        for(int i=0;i<sorted.size();i++){
            var panel=sorted.get(i);
            rows.add(new DisplayRow(panel,panel.displayNumber()>0?panel.displayNumber():i+1));
        }
        return rows;
    }
    private static String displayName(DisplayRow entry){
        return entry.panel().name();
    }
    private static java.util.Comparator<DisplayRow> displayOrder(Session session,CpuEntity cpu){
        var name=java.util.Comparator.comparing(StationRoom::displayName,String.CASE_INSENSITIVE_ORDER);
        java.util.Comparator<DisplayRow> order=switch(session.displaySort){
            case "dimensions" -> java.util.Comparator.<DisplayRow>comparingInt(r->r.panel().width()).thenComparingInt(r->r.panel().height());
            case "content" -> java.util.Comparator.comparing(row->{
                var panel=row.panel();
                if(panel.profile().cycling() && !panel.profile().playlist().isEmpty())return "1";
                var board=cpu.controlRoom.get(panel.primary());
                return board==null?"0":"2"+board.name();
            },String.CASE_INSENSITIVE_ORDER);
            default -> java.util.Comparator.<DisplayRow,Boolean>comparing(row->!row.panel().profile().name().isEmpty())
                    .thenComparing((a,b)->a.panel().profile().name().isEmpty()?Integer.compare(a.number(),b.number()):name.compare(a,b));
        };
        if(session.displayDescending)order=order.reversed();
        return order.thenComparingInt(DisplayRow::number);
    }
    private static UUID previewBoard(Session session,DisplaySystem.PanelInfo panel){
        if(session.previewBoard.isEmpty()){
            var profile=panel.profile();
            return profile.cycling() && !profile.playlist().isEmpty()?profile.playlist().getFirst():panel.primary();
        }
        try{return UUID.fromString(session.previewBoard);}
        catch(IllegalArgumentException none){return null;}
    }
    private static boolean permitted(AdvancedNetwork network, LogicProgram graph, UUID actor) {
        for (var n : graph.nodes()) {
            if (n.kind() == LogicProgram.Kind.SENSOR || n.kind()==LogicProgram.Kind.TREND) {
                ControlEndpoint endpoint = network.endpoint(n.device(),true,actor);
                if (endpoint == null || !StationPlatform.resourceExists(n.input(),n.resource()) || !endpoint.measurements(actor).contains(n.input())) return false;
                if(n.kind()==LogicProgram.Kind.TREND && (network.cpu().storageCapacity(actor)==0 || network.cpu().history(actor).interval(
                        new HistoryLog.Channel(n.device(),n.input(),n.resource()))==0)) return false;
            } else if (n.kind() == LogicProgram.Kind.ACTION) {
                var endpoint=network.endpoint(n.device(),false,actor);
                if(endpoint==null || !endpoint.canAct(actor) || !n.resource().isEmpty() && !(endpoint instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity)) return false;
                if(n.profiles()) for(var profile:List.of(n.onProfile(),n.offProfile())) {
                    if(endpoint.profileSupport(actor)<(profile.mode()==net.sprocketgames.mainframe.core.TransferProfile.Mode.ANY?1:2)
                            || profile.items().stream().anyMatch(item->!StationPlatform.resourceExists(StarterRule.Input.ITEM_COUNT,item))) return false;
                }
            }
        }
        return true;
    }
    private static void networkUnavailable(ServerPlayer player,Session s){
        s.unsubscribe();
        var cpu=s.remote?null:DisplaySystem.atTerminal(s.level,s.terminal,player.getUUID());
        if(cpu==null || !s.computer.equals(cpu.computerId()) || !cpu.readable() || cpu.formation()==null
                || !net.sprocketgames.mainframe.hardware.CpuLifecycle.structureAllowed(cpu,player.getUUID())){
            close(player);return;
        }
        if(s.rechecking && s.lastUnavailableRequest==s.windowRequest)return;
        s.rechecking=true;
        s.deviceSources=List.of();
        s.nextDevice=0;
        s.lastUnavailableRequest=s.windowRequest;
        var selected=new ProgramBook();
        var book=cpu.programs();
        if(s.selected!=null && book.get(s.selected)!=null)selected.save(book.get(s.selected),Integer.MAX_VALUE);
        var power=PowerSystem.status(cpu);
        var empty=new StationView(s.ticket,DesktopWorld.id(s.level.getServer()),s.computer,book.revision(),"network_rechecking",
                List.of(),List.of(),true,true,0,1,selected.encode(false),cpu.formation().memoryMb(),AdvancedNetwork.usedMemoryMb(cpu),0,0,
                power.online(),PowerSystem.observed(cpu)?power.temperature():-1,power.workDone(),power.workLimit(),
                0,0,null,null,"",0,false,List.of(),0,List.of(),List.of(),Map.of(),Map.of(),Map.of(),Map.of(),
                List.of(),"",List.of(),0,providers(),null,s.directoryOpen,List.of(),0,1,null,null,null,List.of(),List.of(),null,List.of(),java.util.Map.of(),null,null,null,0,NetworkConfig.controlRoom(),0,1,0,1,null,0,false,null,null,false,false,null,
                net.sprocketgames.mainframe.hardware.NotificationService.View.empty(),List.of(),canAccessHardware(player,s,cpu));
        PacketDistributor.sendToPlayer(player,new StationPacket.View(JSON.toJson(empty),s.windowRequest));
    }
    private static StationView.Plot plotView(Session s,CpuEntity cpu,AdvancedNetwork network,UUID actor){
        if(s.chart==null && !cpu.controlRoom.charts().isEmpty())s.chart=cpu.controlRoom.charts().getFirst().id();
        var chart=cpu.controlRoom.chart(s.chart);long now=s.level.getGameTime()+1;
        if(chart==null)return new StationView.Plot(cpu.controlRoom.charts(),null,0,now,List.of());
        int range=s.range==0?chart.ticks():s.range;
        long latest=ControlRoomLibrary.chartWindowEnd(s.level.getGameTime());
        if(s.followEnd==0)s.followEnd=latest;
        long to=s.plotEnd<0?s.followEnd:s.plotEnd,from=Math.max(0,to-range);
        int bins=ControlRoomLibrary.chartBuckets(chart);
        var series=chart.series().stream().map(line->network.plot(line.key(),from,to,bins,actor)).toList();
        String state="chart_no_readings";
        boolean ready=true;
        for(int i=0;i<series.size();i++)if(series.get(i).isEmpty()){
            var key=chart.series().get(i).key();
            if(!network.plotReady(key,from,to,bins,actor)){
                ready=false;
                var wait=network.historyWait(key,from,to,bins);
                state=switch(wait){case CPU,THERMAL,POWER,RAM->"wait."+wait.name().toLowerCase(java.util.Locale.ROOT);default->"chart_loading";};
                break;
            }
        }
        if(cpu.recordingPool(actor)==null){state="install_storage";s.previousPlot=null;}
        if(s.plotEnd<0 && ready)s.followEnd=latest;
        var previous=s.previousPlot;
        if(!ready && s.plotEnd<0 && previous!=null && previous.chart().equals(chart) && previous.to()<to &&
                previous.from()==Math.max(0,previous.to()-range) && s.detailSeries<0 &&
                chart.series().stream().allMatch(line->network.plotReady(line.key(),previous.from(),previous.to(),bins,actor)))return previous;
        int inspect=s.detailSeries;
        var detail=inspect>=0 && inspect<chart.series().size() && s.detailFrom>=from && s.detailTo<=to?
                network.inspectRange(chart.series().get(inspect).key(),s.detailFrom,s.detailTo,actor):List.<HistoryLog.Point>of();
        var result=new StationView.Plot(cpu.controlRoom.charts(),chart,from,to,series,inspect,detail,state);
        if(ready && s.plotEnd<0 && inspect<0)s.previousPlot=result;
        return result;
    }
    private static List<HistoryLog.Channel> sourcePage(net.sprocketgames.mainframe.core.RecordingPool pool,
            List<HistoryLog.Channel> loggers,HistoryLog.Channel after,int limit){
        var stored=pool.datasets(after,limit);
        if(loggers.isEmpty())return stored;
        var order=HistoryLog.CHANNEL_ORDER;
        int index=after==null?0:java.util.Collections.binarySearch(loggers,after,order);
        if(after!=null)index=index<0?-index-1:index+1;
        var merged=new java.util.TreeSet<>(order);
        merged.addAll(stored);
        merged.addAll(loggers.subList(index,Math.min(index+limit,loggers.size())));
        return merged.stream().limit(limit).toList();
    }
    private static StationView.Archive archiveView(CpuEntity cpu,AdvancedNetwork network,Session session,UUID actor,List<HistoryLog.Channel> loggers){
        var pool=cpu.recordingPool(actor);
        var settings=cpu.loggingSettings();
        boolean chartSources=(session.views&512)!=0;
        boolean resetChart=chartSources!=session.searchingChartSources || pool!=session.searchedPool;
        if(resetChart)session.chartAfter=null;
        if(chartSources!=session.searchingChartSources){session.searchingChartSources=chartSources;session.resetArchive(null);}
        if(pool!=session.searchedPool){session.searchedPool=pool;session.resetArchive(null);session.fillSampleAt=-1;}
        boolean estimate=pool!=null && pool.count()<pool.capacity() && !settings.channels().isEmpty()
                && settings.channels().stream().allMatch(c->settings.retention(c).equals(HistoryLog.Retention.ALL));
        if(!estimate){session.fillSampleAt=-1;session.fillTicks=0;}
        else{
            long now=session.level.getGameTime();
            if(session.fillSampleAt<0 || session.fillCapacity!=pool.capacity() || pool.count()<session.fillCount){
                session.fillSampleAt=now;session.fillCount=pool.count();session.fillCapacity=pool.capacity();session.fillTicks=0;
            }else if(now-session.fillSampleAt>=200){
                int gained=pool.count()-session.fillCount;
                session.fillTicks=gained>0?(long)Math.ceil((pool.capacity()-pool.count())*(double)(now-session.fillSampleAt)/gained):0;
                session.fillSampleAt=now;session.fillCount=pool.count();
            }
        }
        List<HistoryLog.Channel> keys;
        int pageSize=chartSources?31:12;
        var batch=StationView.ChartBatch.NONE;
        if(chartSources){
            batch=resetChart?StationView.ChartBatch.RESET:session.chartAfter==null?StationView.ChartBatch.FIRST:StationView.ChartBatch.CONTINUATION;
            keys=pool==null?List.of():sourcePage(pool,loggers,session.chartAfter,pageSize+1);
            session.chartAfter=keys.size()>pageSize?keys.get(pageSize-1):null;
        }
        else if(pool==null)keys=List.of();
        else if(session.archiveQuery.isEmpty())keys=pool.datasets(session.datasetAfter,13);
        else{
            if(!session.searchFinished && session.foundDatasets.size()<13){
                var matches=pool.datasets(session.searchCursor,32);
                for(var key:matches){
                    session.searchCursor=key;
                    String searchable=network.sourceName(key.device(),actor)+" "+pool.sourceName(key)+" "+key.device()+" "+key.resource()+" "+
                            net.minecraft.network.chat.Component.translatable("gui.mainframe.input."+key.input().ordinal()).getString();
                    if(searchable.toLowerCase(java.util.Locale.ROOT).contains(session.archiveQuery))session.foundDatasets.add(key);
                    if(session.foundDatasets.size()==13)break;
                }
                session.searchFinished=matches.size()<32 && session.foundDatasets.size()<13;
            }
            keys=session.foundDatasets;
        }
        var datasets=new ArrayList<StationView.Dataset>();
        for(var key:keys.stream().limit(pageSize).toList()){
            var name=network.sourceName(key.device(),actor);var span=pool.span(key);
            if(span.count()>0 || chartSources && settings.interval(key)>0)datasets.add(new StationView.Dataset(key,name.isBlank()?pool.sourceName(key):name,span,settings.interval(key),settings.paused(key)));
        }
        session.lastDataset=datasets.isEmpty()?null:datasets.getLast().key();
        var key=session.channel;
        return new StationView.Archive(datasets,keys.size()>pageSize,key==null?0:cpu.programs().pollTicks(key.device()),
                key==null?0:network.effectivePoll(key.device()),key!=null && settings.paused(key),key==null?HistoryLog.Retention.ALL:settings.retention(key),session.fillTicks,key!=null && pool!=null && pool.span(key).count()>0,batch);
    }
    private static List<String> providers(){
        return List.of("ae2","mekanism","create").stream().filter(StationPlatform::provider).toList();
    }
    private static void replaceSession(UUID player,Session session){
        var old=session==null?OPEN.remove(player):OPEN.put(player,session);
        if(old!=null && old!=session){
            old.unsubscribe();
            if(old.inventory!=null)old.inventory.close();
            ejectFloppy(old);
        }
    }
    private static void close(ServerPlayer player) {
        replaceSession(player.getUUID(),null);
        PacketDistributor.sendToPlayer(player,new StationPacket.View(""));
    }
    private static boolean canReadSeries(AdvancedNetwork network,HistoryLog.Channel c,UUID actor) {
        ControlEndpoint sensor=network.endpoint(c.device(),true,actor);
        return sensor!=null && sensor.measurements(actor).contains(c.input());
    }
    public static LogicProgram template(String name) {
        var source = node(0,LogicProgram.Kind.SENSOR,4,8,List.of());
        var threshold = node(1,LogicProgram.Kind.THRESHOLD,82,8,List.of(0));
        var action = node(2,LogicProgram.Kind.ACTION,160,8,List.of(1));
        return new LogicProgram(UUID.randomUUID(),name,"",0,false,List.of(source,threshold,action));
    }
    public static LogicProgram.Node node(int id, LogicProgram.Kind kind, int x, int y, List<Integer> sources) {
        return new LogicProgram.Node(id,kind,x,y,sources,null,StarterRule.Input.PLAYER_NEARBY,
                StarterRule.Comparison.AT_LEAST,kind == LogicProgram.Kind.CLOCK ? 24000 : kind == LogicProgram.Kind.TREND ? 20 : 1,kind == LogicProgram.Kind.CLOCK ? 12000 : 0);
    }
    private static StationView.Device describe(ServerPlayer player,AdvancedNetwork network,AdvancedNetwork.Entry entry){
        var book=network.cpu().programs();
        UUID id = entry.id();
        if(entry.role().equals("recall_pad")){
            var pad=network.recallPad(id,player.getUUID());
            if(pad==null)return null;
            var pos=pad.getBlockPos();
            return new StationView.Device(id,entry.role(),entry.address(),network.deviceName(pad,player.getUUID()),
                    pos.getX(),pos.getY(),pos.getZ(),List.of(),0,false,false,entry.dimension(),0,"",false,0,
                    "mainframe:recall_pad","block.mainframe.recall_pad","",false,true,"",null);
        }
        boolean sensor = entry.role().equals("sensor") || entry.role().equals("system");
        var endpoint = network.endpoint(id,sensor,player.getUUID());
        if(endpoint==null || !endpoint.inspectionVisible(player.getUUID()))return null;
        var pos = entry.pos();
        boolean nativeMachine=entry.role().equals("bio_simulation_controller") || endpoint instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity;
        var inputs = sensor || nativeMachine ? endpoint.measurements(player.getUUID()).stream().sorted().toList() : List.<StarterRule.Input>of();
        boolean usable=sensor?!inputs.isEmpty():endpoint.canAct(player.getUUID());
        boolean group=endpoint instanceof CpuEntity;
        String block="",blockName="",face="",targetName="";
        UUID targetPort=null;
        if(nativeMachine && endpoint instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity unit){
            block="mainframe:"+entry.role();
            blockName=unit.getBlockState().getBlock().getDescriptionId();
        }
        if(group && endpoint instanceof CpuEntity hub){
            var blockType=hub.getBlockState().getBlock();
            block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(blockType).toString();blockName=blockType.getDescriptionId();
        }
        if(!group && endpoint instanceof net.minecraft.world.level.block.entity.BlockEntity be &&
                be.getLevel() instanceof ServerLevel world && be.getBlockState().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)){
            var side=be.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
            var target=pos.relative(side.getOpposite());
            if(world.hasChunkAt(target) && AccessPolicy.allowed(world,target,player.getUUID())){
                var state=world.getBlockState(target);
                block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                blockName=state.getBlock().getDescriptionId();face=side.getSerializedName();
                var attached=world.getBlockEntity(target);
                if(attached instanceof net.sprocketgames.mainframe.runtime.ConfiguredPort gate && gate.isResourcePort()){
                    gate.portName().ensureNumber(world,attached::setChanged);
                    targetName=gate.portName().displayName();
                    if(net.sprocketgames.mainframe.runtime.PortProbe.at(world,target,player.getUUID())==gate)targetPort=gate.deviceId();
                }else if(attached instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity machine && machine.allowed(player.getUUID())){
                    targetName=machine.displayName(null);
                }else if(attached instanceof net.minecraft.world.Nameable named && named.hasCustomName()){
                    targetName=named.getName().getString();
                }
            }
        }
        var gate = sensor ? null : network.port(id,player.getUUID());
        int actual = sensor || !usable ? -1 : gate == null ? endpoint.inspectionSignal() : gate.inspectionOpen() ? 1 : 0;
        return new StationView.Device(id,entry.role(),entry.address(),network.deviceName(endpoint,player.getUUID()),
                pos.getX(),pos.getY(),pos.getZ(),inputs,Math.max(0,actual),actual>=0,entry.routed(),entry.dimension(),
                entry.routed() && sensor?network.configuredPoll(id,player.getUUID()):book.pollTicks(id),
                sensor?"":RoutedControl.authority(network,id,player.getUUID()),
                gate!=null,sensor?0:endpoint.profileSupport(player.getUUID()),block,blockName,face,group,usable,targetName,targetPort);
    }
    private static StationView.Inspection inspect(ServerPlayer player,AdvancedNetwork network,Session s,StationView.Device row){
        var book=network.cpu().programs();
        var id=row.id();boolean sensor=row.role().equals("sensor") || row.machine(),usable=row.connected(),group=row.group();
        var endpoint=network.endpoint(id,sensor,player.getUUID());
        if(endpoint==null || !endpoint.inspectionVisible(player.getUUID()))return null;
        var inputs=row.inputs();
            var input=s.preview!=null && inputs.contains(s.preview)?s.preview:inputs.isEmpty()?null:inputs.getFirst();
            var resource=input==s.preview?s.previewResource:"";
            var readings=new java.util.ArrayList<StationView.DeviceReading>();
            var value=StarterRule.Reading.missing();
            if(usable && (s.views&8)!=0){
                for(var measurement:inputs){
                    if(s.preview==null && (!row.machine() || !switch(measurement){
                        case CPU_WORK,MANUFACTURING_WORKING,MANUFACTURING_RATE,MANUFACTURING_MISSING,
                             MANUFACTURING_FULL,MANUFACTURING_LIMITED,MANUFACTURING_PAUSED,MANUFACTURING_BLOCKED -> true;
                        default -> false;
                    }))continue;
                    var sample=network.inspectSample(id,measurement,measurement==input?resource:"",player.getUUID());
                    if(measurement==input)value=sample;
                    readings.add(new StationView.DeviceReading(measurement,sample.value(),sample.available(),
                            sample.available()?s.level.getGameTime()-sample.sampledAt():0));
                }
            }
            var gate=!sensor && usable?network.port(id,player.getUUID()):null;
            var profile=gate==null?null:gate.limits().command();
            var members=group?net.sprocketgames.mainframe.runtime.HubMembers.inspectedMembers((CpuEntity)endpoint,player.getUUID(),sensor)
                    .stream().map(member->network.deviceName(member,player.getUUID())).toList():List.<String>of();
            var bindings=book.programs().stream().filter(graph->graph.nodes().stream().anyMatch(n->id.equals(n.device())))
                    .map(LogicProgram::name).toList();
            // Telemetry bindings are computer scoped. Manufacturing selects the physical device.
            var machine=row.machine() && network.endpoint(id,false,player.getUUID()) instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity unit?unit:null;
            return new StationView.Inspection(id,row.role(),row.block(),row.blockName(),row.face(),group,members,bindings,
                    usable && machine!=null
                            ?machine.inspectionSignal():sensor || !usable || gate!=null?-1:endpoint.inspectionSignal(),gate==null?null:gate.inspectionOpen(),
                    profile==null?"":profile.mode().name(),profile==null?List.of():profile.items().stream().sorted().toList(),
                    input,resource,value.value(),value.available(),value.available()?s.level.getGameTime()-value.sampledAt():0,
                    net.sprocketgames.mainframe.runtime.PeripheralSettings.range(endpoint),machine==null?null:machine.deviceId(),readings);
    }
    private static StationView.Device disconnected(ServerPlayer player,Session session,AdvancedNetwork network,AdvancedNetwork.Entry e){
        var actor=player.getUUID();
        for(var world:session.level.getServer().getAllLevels()){
            if(!StationPlatform.dimension(world).equals(e.dimension()) || !LoadedWorld.loaded(world,e.pos())
                    || !AccessPolicy.allowed(world,e.pos(),actor))continue;
            if(!(LoadedWorld.blockEntity(world,e.pos()) instanceof ControlEndpoint endpoint) || !e.id().equals(endpoint.deviceId())
                    || !AccessPolicy.canUse(endpoint.ownerId(),actor) || !endpoint.inspectionVisible(actor))return null;
            var pos=e.pos();
            return new StationView.Device(e.id(),e.role(),e.address(),network.deviceName(endpoint,actor),
                    pos.getX(),pos.getY(),pos.getZ(),List.of(),0,false,false,e.dimension(),0,"",false,0,"","","",endpoint instanceof CpuEntity,false,"",null);
        }
        return null;
    }
    private static boolean matches(StationView.Device d,String query){
        if(query.isBlank())return true;
        String content=d.name()+" "+d.role()+" "+d.block()+" "+d.targetName()+" "+Component.translatable(d.blockName()).getString()+
                " "+(d.group()?"broadcast hub ":"")+(d.connected()?"connected ":"unavailable ")+
                (d.machine()?"manufacturing production ":d.role().equals("actuator") && d.connected()?(d.hasPort()?"gate resource interface transfer":"redstone output"):"");
        for(var input:d.inputs())content+=" "+input.name()+" "+Component.translatable("gui.mainframe.input."+input.ordinal()).getString();
        String lower=content.toLowerCase(java.util.Locale.ROOT);
        for(String word:query.toLowerCase(java.util.Locale.ROOT).strip().split("\\s+"))if(!lower.contains(word))return false;
        return true;
    }
    private static List<AdvancedNetwork.Entry> directoryOrder(List<AdvancedNetwork.Entry> candidates,
            Map<AdvancedNetwork.Entry,StationView.Device> rows,String sort){
        var results=new ArrayList<AdvancedNetwork.Entry>();
        var groups=new java.util.LinkedHashMap<UUID,AdvancedNetwork.Entry>();
        var preferred=java.util.Comparator.comparing(StationView.Device::connected)
                .thenComparing(row->!row.inputs().isEmpty()).thenComparing(row->row.role().equals("sensor"));
        for(var entry:candidates){
            var row=rows.get(entry);
            if(row==null)continue;
            if(row.group())groups.merge(row.id(),entry,(old,next)->preferred.compare(rows.get(next),rows.get(old))>0?next:old);
            else results.add(entry);
        }
        results.addAll(groups.values());
        boolean descending=sort.startsWith("-");
        String column=descending?sort.substring(1):sort;
        var byName=java.util.Comparator.comparing(StationRoom::directoryName,String.CASE_INSENSITIVE_ORDER);
        java.util.Comparator<StationView.Device> order=switch(column){
            case "role" -> java.util.Comparator.comparing(row->row.group()?"group":row.role());
            case "status" -> java.util.Comparator.comparing(StationView.Device::connected).reversed();
            default -> byName;
        };
        if(descending)order=order.reversed();
        results.sort(java.util.Comparator.comparing(rows::get,order.thenComparing(byName).thenComparing(StationView.Device::id)));
        return results;
    }
    private static String directoryName(StationView.Device row){
        return row.name().isEmpty()?Component.translatable(row.blockName()).getString():row.name();
    }
    private static CpuEntity localBridge(ServerPlayer player,Session s){
        return LoadedWorld.blockEntity(s.level,s.terminal) instanceof CpuEntity bridge && bridge.deviceId().equals(s.computer)
                && WirelessBridges.accessible(bridge,player.getUUID())?bridge:null;
    }
    private static StationView.Device bridgeRow(CpuEntity bridge){
        var p=bridge.getBlockPos();var block=bridge.getBlockState().getBlock();
        return new StationView.Device(bridge.deviceId(),"bridge",0,WirelessBridges.name(bridge),p.getX(),p.getY(),p.getZ(),
                List.of(),0,false,false,StationPlatform.dimension((ServerLevel)bridge.getLevel()),0,"",false,0,
                "mainframe:wireless_bridge",block.getDescriptionId(),"",false,true,"",null);
    }
    private static void sendLocalMachine(ServerPlayer player,Session s){sendStandalone(player,s,null);}
    private static void sendStandalone(ServerPlayer player,Session s,CpuEntity bridge){
        var production=bridge==null?s.industry.view(null,player,s.terminal,4096):null;
        if(bridge==null && production.detail()==null){close(player);return;}
        s.expires=s.level.getGameTime()+2400;
        var view=new StationView(s.ticket,DesktopWorld.id(s.level.getServer()),s.computer,0,s.notice,
                List.of(),List.of(),true,true,0,1,new ProgramBook().encode(false),0,0,0,0,false,-1,0,0,
                0,0,null,null,"",0,false,List.of(),0,List.of(),List.of(),Map.of(),Map.of(),Map.of(),Map.of(),
                List.of(),"",List.of(),0,providers(),null,false,List.of(),0,1,bridge==null?null:bridgeRow(bridge),null,null,List.of(),List.of(),
                null,List.of(),java.util.Map.of(),null,null,null,0,NetworkConfig.controlRoom(),0,1,0,1,null,0,false,production,bridge==null?null:WirelessBridges.view(bridge,player.getUUID()),bridge!=null,false,null,
                net.sprocketgames.mainframe.hardware.NotificationService.View.empty(),List.of(),false);
        PacketDistributor.sendToPlayer(player,new StationPacket.View(snapshotJson(view),s.windowRequest));
        if(production!=null)sendMachineSlots(player,s,null,production.detail());
    }
    private static void sendProduction(ServerPlayer player, Session s, CpuEntity cpu, int flags){
        var live=s.industry.view(cpu,player,s.localMachine?s.terminal:null,flags,false);
        if(live!=null){
            PacketDistributor.sendToPlayer(player,new StationPacket.Production(s.ticket,JSON.toJson(live)));
            sendMachineSlots(player,s,cpu,live.detail());
        }
    }
    private static boolean canUseFloppy(ServerPlayer player,Session s,AdvancedNetwork network){
        return network!=null && s.localSensor==null && !s.localMachine && !s.panelSession && (s.views&StationPacket.FLOPPY_VIEW)!=0
                && network.cpu().computerId().equals(s.computer) && network.cpu().readable()
                && network.cpu().getLevel() instanceof ServerLevel world && PowerSystem.canRun(world,network.cpu().getBlockPos())
                && CpuLifecycle.structureAllowed(network.cpu(),player.getUUID()) && AccessPolicy.canUse(network.cpu().ownerId(),player.getUUID());
    }

    private static AdvancedNetwork desktopNetwork(ServerPlayer player,Session s){
        if(!s.remote)return localSession(s,player.getUUID());
        var tablet=heldTablet(player);
        var cpu=tablet.isEmpty()?null:paired(player,tablet);
        return cpu==null?null:AdvancedNetwork.remote(cpu,player);
    }

    static void orders(ServerPlayer player,OrderChannel.Request request){
        var session=OPEN.get(player.getUUID());
        if(session==null || session.localBridge || !session.ticket.equals(request.ticket()))return;
        try(var access=AccessPolicy.interaction(player)){
            session.orders.handle(player,request);
        }
    }

    /** The order action has already resolved and authorized the assigned machine. */
    public static void locateOrderMachine(ServerPlayer player,AdvancedNetwork network,String pinnedOrder,
            net.sprocketgames.mainframe.manufacturing.MachineEntity machine){
        var session=OPEN.get(player.getUUID());
        if(session==null)return;
        var pos=machine!=null && machine.getLevel()==player.level()?machine.getBlockPos():null;
        locateDevice(player,session,pos==null?null:machine.deviceId(),false,pos);
        var marker=LOCATED.get(player.getUUID());
        if(marker!=null && !pinnedOrder.isEmpty()){
            LOCATED.put(player.getUUID(),new Located(marker.session(),marker.world(),marker.device(),marker.sensor(),
                    marker.platter(),marker.pos(),marker.expires(),pinnedOrder));
        }
        send(player,session,network);
        session.notice="";
    }

    public static void syncOrderMarker(ServerPlayer player,String displayed,String machine){
        var marker=LOCATED.get(player.getUUID());
        if(marker!=null && !marker.pinnedOrder().isEmpty() && (!marker.pinnedOrder().equals(displayed)
                || !marker.device().toString().equals(machine)))clearMarker(player);
    }

    public static AdvancedNetwork softwareNetwork(ServerPlayer player){
        var session=OPEN.get(player.getUUID());
        if(session==null || session.localMachine || session.localSensor!=null || session.panelSession)return null;
        var network=configurationNetwork(player,session);
        if(network==null || !MiningService.allowed(network.cpu(),player.getUUID())
                || !PowerSystem.canRun(session.level,network.cpu().getBlockPos()))return null;
        return network;
    }

    private static AdvancedNetwork configurationNetwork(ServerPlayer player,Session session){
        if(OPEN.get(player.getUUID())!=session || session.level.getGameTime()>session.expires
                || !session.remote && (player.level()!=session.level || !Abilities.menuRange(player,session.terminal)))return null;
        var network=desktopNetwork(player,session);
        if(network==null || !network.cpu().computerId().equals(session.computer))return null;
        session.expires=session.level.getGameTime()+2400;
        return network;
    }

    private static Map<UUID,net.sprocketgames.mainframe.runtime.ConfiguredPort> configurationPorts(AdvancedNetwork network,UUID actor){
        var ports=new java.util.LinkedHashMap<UUID,net.sprocketgames.mainframe.runtime.ConfiguredPort>();
        for(var entry:network.devices(actor)){
            if(!entry.role().equals("sensor") && !entry.role().equals("actuator"))continue;
            var endpoint=network.endpoint(entry.id(),entry.role().equals("sensor"),actor);
            if(endpoint==null)continue;
            var port=net.sprocketgames.mainframe.runtime.PeripheralSettings.attachedPort(endpoint,actor);
            if(port!=null)ports.putIfAbsent(port.deviceId(),port);
        }
        return ports;
    }

    private static void refreshRestoredComputer(Session current,AdvancedNetwork network){
        for(var entry:List.copyOf(OPEN.entrySet())){
            var other=entry.getValue();
            if(other.localMachine || !other.computer.equals(current.computer))continue;
            other.selected=null;other.dashboard=null;other.chart=null;other.channel=null;other.selectedPort=null;
            other.previousPlot=null;other.draftPreview=null;other.resetArchive(null);other.known.clear();other.matches.clear();other.scan=0;
            other.unsubscribe();
            if(other==current)continue;
            var viewer=current.level.getServer().getPlayerList().getPlayer(entry.getKey());
            if(viewer==null)continue;
            if(!other.remote && (viewer.level()!=other.level || !Abilities.menuRange(viewer,other.terminal))
                    || desktopNetwork(viewer,other)!=network){close(viewer);continue;}
            if(other.floppy!=null){other.floppy.changed();sendFloppy(viewer,other);}
            other.notice="configuration_restored";
            send(viewer,other,network);
        }
    }

    private static void sendMigration(ServerPlayer player,Session s,long notice){
        var report=net.sprocketgames.mainframe.hardware.NotificationService.upgrade(s.level,s.computer,notice);
        if(report==null){
            PacketDistributor.sendToPlayer(player,new StationPacket.Migration(s.ticket,notice,0,true,"null"));
            return;
        }
        for(int start=0;start<report.issues().size();start+=StationPacket.Migration.PAGE){
            int end=Math.min(start+StationPacket.Migration.PAGE,report.issues().size());
            var page=new net.sprocketgames.mainframe.hardware.NotificationService.Upgrade(report.source(),report.computer(),
                    report.issues().subList(start,end));
            PacketDistributor.sendToPlayer(player,new StationPacket.Migration(s.ticket,notice,start,end==report.issues().size(),JSON.toJson(page)));
        }
    }

    private static void sendFloppy(ServerPlayer player,Session s){
        var menu=s.floppy;
        menu.checkpoint();
        PacketDistributor.sendToPlayer(player,new StationPacket.FloppySlots(s.ticket,menu.token(),
                ConfigurationFloppy.preview(menu.disk()),ConfigurationFloppy.preview(menu.getCarried())));
    }

    private static void ejectFloppy(Session s){
        if(s.floppy!=null){s.floppy.eject();s.floppy=null;}
    }

    private static void inventoryClick(ServerPlayer player,StationPacket.InventoryClick click){
        var s=OPEN.get(player.getUUID());
        if(s==null || !s.ticket.equals(click.session()) || !s.computer.equals(click.machine()))return;
        if(StationPacket.FLOPPY_SLOT.equals(click.job()) && !s.localMachine){
            if(s.floppy==null)return;
            if(click.action()==StationPacket.InventoryAction.EJECT){ejectFloppy(s);return;}
            if(click.action()==StationPacket.InventoryAction.CLOSE){s.floppy.close();sendFloppy(player,s);return;}
            long now=s.level.getGameTime();
            if(now>s.expires || !s.remote && (player.level()!=s.level || !Abilities.menuRange(player,s.terminal))
                    || !s.floppy.stillValid(player) || !canUseFloppy(player,s,desktopNetwork(player,s))){close(player);return;}
            if(s.inventoryTick!=now){s.inventoryTick=now;s.inventoryClicks=0;}
            if(s.inventoryClicks++>=8 || click.buffer()!=0)return;
            s.floppy.gesture(click.action(),click.button(),click.slots());
            sendFloppy(player,s);
            return;
        }
        if(s.inventory==null)return;
        long tick=s.level.getGameTime();
        if(tick>s.expires || !s.inventory.stillValid(player)){close(player);return;}
        if(click.action()==StationPacket.InventoryAction.CLOSE){
            s.inventory.close();
            sendProduction(player,s,null,4096);
            return;
        }
        if(s.inventoryTick!=tick){s.inventoryTick=tick;s.inventoryClicks=0;}
        if(s.inventoryClicks>=8)return;
        s.inventoryClicks++;
        if(click.job().equals(net.sprocketgames.mainframe.manufacturing.MachineInventory.EMPTY_LANE)){
            s.inventory.startLane(click.buffer(),click.button(),click.action(),click.slots());
            sendProduction(player,s,null,4096);
            return;
        }
        if(StationPacket.OUTSIDE_MACHINE.equals(click.job())){
            if(click.action()!=StationPacket.InventoryAction.PICKUP || !click.slots().isEmpty() || click.buffer()!=0)return;
            s.inventory.dropCarried(click.button());
            sendProduction(player,s,null,4096);
            return;
        }
        if(StationPacket.FURNACE_INTAKE.equals(click.job())){
            s.inventory.interactIntake(click.action(),click.button(),click.slots());
            sendProduction(player,s,null,4096);
            return;
        }
        if(s.lastMachineSlots==null || s.lastMachineSlots.rows().stream().noneMatch(row->
                (row.job().equals(click.job()) || click.job().equals(net.sprocketgames.mainframe.manufacturing.MachineInventory.SUPPLY_SLOT) &&
                        row.job().startsWith(net.sprocketgames.mainframe.manufacturing.MachineInventory.SUPPLY_SLOT)) && row.hasSlot(click.buffer())))return;
        s.inventory.interact(click.job(),click.buffer(),click.action(),click.button(),click.slots());
        sendProduction(player,s,null,4096);
    }
    private static void sendMachineWork(ServerPlayer player,Session s){
        var detail=s.machineDetail;
        var rows=s.inventory.work().stream().filter(row->detail.synthesis()!=null
                ?detail.synthesis().rows().stream().anyMatch(job->job.id().equals(row.row()))
                :detail.jobs().stream().anyMatch(job->job.id().equals(row.row()))).toList();
        var previous=s.lastMachineWork;
        if(rows.equals(previous))return;
        s.lastMachineWork=rows;
        boolean completed=rows.stream().anyMatch(row->previous.stream()
                .anyMatch(old->old.row().equals(row.row()) && old.completed()<row.completed()));
        if(completed)sendMachineSlots(player,s,null,detail);
        PacketDistributor.sendToPlayer(player,new StationPacket.MachineWork(s.ticket,detail.machine().id(),rows));
    }
    private static void sendMachineSlots(ServerPlayer player,Session s,CpuEntity cpu,ProductionView.MachineDetail detail){
        if(s.localMachine){
            s.machineDetail=detail;
            player.inventoryMenu.broadcastChanges();
        }
        if(detail==null){s.lastMachineSlots=null;return;}
        var rows=ManufacturingService.buffers(cpu,player,s.localMachine?s.terminal:null,detail);
        var snapshot=new StationPacket.MachineSlots(s.ticket,detail.machine().id(),rows,
                s.inventory==null?ItemStack.EMPTY:s.inventory.getCarried().copy(),true);
        var previous=s.lastMachineSlots;
        boolean reset=previous==null || !snapshot.machine().equals(previous.machine()) || rows.size()!=previous.rows().size();
        for(int i=0;!reset && i<rows.size();i++)reset=!rows.get(i).job().equals(previous.rows().get(i).job());
        var updates=new java.util.ArrayList<net.sprocketgames.mainframe.manufacturing.MachineInventory.Row>();
        for(int i=0;i<rows.size();i++){
            if(reset || !StationPacket.MachineSlots.sameRow(rows.get(i),previous.rows().get(i)))updates.add(rows.get(i));
        }
        if(!reset && updates.isEmpty() && ItemStack.matches(snapshot.carried(),previous.carried()))return;
        s.lastMachineSlots=snapshot;
        // Only changed rows cross the wire. Keep item component payloads in small batches.
        for(int start=0;start==0 || start<updates.size();start+=StationPacket.MachineSlots.BATCH){
            var batch=updates.subList(start,Math.min(start+StationPacket.MachineSlots.BATCH,updates.size()));
            PacketDistributor.sendToPlayer(player,new StationPacket.MachineSlots(s.ticket,snapshot.machine(),batch,
                    snapshot.carried(),reset && start==0));
        }
    }
    private static String snapshotJson(StationView result){
        String json=JSON.toJson(result);
        if(json.length()<=StationPacket.VIEW_CHARS)return json;
        var tree=com.google.gson.JsonParser.parseString(json).getAsJsonObject();
        tree.addProperty("notice","view_limit");
        tree.add("widgetCharts",new com.google.gson.JsonObject());
        for(var panel:tree.getAsJsonArray("panels")){
            var row=panel.getAsJsonObject();
            if(row.has("preview"))row.getAsJsonObject("preview").add("charts",new com.google.gson.JsonObject());
        }
        if(tree.has("plot")){
            var lines=tree.getAsJsonObject("plot").getAsJsonArray("series");
            for(int i=0;i<lines.size();i++)lines.set(i,new com.google.gson.JsonArray());
        }
        json=JSON.toJson(tree);
        if(json.length()<=StationPacket.VIEW_CHARS)return json;
        for(String optional:List.of("directory","processes","panels","devices","folders","programs")){
            tree.add(optional,new com.google.gson.JsonArray());
            json=JSON.toJson(tree);
            if(json.length()<=StationPacket.VIEW_CHARS)return json;
        }
        tree.remove("dashboard");
        tree.add("widgetValues",new com.google.gson.JsonArray());
        return JSON.toJson(tree);
    }
    private static StationView.Entry automationEntry(LogicProgram program, AdvancedNetwork network, java.util.Set<UUID> outputs) {
        var signals = network.signals(program);
        var runtime = !program.enabled() ? StationView.Runtime.DISABLED
                : signals.isEmpty() ? StationView.Runtime.WAITING
                : signals.containsValue(LogicProgram.Signal.UNKNOWN) || program.nodes().stream()
                        .anyMatch(n -> n.kind() == LogicProgram.Kind.ACTION && !outputs.contains(n.device()))
                ? StationView.Runtime.UNAVAILABLE : StationView.Runtime.RUNNING;
        return new StationView.Entry(program.id(),program.name(),program.folder(),program.enabled(),
                program.priority(),program.validation().fault(),runtime);
    }
    private static void send(ServerPlayer player, Session s, AdvancedNetwork network) {
        var cpu = network.cpu();
        if(!CpuLifecycle.structureAllowed(cpu,player.getUUID()) || !AccessPolicy.canUse(cpu.ownerId(),player.getUUID())){
            close(player);return;
        }
        var book = cpu.programs();
        s.expires = s.level.getGameTime() + 2400;
        var devices = new ArrayList<StationView.Device>();
        StationView.Inspection inspection=null;
        StationView.Device inspectedDevice=null;
        var ids = network.devices(player.getUUID());
        ids.sort(Comparator.comparing(AdvancedNetwork.Entry::routed).thenComparingInt(AdvancedNetwork.Entry::address)
                .thenComparing(AdvancedNetwork.Entry::id).thenComparing(AdvancedNetwork.Entry::role));
        var sources=network.measurementSources(player.getUUID(),ids);
        boolean resetDevices=!s.deviceSources.equals(sources);
        if(resetDevices){
            s.deviceSources=List.copyOf(sources);
            s.nextDevice=0;
        }
        int deviceEnd=Math.min(sources.size(),s.nextDevice+32);
        boolean devicesComplete=deviceEnd==sources.size();
        var seen=new HashMap<AdvancedNetwork.Entry,StationView.Device>();
        for(var entry:sources.subList(s.nextDevice,deviceEnd)){
            var row=describe(player,network,entry);seen.put(entry,row);
            if(row!=null)devices.add(row);
        }
        s.nextDevice=devicesComplete?0:deviceEnd;
        List<StationView.Device> directory=new ArrayList<>();
        int directoryTotal=0;
        boolean directoryPending=false;
        var wireless=s.directoryOpen || s.inspectedBridge!=null?network.wirelessBridges(player.getUUID()):Map.<UUID,CpuEntity>of();
        if(s.directoryOpen){
            var live=new java.util.HashSet<>(ids);
            for(var entry:ids){
                if(!entry.routed()){
                    s.known.put(entry.role()+entry.id(),entry);
                    if(s.known.size()>net.sprocketgames.mainframe.core.AddressBook.MAXIMUM)s.known.pollFirstEntry();
                }
            }
            var candidates=new ArrayList<>(ids);
            var configurationPorts=configurationPorts(network,player.getUUID());
            for(var port:configurationPorts.values())
                if(port instanceof net.minecraft.world.level.block.entity.BlockEntity block && block.getLevel() instanceof ServerLevel world)
                    candidates.add(new AdvancedNetwork.Entry(port.deviceId(),"resource_interface",block.getBlockPos(),
                            StationPlatform.dimension(world),0,false));
            for(var bridge:wireless.values())candidates.add(new AdvancedNetwork.Entry(bridge.deviceId(),"bridge",bridge.getBlockPos(),
                    StationPlatform.dimension((ServerLevel)bridge.getLevel()),0,false));
            for(var entry:s.known.values())if(!live.contains(entry))candidates.add(entry);
            java.util.function.Function<AdvancedNetwork.Entry,StationView.Device> resolve=e->e.role().equals("resource_interface")
                    ?new StationView.Device(e.id(),e.role(),0,configurationPorts.get(e.id()).portName().displayName(),
                            e.pos().getX(),e.pos().getY(),e.pos().getZ(),List.of(),0,false,false,e.dimension(),0,"",false,0)
                    :e.role().equals("bridge")?bridgeRow(wireless.get(e.id())):live.contains(e)
                    ?describe(player,network,e):disconnected(player,s,network,e);
            s.matches.keySet().retainAll(new java.util.HashSet<>(candidates));
            if(!candidates.isEmpty()){
                for(int step=0;step<Math.min(DIRECTORY_BATCH,candidates.size());step++){
                    var entry=candidates.get(Math.floorMod(s.scan++,candidates.size()));
                    var row=seen.computeIfAbsent(entry,resolve);
                    if(row!=null && s.directoryFilter.matches(row) && matches(row,s.searchText))s.matches.put(entry,row);
                    else s.matches.remove(entry);
                }
            }
            directoryPending=s.scan<candidates.size();
            var results=directoryOrder(candidates,s.matches,s.directorySort);
            directoryTotal=results.size();
            s.directoryStart=Math.min(s.directoryStart,Math.max(0,directoryTotal-DIRECTORY_BATCH));
            for(var entry:results.subList(s.directoryStart,Math.min(directoryTotal,s.directoryStart+DIRECTORY_BATCH))){
                var row=seen.computeIfAbsent(entry,resolve);
                if(row!=null && s.directoryFilter.matches(row) && matches(row,s.searchText))directory.add(row);
            }
        }
        var inspectedWireless=wireless.get(s.inspectedBridge==null?StationPacket.EMPTY:s.inspectedBridge);
        if(inspectedWireless!=null)inspectedDevice=bridgeRow(inspectedWireless);
        if(s.inspected!=null){
            var entry=ids.stream().filter(e->e.id().equals(s.inspected) && (e.role().equals("recall_pad") || e.role().equals(s.inspectingSensor?"sensor":"actuator")
                    || e.role().equals("bio_simulation_controller") || net.sprocketgames.mainframe.manufacturing.MachineKind.isMachine(e.role()))).findFirst();
            var row=entry.map(e->seen.computeIfAbsent(e,k->describe(player,network,k))).orElse(null);
            if(row!=null){inspectedDevice=row;if(!row.role().equals("recall_pad"))inspection=inspect(player,network,s,row);}
        }
        var folders=book.programs().stream().map(LogicProgram::folder).filter(f->!f.isEmpty()).distinct().sorted().toList();
        if(!s.folder.isEmpty() && !folders.contains(s.folder))s.folder="";
        var library=book.programs().stream().filter(p->s.folder.isEmpty() || p.folder().equals(s.folder)).toList();
        int programPages = 1;
        s.programPage = 0;
        var outputs = new java.util.HashSet<UUID>();
        for (var entry : ids) if (entry.role().equals("actuator") || entry.role().equals("bio_simulation_controller") || net.sprocketgames.mainframe.manufacturing.MachineKind.isMachine(entry.role()))
            outputs.add(entry.id());
        var entries = library.stream().limit(ProgramBook.MAX_PROGRAMS)
                .map(p -> automationEntry(p,network,outputs)).toList();
        var single = new ProgramBook();
        var selected = s.selected == null ? null : book.get(s.selected);
        if (selected != null) single.save(selected,Integer.MAX_VALUE);
        var recipes=new ArrayList<net.sprocketgames.mainframe.manufacturing.ManufacturingService.Target>();
        if((s.views & StationPacket.AUTOMATION_VIEW)!=0){
            var needed=new HashMap<UUID,Set<String>>();
            if(selected!=null)for(var node:selected.nodes())
                if(node.kind()==LogicProgram.Kind.ACTION && node.device()!=null && !node.resource().isEmpty())
                    needed.computeIfAbsent(node.device(),id->new HashSet<>()).add(node.resource());
            for(var target:s.draftRecipes.values())
                needed.computeIfAbsent(target.device(),id->new HashSet<>()).add(target.recipe());
            if(s.recipeDevice!=null)needed.put(s.recipeDevice,null);
            needed.forEach((id,keys)->{
                if(network.endpoint(id,false,player.getUUID()) instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity machine)
                    net.sprocketgames.mainframe.manufacturing.ManufacturingService.targets(machine,id,player.getUUID(),keys,recipes);
            });
        }
        var graph = network.graphValues((s.views & StationPacket.AUTOMATION_VIEW) != 0 ? selected : null,player.getUUID());
        var power = PowerSystem.displayStatus(cpu);
        var policies=new ArrayList<StationView.Policy>();
        var port=s.selectedPort==null?null:network.port(s.selectedPort,player.getUUID());
        if(port!=null) for(var f:net.sprocketgames.mainframe.core.PortLimits.Family.values()) {
            if(f==net.sprocketgames.mainframe.core.PortLimits.Family.CHEMICAL && !port.supportsChemicals())continue;
            var limits=port.limits();
            policies.add(new StationView.Policy(f.name(),limits.filter(f),(int)limits.rate(f),(int)limits.batch(f),limits.delivered(f)));
        }
        var channel=s.channel;
        if (channel!=null && !s.historic && !canReadSeries(network,channel,player.getUUID())) {
            if(cpu.loggingSettings().interval(channel)>0)s.historic=true;
            else{s.channel=null;channel=null;}
        }
        int capacity=cpu.storageCapacity(player.getUUID());
        var archive=cpu.history(player.getUUID());
        var current=channel==null || (s.views&1024)==0?StarterRule.Reading.missing():network.inspectSample(channel.device(),channel.input(),channel.resource(),player.getUUID());
        var settings=cpu.loggingSettings();
        var schedules=settings.schedules();
        var logRows=(s.views&16)==0?List.<java.util.Map.Entry<HistoryLog.Channel,Integer>>of():schedules.entrySet().stream().sorted(java.util.Map.Entry.comparingByKey(HistoryLog.CHANNEL_ORDER))
                .filter(entry->{
                    var key=entry.getKey();
                    return (s.views&512)!=0 || s.loggingSearch.isEmpty() || (network.sourceName(key.device(),player.getUUID())+" "+key.device()+" "+key.resource()+" "+
                            net.minecraft.network.chat.Component.translatable("gui.mainframe.input."+key.input().ordinal()).getString())
                            .toLowerCase(java.util.Locale.ROOT).contains(s.loggingSearch);
                })
                .toList();
        int loggingPages=Math.max(1,Math.ceilDiv(logRows.size(),LOG_PAGE));
        s.loggingPage=Math.min(s.loggingPage,loggingPages-1);
        var pool=logRows.isEmpty()?null:cpu.recordingPool(player.getUUID());
        var connectedSensors=new java.util.HashSet<UUID>();
        if(!logRows.isEmpty())for(var device:sources)if(device.readable())connectedSensors.add(device.id());
        var recordings=logRows.stream().skip((long)s.loggingPage*LOG_PAGE).limit(LOG_PAGE).map(entry->{
            var key=entry.getKey();
            String name=network.sourceName(key.device(),player.getUUID());
            if(name.isBlank() && pool!=null)name=pool.sourceName(key);
            var waiting=network.recordingWait(key);
            String status=switch(waiting){
                case NONE,TURN,INPUT->connectedSensors.contains(key.device())?waiting.name():"UNAVAILABLE";
                default->waiting.name();
            };
            return new StationView.Recording(key.device(),key.input(),key.resource(),entry.getValue(),settings.paused(key),name,
                    pool==null?0:pool.span(key).count(),status);
        }).toList();
        if(s.dashboard==null && !cpu.controlRoom.list().isEmpty())s.dashboard=cpu.controlRoom.list().getFirst().id();
        var board=cpu.controlRoom.get(s.dashboard);
        if(s.subscribed!=network){s.unsubscribe();s.subscribed=network;}
        boolean monitorLive=(s.views&129)!=0;
        var draft=(s.views&128)!=0?s.draftPreview:null;
        if(draft!=null)board=cpu.controlRoom.get(draft.id());
        boolean privatePreview=draft!=null && !draft.sameReadings(board);
        if(privatePreview)board=draft;
        UUID monitorWork=board==null?null:privatePreview?s.draftTicket:board.id();
        network.subscribe(s.ticket,monitorLive && !privatePreview?monitorWork:null);
        network.previewDashboard(s.draftTicket,privatePreview?draft:null,player.getUUID());
        var assignedPanels=(s.views&96)==0?List.<DisplaySystem.PanelInfo>of():DisplaySystem.panels(cpu,player.getUUID());
        var panels=displayDirectory((s.views&64)==0?List.of():assignedPanels);
        panels.sort(displayOrder(s,cpu));
        var preview=panels.stream().filter(candidate->candidate.panel().panel().equals(s.previewPanel)).findFirst().orElse(null);
        int displayPages=Math.max(1,Math.ceilDiv(panels.size(),DISPLAY_PAGE));
        if(preview!=null)s.displayPage=panels.indexOf(preview)/DISPLAY_PAGE;
        s.displayPage=Math.min(s.displayPage,displayPages-1);
        var panelRows=panels.subList(Math.min(panels.size(),s.displayPage*DISPLAY_PAGE),Math.min(panels.size(),(s.displayPage+1)*DISPLAY_PAGE));
        var selectedBoard=preview==null?null:cpu.controlRoom.get(previewBoard(s,preview.panel()));
        var graphics=(s.views&64)==0?null:DisplaySystem.usage(cpu,player.getUUID());
        network.subscribe(s.previewTicket,selectedBoard==null?null:selectedBoard.id());
        var hardware=(s.views&36)==0?null:HardwareDetails.read(cpu,player.getUUID(),power,(s.views >>> 14)&15);
        var overallStorage = (s.views & StationPacket.HELP_STORAGE_VIEW)==0 ? null
                : hardware != null ? hardware.storage()
                : net.sprocketgames.mainframe.hardware.StorageSnapshot.read(cpu,player.getUUID(),false).total();
        if(cpu.upgradeIssueCount()>0)net.sprocketgames.mainframe.hardware.NotificationService.reportUpgrade(
                (ServerLevel)cpu.getLevel(),player.getUUID(),cpu,ConfigurationFloppy.computerName(cpu)
                        +" ("+cpu.getBlockPos().toShortString()+")");
        var notifications=net.sprocketgames.mainframe.hardware.NotificationService.view((ServerLevel)cpu.getLevel(),s.computer,player.getUUID(),(s.views & StationPacket.INBOX_VIEW)!=0);
        var result = new StationView(s.ticket,DesktopWorld.id(s.level.getServer()),s.computer,book.revision(),s.notice,
                devices,entries,resetDevices,devicesComplete,
                s.programPage,programPages,single.encode(false),cpu.formation().memoryMb(),AdvancedNetwork.usedMemoryMb(cpu),
                network.waiting(),network.programsWaitingForWork(),power.online(),PowerSystem.observed(cpu)?power.temperature():-1,power.workDone(),power.workLimit(),
                capacity,capacity==0?0:archive.count(),channel==null?null:channel.device(),
                channel==null?null:channel.input(),channel==null?"":channel.resource(),current.value(),current.available(),recordings,channel==null?0:settings.interval(channel),
                List.of(),
                panelRows.stream().map(row->{
                    var p=row.panel();
                    var picture=preview==row && selectedBoard!=null?new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Picture(
                            selectedBoard,network.dashboardValues(selectedBoard.id(),player.getUUID()),p.profile(),network.chartWidgets(selectedBoard,player.getUUID())):null;
                    return new StationView.Panel(p.panel().asLong(),p.width(),p.height(),displayName(row),p.primary(),p.profile(),picture);
                }).toList(),graph.signals(),graph.intervals(),graph.readings(),graph.remaining(),policies,s.folder,folders,
                schedules.size(),
                providers(),inspection,s.directoryOpen,directory,s.directoryStart,directoryTotal,inspectedDevice,
                hardware,
                (s.views&16)==0?null:archiveView(cpu,network,s,player.getUUID(),(s.views&512)!=0?logRows.stream().map(Map.Entry::getKey).toList():List.of()),(s.views&32)==0?List.of():ProcessReport.read(network,player.getUUID(),s.processQuery,assignedPanels,hardware),
                (s.views&193)==0?List.of():cpu.controlRoom.list(),(s.views&193)==0?null:board,
                !monitorLive || board==null?List.of():network.dashboardValues(monitorWork,player.getUUID()),!monitorLive?java.util.Map.of():network.chartWidgets(board,player.getUUID(),monitorWork),(s.views&2)!=0?plotView(s,cpu,network,player.getUUID()):(s.views&641)!=0?new StationView.Plot(cpu.controlRoom.charts(),(s.views&512)!=0?cpu.controlRoom.chart(s.chart):null,0,0,List.of()):null,s.panelSession && s.previewPanel!=null?s.previewPanel.asLong():null,s.localSensor,s.inspected==null?0:network.effectivePoll(s.inspected),
                NetworkConfig.controlRoom(),s.loggingPage,loggingPages,s.displayPage,displayPages,graphics,
                graphics==null?0:cpu.formation().graphicsControllers().values().stream().mapToInt(Integer::intValue).sum(),directoryPending,s.industry.view(cpu,player,null,s.views),
                inspectedWireless==null?null:WirelessBridges.view(inspectedWireless,player.getUUID()),false,false,overallStorage,notifications,recipes,canAccessHardware(player,s,cpu));
        PacketDistributor.sendToPlayer(player,new StationPacket.View(snapshotJson(result),s.windowRequest));
        if((s.views&StationPacket.LOGGER_VIEW)!=0){
            if(s.loggerDirectory==null)s.loggerDirectory=new LoggerDirectory();
            s.loggerDirectory.update(player,s.ticket,network,sources,s.level.getGameTime());
        }
        if(canUseFloppy(player,s,network) && s.floppy==null && FloppyInventory.recover(player)){
            s.floppy=new FloppyInventory(player);
            sendFloppy(player,s);
        }
        sendMachineSlots(player,s,cpu,result.production()==null?null:result.production().detail());
    }
}
