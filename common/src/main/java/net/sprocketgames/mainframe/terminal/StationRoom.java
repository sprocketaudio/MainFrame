package net.sprocketgames.mainframe.terminal;

import net.sprocketgames.mainframe.runtime.LoadedWorld;
import com.google.gson.Gson;
import net.sprocketgames.mainframe.runtime.NetworkConfig;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.SaveResult;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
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
    private static final int PAGE = 8;
    private static final int LOG_PAGE=64, DISPLAY_PAGE=16;
    private static final Map<UUID,Session> OPEN = new HashMap<>();
    private static final Map<UUID,String> TABLET_STATE = new HashMap<>();
    private record Located(Session session,ServerLevel world,UUID device,boolean sensor,BlockPos pos,long expires) {}
    private static final Map<UUID,Located> LOCATED=new HashMap<>();
    private static final class Session {
        final UUID ticket = UUID.randomUUID(),previewTicket=UUID.randomUUID();
        final UUID draftTicket=UUID.randomUUID();
        Board draftPreview;
        BlockPos previewPanel;
        final ServerLevel level;
        final BlockPos terminal;
        final UUID computer;
        boolean remote,panelSession;
        UUID localSensor;
        int devicePage, programPage;
        int loggingPage,displayPage;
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
        ProcessReport.Query processQuery=ProcessReport.Query.initial();
        DeviceCapability directoryFilter=DeviceCapability.ALL;
        int directoryPage,scan,views;
        long lastRead=-1;
        boolean directoryOpen,rechecking;
        final java.util.LinkedHashMap<String,AdvancedNetwork.Entry> known=new java.util.LinkedHashMap<>();
        final java.util.Set<AdvancedNetwork.Entry> matches=new java.util.LinkedHashSet<>();
        UUID inspected;
        boolean inspectingSensor;
        StarterRule.Input preview;
        String previewResource="";
        long lastEdit = -1, expires;
        String notice = "";
        String folder="";
        HistoryLog.Channel channel,datasetAfter,lastDataset,searchCursor;
        String archiveQuery="";
        net.sprocketgames.mainframe.core.RecordingPool searchedPool;
        final List<HistoryLog.Channel> foundDatasets=new ArrayList<>();
        boolean searchFinished,searchingChartSources;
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
        bus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToServer(StationPacket.Edit.ID,StationPacket.Edit.CODEC,(p,ctx) -> {
                    if (ctx.player() instanceof ServerPlayer player) handle(player,p);
                })
                .playToClient(StationPacket.Marker.ID,StationPacket.Marker.CODEC,(p,ctx)->
                        net.sprocketgames.mainframe.hardware.wiring.DeviceMarker.receive(p.visible(),p.dimension(),p.position(),p.width(),p.height()))
                .playToClient(StationPacket.View.ID,StationPacket.View.CODEC,(p,ctx) -> StationClient.receive(p.json())));
        NeoForge.EVENT_BUS.addListener(StationRoom::pairTablet);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,StationRoom::open);
        NeoForge.EVENT_BUS.addListener(StationRoom::tablet);
        NeoForge.EVENT_BUS.addListener(StationRoom::notifyTablet);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event)->{
            if(!(event.getEntity() instanceof ServerPlayer player) || (player.tickCount+player.getId())%10!=0)return;
            checkMarker(player);
            var s=OPEN.get(player.getUUID()); if(s==null || s.remote)return;
            if(player.level()!=s.level || player.distanceToSqr(s.terminal.getCenter())>64){close(player);return;}
            var network=localSession(s,player.getUUID());
            if(network==null)networkUnavailable(player,s);
            else if(!network.cpu().computerId().equals(s.computer))close(player);
            else if(s.rechecking){s.rechecking=false;send(player,s,network);}
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            replaceSession(e.getEntity().getUUID(),null); LOCATED.remove(e.getEntity().getUUID()); TABLET_STATE.remove(e.getEntity().getUUID());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { OPEN.clear(); LOCATED.clear(); TABLET_STATE.clear(); });
    }
    private static BlockPos location(ServerPlayer player,Session s,AdvancedNetwork network,UUID id,boolean sensor){
        var endpoint=network.endpoint(id,sensor,player.getUUID());
        if(endpoint instanceof net.minecraft.world.level.block.entity.BlockEntity entity){
            return entity.getLevel()==player.level() && LoadedWorld.loaded((ServerLevel)player.level(),entity.getBlockPos())
                    && endpoint.inspectionVisible(player.getUUID())?entity.getBlockPos():null;
        }
        var known=s.known.get((sensor?"sensor":"actuator")+id);
        return known!=null && known.dimension().equals(StationPlatform.dimension((ServerLevel)player.level()))
                && disconnected(player,s,network,known)!=null?known.pos():null;
    }
    private static void showMarker(ServerPlayer player,Session s,UUID id,boolean sensor,BlockPos pos){
        showMarker(player,s,id,sensor,pos,0,0);
    }
    private static void showMarker(ServerPlayer player,Session s,UUID id,boolean sensor,BlockPos pos,int width,int height){
        var world=(ServerLevel)player.level();
        LOCATED.put(player.getUUID(),new Located(s,world,id,sensor,pos,world.getGameTime()+600));
        PacketDistributor.sendToPlayer(player,new StationPacket.Marker(true,StationPlatform.dimension(world),pos.asLong(),width,height));
    }
    private static void clearMarker(ServerPlayer player){
        LOCATED.remove(player.getUUID());
        PacketDistributor.sendToPlayer(player,new StationPacket.Marker(false,"",0,0,0));
    }
    private static void checkMarker(ServerPlayer player){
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
        }else if(marker.device()==null){
            if(DisplaySystem.panelNetwork(marker.world(),marker.pos(),player.getUUID())!=network
                    || !marker.pos().equals(DisplaySystem.anchor(marker.world(),marker.pos(),player.getUUID())))clearMarker(player);
        }else if(!marker.pos().equals(location(player,s,network,marker.device(),marker.sensor()))){
            clearMarker(player);
        }
    }
    private static void pairTablet(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().is(StationPlatform.TABLET.get())
                || !(event.getEntity() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)
                || !LoadedWorld.loaded(level,event.getPos())
                || !HardwareBlocks.isControl(level.getBlockState(event.getPos()).getBlock())) return;
        if (level.getBlockEntity(event.getPos()) instanceof CpuEntity cpu && AccessPolicy.teammate(cpu.ownerId(),player.getUUID())
                && AccessPolicy.allowed(level,event.getPos(),player.getUUID())) {
            String pair=pairing(cpu);
            CustomData.update(DataComponents.CUSTOM_DATA,event.getItemStack(),t -> t.putString("mainframe_pair",pair));
            PlayerFeedback.actionBar(player,"mainframe.station.paired");
        }
        event.setCancellationResult(InteractionResult.SUCCESS); event.setCanceled(true);
    }

    public static void openPanel(ServerPlayer player,BlockPos pos){
        var level=(ServerLevel)player.level();var network=DisplaySystem.panelNetwork(level,pos,player.getUUID());
        if(network==null)return;
        var s=new Session(level,pos,network.cpu().computerId());s.panelSession=true;s.previewPanel=DisplaySystem.anchor(level,pos,player.getUUID());s.views=64;
        replaceSession(player.getUUID(),s);send(player,s,network);
    }
    private static AdvancedNetwork localSession(Session s,UUID actor){
        return s.localSensor!=null?AdvancedNetwork.atSensor(s.level,s.terminal,actor):s.panelSession?DisplaySystem.panelNetwork(s.level,s.terminal,actor):AdvancedNetwork.atTerminal(s.level,s.terminal,actor);
    }
    private static void open(PlayerInteractEvent.RightClickBlock event) {
        if(event.getHand()==InteractionHand.MAIN_HAND && event.getEntity() instanceof ServerPlayer player &&
                player.level() instanceof ServerLevel world && world.hasChunkAt(event.getPos()) && !HardwareBlocks.holdingBlock(player) &&
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(world.getBlockState(event.getPos()).getBlock()).toString().equals("mainframe:sensor") &&
                (player.getMainHandItem().isEmpty() || !net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).getNamespace().equals("mainframe"))){
            var network=AdvancedNetwork.atSensor(world,event.getPos(),player.getUUID());
            if(network==null)return;
            var endpoint=(ControlEndpoint)world.getBlockEntity(event.getPos());
            if(!endpoint.inspectionVisible(player.getUUID()))return;
            var session=new Session(world,event.getPos(),network.cpu().computerId());session.localSensor=endpoint.deviceId();
            session.inspected=session.localSensor;session.inspectingSensor=true;
            replaceSession(player.getUUID(),session);send(player,session,network);
            event.setCancellationResult(InteractionResult.SUCCESS);event.setCanceled(true);return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)
                || HardwareBlocks.holdingBlock(player) || !(player.level() instanceof ServerLevel level)
                || !LoadedWorld.loaded(level,event.getPos())
                || !HardwareBlocks.isTerminal(level.getBlockState(event.getPos()).getBlock())) return;
        var network = AdvancedNetwork.atTerminal(level,event.getPos(),player.getUUID());
        if (network == null) {
            reportTerminalFailure(player,level,event.getPos());
        } else {
            Session session = new Session(level,event.getPos(),network.cpu().computerId());
            replaceSession(player.getUUID(),session);
            send(player,session,network);
        }
        event.setCancellationResult(InteractionResult.SUCCESS); event.setCanceled(true);
    }
    private static void reportTerminalFailure(ServerPlayer player, ServerLevel level, BlockPos pos) {
        var actor = player.getUUID();
        var cpu = DisplaySystem.linkedTerminal(level,pos,actor);
        if (cpu == null) {
            String key=DisplaySystem.terminalOnBranchedRoute(level,pos,actor)?"display_branch":"disconnected";
            player.sendSystemMessage(Component.translatable("mainframe.station."+key));
            return;
        }
        if (CpuLifecycle.structureAllowed(cpu,actor) && CpuLifecycle.structureAllowed(cpu,cpu.ownerId())) {
            var power = PowerSystem.status(cpu);
            if (power.supplied() < power.idleDemand()) {
                String reason=switch(PowerSystem.stopReason(cpu)){
                    case MEMORY -> "no_memory";
                    case DELIVERY -> "power_delivery";
                    case THERMAL -> "thermal_trip";
                    default -> "insufficient_power";
                };
                PlayerFeedback.actionBar(player,"mainframe.station."+reason);
                return;
            }
        }
        player.sendSystemMessage(Component.translatable("mainframe.station.cpu_unavailable"));
    }
    private static String pairing(CpuEntity cpu) {
        return StationPlatform.dimension((ServerLevel)cpu.getLevel())+"|"+cpu.getBlockPos().asLong()+"|"+cpu.computerId();
    }
    private static CpuEntity paired(ServerPlayer player,ItemStack tablet) {
        String raw=StationPlatform.pairing(tablet);
        if(raw.isEmpty() || raw.length()>384) return null;
        String[] parts=raw.split("\\|",-1); if(parts.length!=3)return null;
        long packed;
        try {packed=Long.parseLong(parts[1]);} catch(NumberFormatException ex){return null;}
        var pos=BlockPos.of(packed);
        for(ServerLevel level:((ServerLevel)player.level()).getServer().getAllLevels()) {
            if(StationPlatform.dimension(level).equals(parts[0]) && LoadedWorld.loaded(level,pos)
                    && level.getBlockEntity(pos) instanceof CpuEntity cpu && cpu.computerId().toString().equals(parts[2])) return cpu;
        }
        return null;
    }
    private static ItemStack heldTablet(ServerPlayer player) {
        for(var hand:InteractionHand.values()) if(player.getItemInHand(hand).is(StationPlatform.TABLET.get())) return player.getItemInHand(hand);
        return ItemStack.EMPTY;
    }
    private static void tablet(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getItemStack().is(StationPlatform.TABLET.get())) return;
        var cpu=paired(player,event.getItemStack());var network=cpu==null?null:AdvancedNetwork.remote(cpu,player);
        if(network==null) player.sendSystemMessage(Component.translatable("mainframe.station.no_signal"));
        else {
            var s=new Session((ServerLevel)cpu.getLevel(),cpu.getBlockPos(),cpu.computerId());s.remote=true;
            replaceSession(player.getUUID(),s);send(player,s,network);
        }
        event.setCancellationResult(InteractionResult.SUCCESS);event.setCanceled(true);
    }
    private static void notifyTablet(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || Math.floorMod(player.level().getGameTime()+player.getUUID().hashCode(),80)!=0) return;
        var held=heldTablet(player);var id=player.getUUID();
        if(held.isEmpty() || StationPlatform.pairing(held).isEmpty()) {TABLET_STATE.remove(id);return;}
        var cpu=paired(player,held);var network=cpu==null?null:AdvancedNetwork.remote(cpu,player);
        String state=network==null?"tablet_signal_lost":(PowerSystem.status(cpu).temperature()>=70?"hot":"tablet_signal_restored");
        String old=TABLET_STATE.put(id,state);
        if(old!=null && !old.equals(state)) PlayerFeedback.actionBar(player,"mainframe.station."+state);
    }
    private static void handle(ServerPlayer player, StationPacket.Edit p) {
        Session s = OPEN.get(player.getUUID());
        if (s == null || !s.ticket.equals(p.session())) return;
        if (p.action() == StationPacket.Action.CLOSE) { replaceSession(player.getUUID(),null); return; }
        long now = s.level.getGameTime();
        if (now > s.expires || !s.remote && (s.level != player.level() || player.distanceToSqr(s.terminal.getCenter()) > 64)) {
            close(player); return;
        }
        boolean read=p.action()==StationPacket.Action.REFRESH || p.action()==StationPacket.Action.DIRECTORY || p.action()==StationPacket.Action.INSPECT;
        if(read){
            if(s.lastRead==now)return;
            s.lastRead=now;
        }else{
            if(s.lastEdit==now)return;
            s.lastEdit=now;
        }
        if(s.localSensor!=null){
            if(p.action()!=StationPacket.Action.REFRESH && (p.action()!=StationPacket.Action.INSPECT && p.action()!=StationPacket.Action.RENAME &&
                    p.action()!=StationPacket.Action.POLL || !s.localSensor.equals(p.target())))return;
            s.views=0;
        }else if(s.panelSession){
            var anchor=DisplaySystem.anchor(s.level,s.terminal,player.getUUID());
            if(anchor==null){close(player);return;}
            if(p.action()!=StationPacket.Action.REFRESH && (p.action()!=StationPacket.Action.DISPLAY_SETTINGS &&
                    p.action()!=StationPacket.Action.DISPLAY_ASSIGN && p.action()!=StationPacket.Action.DISPLAY_LOCATE && p.action()!=StationPacket.Action.DISPLAY_SELECT ||
                    p.target().getLeastSignificantBits()!=anchor.asLong()))return;
            s.views=64;
        }else{
            s.views=p.views() & 2047;
            if(p.action()==StationPacket.Action.REFRESH && (s.views&32)!=0 && !p.text().isEmpty())
                s.processQuery=ProcessReport.Query.parse(p.text());
        }
        if((s.views&128)==0)s.draftPreview=null;
        AdvancedNetwork network;
        if(s.remote) {
            var tablet=heldTablet(player);var cpu=tablet.isEmpty()?null:paired(player,tablet);
            network=cpu==null?null:AdvancedNetwork.remote(cpu,player);
        } else network=localSession(s,player.getUUID());
        if(network==null){networkUnavailable(player,s);return;}
        if(!network.cpu().computerId().equals(s.computer)){close(player);return;}
        s.rechecking=false;
        var book = network.cpu().programs();
        boolean changed = false;
        s.notice = "";
        switch (p.action()) {
            case RESTORE -> {
                s.selected=book.get(p.target())==null?null:p.target();
                try{
                    var port=UUID.fromString(p.text());
                    s.selectedPort=network.port(port,player.getUUID())==null?null:port;
                }catch(IllegalArgumentException invalid){s.selectedPort=null;}
            }
            case SELECT -> s.selected = book.get(p.target()) == null ? null : p.target();
            case DEVICES -> s.devicePage = Math.clamp(p.page(),0,512);
            case PROGRAMS -> s.programPage = Math.clamp(p.page(),0,16);
            case FOLDER -> {
                if(p.text().isEmpty() || book.programs().stream().anyMatch(graph->graph.folder().equals(p.text()))) {
                    s.folder=p.text();s.programPage=0;
                }
            }
            case DIRECTORY -> {
                s.directoryOpen=p.page()>=0;
                var filter=DeviceCapability.decode(p.program());
                if(!s.directoryOpen || !s.searchText.equals(p.text()) || !s.directoryFilter.equals(filter)){
                    s.directoryFilter=filter;
                    s.matches.clear();s.scan=0;s.searchText=p.text();
                }
                s.directoryPage=Math.clamp(p.page(),0,512);
                s.inspected=null;s.preview=null;s.previewResource="";
            }
            case INSPECT -> {
                s.inspected=null;s.preview=null;s.previewResource="";
                if(!StationPacket.EMPTY.equals(p.target())){
                    boolean sensor=p.page()>=0;
                    var endpoint=network.endpoint(p.target(),sensor,player.getUUID());
                    if(endpoint!=null){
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
            case LOCATE -> {
                boolean sensor=p.page()==0;
                var pos=location(player,s,network,p.target(),sensor);
                if(pos==null){
                    clearMarker(player);s.notice="locate_unavailable";
                }else{
                    showMarker(player,s,p.target(),sensor,pos);
                    s.notice="located_device";
                }
            }
            case PORT_SELECT -> s.selectedPort=network.port(p.target(),player.getUUID())==null?null:p.target();
            case PORT_EDIT -> {
                if(!p.target().equals(s.selectedPort))break;
                var port=network.port(p.target(),player.getUUID());
                if (p.page()==net.sprocketgames.mainframe.runtime.PortMenuData.RELEASE
                        && !RoutedControl.authority(network,p.target(),player.getUUID()).isEmpty()) s.notice="active_port";
                else {
                    boolean edited=p.text().isEmpty()
                            ?net.sprocketgames.mainframe.runtime.PortEditor.edit(port,p.page(),player.getMainHandItem(),()->{})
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
                if(network.cpu().getLevel()!=player.level() || row==null){
                    s.notice="display_locate_unavailable";
                }else{
                    showMarker(player,s,null,false,pos,row.panel().width(),row.panel().height());
                    PlayerFeedback.actionBar(player,"mainframe.station.highlighting_display",displayName(row));
                    s.notice="located_display";
                }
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
                        s.channel.input().ordinal()!=p.page()%64 || p.page()<0 || p.page()/64>2){s.notice="bindings";break;}
                long age=switch(p.page()/64){case 1->24000;case 2->168000;default->0;};
                if(!network.clearArchive(s.channel,player.getUUID(),s.level.getGameTime()-age+1))s.notice="archive_busy";
            }
            case PROCESS_GROUP -> {s.processQuery=ProcessReport.Query.parse(p.text());}
            case ARCHIVE_FIRST -> {s.archiveQuery=p.text().strip().toLowerCase(java.util.Locale.ROOT);s.resetArchive(null);}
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
                            var entry = template(p.text().isBlank() ? "Automation " + (book.programs().size()+1) : p.text());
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
                        case RENAME -> {
                            var endpoint = network.endpoint(p.target(),true,player.getUUID());
                            if (endpoint == null) endpoint = network.endpoint(p.target(),false,player.getUUID());
                            if (endpoint != null && endpoint.inspectionVisible(player.getUUID())) result = book.renameResult(p.target(),p.text());
                            else s.notice = "device_inaccessible";
                        }
                        case POLL -> {
                            var endpoint=network.endpoint(p.target(),true,player.getUUID());
                            if(endpoint!=null && endpoint.inspectionVisible(player.getUUID())) result = book.setPollInterval(p.target(),p.page());
                            else s.notice = "device_inaccessible";
                        }
                        case EXPORT, IMPORT -> {
                            ItemStack disk = disk(player);
                            if (disk.isEmpty()) { s.notice = "disk"; break; }
                            if (p.action() == StationPacket.Action.EXPORT) {
                                StationPlatform.writeDisk(disk,book.bytes(true)); s.notice = "exported";
                            } else {
                                result = book.importResult(ProgramBook.decode(StationPlatform.diskData(disk),true));
                                if (result == ProgramBook.EditResult.APPLIED) s.notice = "imported";
                            }
                        }
                        default -> s.notice = "invalid";
                    }
                } catch (IllegalArgumentException malformed) { s.notice = "invalid"; }
                if (result != null) {
                    changed = result == ProgramBook.EditResult.APPLIED;
                    if (!changed) s.notice = result.noticeKey();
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
        String name=entry.panel().profile().name();
        return name.isBlank()?net.minecraft.network.chat.Component.translatable("mainframe.station.display_default",entry.number()).getString():name;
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
                if(endpoint==null || !endpoint.canAct(actor)) return false;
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
        if(s.rechecking)return;
        s.rechecking=true;
        var selected=new ProgramBook();
        var book=cpu.programs();
        if(s.selected!=null && book.get(s.selected)!=null)selected.save(book.get(s.selected),Integer.MAX_VALUE);
        var power=PowerSystem.status(cpu);
        var empty=new StationView(s.ticket,DesktopWorld.id(s.level.getServer()),s.computer,book.revision(),"network_rechecking",
                List.of(),List.of(),0,1,0,1,selected.encode(false),cpu.formation().memoryMb(),AdvancedNetwork.usedMemoryMb(cpu),0,0,
                power.online(),PowerSystem.observed(cpu)?power.temperature():-1,power.workDone(),power.workLimit(),
                0,0,null,null,"",0,false,List.of(),0,List.of(),List.of(),java.util.Map.of(),java.util.Map.of(),
                List.of(),"",List.of(),0,providers(),null,s.directoryOpen,List.of(),0,1,null,null,null,List.of(),List.of(),null,List.of(),java.util.Map.of(),null,null,null,0,NetworkConfig.controlRoom(),0,1,0,1,null,0,false);
        PacketDistributor.sendToPlayer(player,new StationPacket.View(JSON.toJson(empty)));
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
        if(pool==null)keys=List.of();
        else if(session.archiveQuery.isEmpty())keys=sourcePage(pool,loggers,session.datasetAfter,13);
        else{
            if(!session.searchFinished && session.foundDatasets.size()<13){
                var batch=sourcePage(pool,loggers,session.searchCursor,32);
                for(var key:batch){
                    session.searchCursor=key;
                    String searchable=cpu.programs().name(key.device())+" "+pool.sourceName(key)+" "+key.device()+" "+key.resource()+" "+
                            net.minecraft.network.chat.Component.translatable("gui.mainframe.input."+key.input().ordinal()).getString();
                    if(searchable.toLowerCase(java.util.Locale.ROOT).contains(session.archiveQuery))session.foundDatasets.add(key);
                    if(session.foundDatasets.size()==13)break;
                }
                session.searchFinished=batch.size()<32 && session.foundDatasets.size()<13;
            }
            keys=session.foundDatasets;
        }
        var datasets=new ArrayList<StationView.Dataset>();
        for(var key:keys.stream().limit(12).toList()){
            var name=cpu.programs().name(key.device());var span=pool.span(key);
            if(span.count()>0 || chartSources && settings.interval(key)>0)datasets.add(new StationView.Dataset(key,name.isBlank()?pool.sourceName(key):name,span,settings.interval(key),settings.paused(key)));
        }
        session.lastDataset=datasets.isEmpty()?null:datasets.getLast().key();
        var key=session.channel;
        return new StationView.Archive(datasets,keys.size()>12,key==null?0:cpu.programs().pollTicks(key.device()),
                key==null?0:network.effectivePoll(key.device()),key!=null && settings.paused(key),key==null?HistoryLog.Retention.ALL:settings.retention(key),session.fillTicks,key!=null && pool!=null && pool.span(key).count()>0);
    }
    private static List<String> providers(){
        return List.of("ae2","mekanism","create").stream().filter(StationPlatform::provider).toList();
    }
    private static void replaceSession(UUID player,Session session){
        var old=session==null?OPEN.remove(player):OPEN.put(player,session);
        if(old!=null && old!=session)old.unsubscribe();
    }
    private static void close(ServerPlayer player) {
        replaceSession(player.getUUID(),null);
        PacketDistributor.sendToPlayer(player,new StationPacket.View(""));
    }
    private static boolean canReadSeries(AdvancedNetwork network,HistoryLog.Channel c,UUID actor) {
        ControlEndpoint sensor=network.endpoint(c.device(),true,actor);
        return sensor!=null && sensor.measurements(actor).contains(c.input());
    }
    private static ItemStack disk(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.is(StationPlatform.DISK.get())) return stack;
        }
        return ItemStack.EMPTY;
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
        boolean sensor = entry.role().equals("sensor");
        var endpoint = network.endpoint(id,sensor,player.getUUID());
        if(endpoint==null || !endpoint.inspectionVisible(player.getUUID()))return null;
        var pos = entry.pos();
        var inputs = sensor ? endpoint.measurements(player.getUUID()).stream().sorted().toList() : List.<StarterRule.Input>of();
        boolean usable=sensor?!inputs.isEmpty():endpoint.canAct(player.getUUID());
        boolean group=endpoint instanceof CpuEntity;
        String block="",blockName="",face="";
        if(group && endpoint instanceof CpuEntity hub){
            var blockType=hub.getBlockState().getBlock();
            block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(blockType).toString();blockName=blockType.getDescriptionId();
        }
        if(usable && !group && endpoint instanceof net.minecraft.world.level.block.entity.BlockEntity be &&
                be.getLevel() instanceof ServerLevel world && be.getBlockState().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)){
            var side=be.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
            var target=pos.relative(side.getOpposite());
            if(world.hasChunkAt(target) && AccessPolicy.allowed(world,target,player.getUUID())){
                var state=world.getBlockState(target);
                block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                blockName=state.getBlock().getDescriptionId();face=side.getSerializedName();
            }
        }
        return new StationView.Device(id,entry.role(),entry.address(),book.name(id),
                pos.getX(),pos.getY(),pos.getZ(),inputs,0,false,entry.routed(),entry.dimension(),
                book.pollTicks(id),sensor?"":RoutedControl.authority(network,id,player.getUUID()),
                !sensor && network.port(id,player.getUUID())!=null,sensor?0:endpoint.profileSupport(player.getUUID()),block,blockName,face,group,usable);
    }
    private static StationView.Inspection inspect(ServerPlayer player,AdvancedNetwork network,Session s,StationView.Device row){
        var book=network.cpu().programs();
        var id=row.id();boolean sensor=row.role().equals("sensor"),usable=row.connected(),group=row.group();
        var endpoint=network.endpoint(id,sensor,player.getUUID());
        if(endpoint==null || !endpoint.inspectionVisible(player.getUUID()))return null;
        var inputs=row.inputs();
            var input=s.preview!=null && inputs.contains(s.preview)?s.preview:inputs.isEmpty()?null:inputs.getFirst();
            var resource=input==s.preview?s.previewResource:"";
            var value=(s.views&8)==0 || s.preview==null || input==null?StarterRule.Reading.missing():network.inspectSample(id,input,resource,player.getUUID());
            var gate=!sensor && usable?network.port(id,player.getUUID()):null;
            var profile=gate==null?null:gate.limits().command();
            var members=group?net.sprocketgames.mainframe.runtime.HubMembers.inspectedMembers((CpuEntity)endpoint,player.getUUID(),sensor)
                    .stream().map(member->member.toString()).toList():List.<String>of();
            var bindings=book.programs().stream().filter(graph->graph.nodes().stream().anyMatch(n->id.equals(n.device())))
                    .map(LogicProgram::name).toList();
            return new StationView.Inspection(id,row.role(),row.block(),row.blockName(),row.face(),group,members,bindings,
                    sensor || !usable || gate!=null?-1:endpoint.inspectionSignal(),gate==null?null:gate.inspectionOpen(),
                    profile==null?"":profile.mode().name(),profile==null?List.of():profile.items().stream().sorted().toList(),
                    input,resource,value.value(),value.available(),value.available()?s.level.getGameTime()-value.sampledAt():0);
    }
    private static StationView.Device disconnected(ServerPlayer player,Session session,AdvancedNetwork network,AdvancedNetwork.Entry e){
        var actor=player.getUUID();
        for(var world:session.level.getServer().getAllLevels()){
            if(!StationPlatform.dimension(world).equals(e.dimension()) || !LoadedWorld.loaded(world,e.pos())
                    || !AccessPolicy.allowed(world,e.pos(),actor))continue;
            if(!(LoadedWorld.blockEntity(world,e.pos()) instanceof ControlEndpoint endpoint) || !e.id().equals(endpoint.deviceId())
                    || !AccessPolicy.teammate(endpoint.ownerId(),actor) || !endpoint.inspectionVisible(actor))return null;
            var pos=e.pos();
            return new StationView.Device(e.id(),e.role(),e.address(),network.cpu().programs().name(e.id()),
                    pos.getX(),pos.getY(),pos.getZ(),List.of(),0,false,false,e.dimension(),0,"",false,0,"","","",endpoint instanceof CpuEntity,false);
        }
        return null;
    }
    private static boolean matches(StationView.Device d,String query){
        if(query.isBlank())return true;
        String content=d.name()+" "+d.role()+" "+d.block()+" "+Component.translatable(d.blockName()).getString()+
                " "+(d.group()?"group hub ":"")+(d.connected()?"connected ":"unavailable ")+
                (d.role().equals("actuator") && d.connected()?(d.hasPort()?"gate resource interface transfer":"redstone output"):"");
        for(var input:d.inputs())content+=" "+input.name()+" "+Component.translatable("gui.mainframe.input."+input.ordinal()).getString();
        String lower=content.toLowerCase(java.util.Locale.ROOT);
        for(String word:query.toLowerCase(java.util.Locale.ROOT).strip().split("\\s+"))if(!lower.contains(word))return false;
        return true;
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
    private static void send(ServerPlayer player, Session s, AdvancedNetwork network) {
        var cpu = network.cpu();
        if(!CpuLifecycle.structureAllowed(cpu,player.getUUID()) || !AccessPolicy.teammate(cpu.ownerId(),player.getUUID())){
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
        int devicePages = Math.max(1,Math.ceilDiv(ids.size(),PAGE));
        s.devicePage = Math.min(s.devicePage,devicePages-1);
        var seen=new HashMap<AdvancedNetwork.Entry,StationView.Device>();
        for(var entry:ids.subList(s.devicePage*PAGE,Math.min(ids.size(),(s.devicePage+1)*PAGE))){
            var row=describe(player,network,entry);seen.put(entry,row);
            if(row!=null)devices.add(row);
        }
        List<StationView.Device> directory=new ArrayList<>();
        int resultPages=1;
        boolean directoryPending=false;
        if(s.directoryOpen){
            var live=new java.util.HashSet<>(ids);
            for(var entry:ids){
                if(!entry.routed()){
                    s.known.put(entry.role()+entry.id(),entry);
                    if(s.known.size()>net.sprocketgames.mainframe.core.AddressBook.MAXIMUM)s.known.pollFirstEntry();
                }
            }
            var candidates=new ArrayList<>(ids);
            for(var entry:s.known.values())if(!live.contains(entry))candidates.add(entry);
            java.util.function.Function<AdvancedNetwork.Entry,StationView.Device> resolve=e->live.contains(e)
                    ?describe(player,network,e):disconnected(player,s,network,e);
            s.matches.retainAll(new java.util.HashSet<>(candidates));
            boolean filtered=!s.searchText.isBlank() || !s.directoryFilter.equals(DeviceCapability.ALL);
            if(!candidates.isEmpty() && filtered){
                for(int step=0;step<Math.min(PAGE,candidates.size());step++){
                    var entry=candidates.get(Math.floorMod(s.scan++,candidates.size()));
                    var row=seen.computeIfAbsent(entry,resolve);
                    if(row!=null && s.directoryFilter.matches(row) && matches(row,s.searchText))s.matches.add(entry);else s.matches.remove(entry);
                }
            }
            directoryPending=filtered && s.scan<candidates.size();
            var results=!filtered?candidates:candidates.stream().filter(s.matches::contains).toList();
            resultPages=Math.max(1,Math.ceilDiv(results.size(),PAGE));s.directoryPage=Math.min(s.directoryPage,resultPages-1);
            for(var entry:results.subList(s.directoryPage*PAGE,Math.min(results.size(),(s.directoryPage+1)*PAGE))){
                var row=seen.computeIfAbsent(entry,resolve);
                if(row!=null && s.directoryFilter.matches(row) && matches(row,s.searchText))directory.add(row);
            }
        }
        if(s.inspected!=null){
            var entry=ids.stream().filter(e->e.id().equals(s.inspected) && e.role().equals(s.inspectingSensor?"sensor":"actuator")).findFirst();
            var row=entry.map(e->seen.computeIfAbsent(e,k->describe(player,network,k))).orElse(null);
            if(row!=null){inspectedDevice=row;inspection=inspect(player,network,s,row);}
        }
        var folders=book.programs().stream().map(LogicProgram::folder).filter(f->!f.isEmpty()).distinct().sorted().toList();
        if(!s.folder.isEmpty() && !folders.contains(s.folder))s.folder="";
        var library=book.programs().stream().filter(p->s.folder.isEmpty() || p.folder().equals(s.folder)).toList();
        int programPages = Math.max(1,Math.ceilDiv(library.size(),PAGE));
        s.programPage = Math.min(s.programPage,programPages-1);
        var entries = library.stream().skip((long)s.programPage*PAGE).limit(PAGE)
                .map(p -> new StationView.Entry(p.id(),p.name(),p.folder(),p.enabled())).toList();
        var single = new ProgramBook();
        if (s.selected != null && book.get(s.selected) != null) single.save(book.get(s.selected),Integer.MAX_VALUE);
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
                    return (s.views&512)!=0 || s.loggingSearch.isEmpty() || (book.name(key.device())+" "+key.device()+" "+key.resource()+" "+
                            net.minecraft.network.chat.Component.translatable("gui.mainframe.input."+key.input().ordinal()).getString())
                            .toLowerCase(java.util.Locale.ROOT).contains(s.loggingSearch);
                })
                .toList();
        int loggingPages=Math.max(1,Math.ceilDiv(logRows.size(),LOG_PAGE));
        s.loggingPage=Math.min(s.loggingPage,loggingPages-1);
        var pool=logRows.isEmpty()?null:cpu.recordingPool(player.getUUID());
        var connectedSensors=new java.util.HashSet<UUID>();
        if(!logRows.isEmpty())for(var device:ids)if(device.role().equals("sensor"))connectedSensors.add(device.id());
        var recordings=logRows.stream().skip((long)s.loggingPage*LOG_PAGE).limit(LOG_PAGE).map(entry->{
            var key=entry.getKey();
            String name=book.name(key.device());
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
        var hardware=(s.views&36)==0?null:HardwareDetails.read(cpu,player.getUUID(),power);
        var result = new StationView(s.ticket,DesktopWorld.id(s.level.getServer()),s.computer,book.revision(),s.notice,
                devices,entries,s.devicePage,devicePages,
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
                }).toList(),network.signals(s.selected),network.intervals(s.selected),policies,s.folder,folders,
                schedules.size(),
                providers(),inspection,s.directoryOpen,directory,s.directoryPage,resultPages,inspectedDevice,
                hardware,
                (s.views&16)==0?null:archiveView(cpu,network,s,player.getUUID(),(s.views&512)!=0?logRows.stream().map(Map.Entry::getKey).toList():List.of()),(s.views&32)==0?List.of():ProcessReport.read(network,player.getUUID(),s.processQuery,assignedPanels,hardware),
                (s.views&193)==0?List.of():cpu.controlRoom.list(),(s.views&193)==0?null:board,
                !monitorLive || board==null?List.of():network.dashboardValues(monitorWork,player.getUUID()),!monitorLive?java.util.Map.of():network.chartWidgets(board,player.getUUID(),monitorWork),(s.views&2)!=0?plotView(s,cpu,network,player.getUUID()):(s.views&641)!=0?new StationView.Plot(cpu.controlRoom.charts(),(s.views&512)!=0?cpu.controlRoom.chart(s.chart):null,0,0,List.of()):null,s.panelSession && s.previewPanel!=null?s.previewPanel.asLong():null,s.localSensor,s.inspected==null?0:network.effectivePoll(s.inspected),
                NetworkConfig.controlRoom(),s.loggingPage,loggingPages,s.displayPage,displayPages,graphics,
                graphics==null?0:cpu.formation().graphicsControllers().values().stream().mapToInt(Integer::intValue).sum(),directoryPending);
        PacketDistributor.sendToPlayer(player,new StationPacket.View(snapshotJson(result)));
    }
}
