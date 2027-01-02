package net.sprocketgames.mainframe.runtime;

import net.sprocketgames.mainframe.hardware.BioNode;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board;
import net.sprocketgames.mainframe.runtime.AccessPolicy.Requester;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.sprocketgames.mainframe.core.ComputingResources;
import net.sprocketgames.mainframe.core.WorkloadScheduler;
import net.sprocketgames.mainframe.core.WorkloadScheduler.Job;
import net.sprocketgames.mainframe.core.WorkloadScheduler.Service;
import net.sprocketgames.mainframe.core.WorkloadScheduler.Wait;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.CpuLifecycle;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;

/** Each formed CPU owns its address book, output leases and program execution state. */
public final class AdvancedNetwork {
    private record Terminal(ServerLevel level, BlockPos pos) {}
    private record SampleKey(UUID device,StarterRule.Input input,String resource) {}
    static void invalidateProximity(ControlEndpoint endpoint) {
        SAMPLES.remove(new PhysicalKey(endpoint,endpoint.deviceId(),StarterRule.Input.PLAYER_NEARBY,"",null));
    }
    private record PhysicalKey(Object host,UUID device,StarterRule.Input input,String resource,UUID viewer) {}
    private record CachedSample(long polled,Object target,StarterRule.Reading value,UUID unavailableTo) {}
    // Each lookup rechecks the requesting route, sensor, target and measurement permissions.
    private static final Map<PhysicalKey,CachedSample> SAMPLES = new LinkedHashMap<>(16,.75f,true);
    private record TrendKey(UUID device,StarterRule.Input input,String resource,int ticks) {}
    private record Observation(LogicProgram graph, long time, LogicProgram.Evaluation evaluation) {}
    private static final LinkedHashMap<CpuEntity, AdvancedNetwork> NETWORKS = new LinkedHashMap<>();
    private static final Map<Terminal, Set<AdvancedNetwork>> DESKS = new HashMap<>();
    private static final Map<UUID,Set<AdvancedNetwork>> ROUTERS=new HashMap<>();
    private static final java.util.LinkedHashSet<AdvancedNetwork> REBUILDS = new java.util.LinkedHashSet<>();
    private static final java.util.LinkedHashSet<AdvancedNetwork> DUE = new java.util.LinkedHashSet<>();
    private static final class Survey {
        final java.util.ArrayDeque<Terminal> remaining = new java.util.ArrayDeque<>();
        final Set<Terminal> scheduled = new HashSet<>();
        final List<StarterNetwork> segments = new ArrayList<>();
        final List<Bridge> bridges = new ArrayList<>();
        void add(Terminal seed) {
            if (scheduled.add(seed)) remaining.add(seed);
        }
    }
    private static Function<BlockState,WiredNetwork.Node> classifier;
    public interface DisplayRoute { CpuEntity find(ServerLevel level,BlockPos terminal,UUID actor); }
    private static DisplayRoute display;
    private final CpuEntity cpu;
    private final SystemTelemetry system;
    private final BlockEntity hostBlock;
    private final WiredDevice controller;
    private static final Map<BlockEntity,AdvancedNetwork> STARTERS=new HashMap<>();
    private static final LinkedHashMap<BlockEntity,Long> STARTER_WATCH=new LinkedHashMap<>();
    private static boolean radioPresent;
    private final ServerLevel level;
    ServerLevel level(){return level;}
    private final List<StarterNetwork> routes = new ArrayList<>();
    private final Map<UUID,BlockPos> sensors = new LinkedHashMap<>(), actuators = new LinkedHashMap<>(), terminals = new LinkedHashMap<>();
    private final Map<UUID,ServerLevel> worlds=new HashMap<>();
    private final Map<UUID,Terminal> simulationPorts=new LinkedHashMap<>();
    private List<UUID> simulationIds=List.of();

    public static AdvancedNetwork softwareHost(CpuEntity bay,UUID actor){
        if(!(bay.getLevel() instanceof ServerLevel world))return null;
        var hosts=productionHosts.get(new Terminal(world,bay.getBlockPos()));
        if(hosts==null || hosts.size()!=1)return null;
        var host=hosts.iterator().next();
        if(!host.online() || !host.permits(actor))return null;
        if(host.cpu==null){
            if(bay.getBlockState().getBlock() instanceof net.sprocketgames.mainframe.hardware.RecallPad
                    || !AccessPolicy.allowed(host.level,host.hostBlock.getBlockPos(),actor))return null;
        }else if(!net.sprocketgames.mainframe.hardware.MiningService.allowed(host.cpu,actor))return null;
        return host;
    }

    public UUID softwareHostId(){return cpu==null?id():cpu.computerId();}
    public List<CpuEntity> softwarePeripherals(UUID actor){return peripherals(actor,false);}
    public CpuEntity recallPad(UUID id,UUID actor){
        if(!simulationPorts.containsKey(id))return null;
        return recallPads(actor).stream().filter(pad->pad.deviceId().equals(id)).findFirst().orElse(null);
    }
    public List<CpuEntity> recallPads(UUID actor){return peripherals(actor,true);}
    private List<CpuEntity> peripherals(UUID actor,boolean pads){
        if((pads && cpu==null) || !valid() || !permits(actor) || simulationPorts.isEmpty())return List.of();
        List<CpuEntity> result=new ArrayList<>();
        simulationPorts.forEach((id,port)->{
            var hosts=productionHosts.get(port);
            if(hosts==null || hosts.size()!=1 || !(LoadedWorld.blockEntity(port.level,port.pos) instanceof CpuEntity endpoint)
                    || !endpoint.deviceId().equals(id) || !softwarePeripheral(endpoint)
                    || pads!=(endpoint.getBlockState().getBlock() instanceof net.sprocketgames.mainframe.hardware.RecallPad)
                    || !AccessPolicy.canUse(endpoint.ownerId(),actor) || !AccessPolicy.allowed(port.level,port.pos,actor))return;
            try(var automatic=AccessPolicy.automation()){
                if(AccessPolicy.teammate(endpoint.ownerId(),owner()) && AccessPolicy.automationAllowed(port.level,port.pos,owner()))result.add(endpoint);
            }
        });
        return result;
    }
    private static boolean softwarePeripheral(CpuEntity port){
        return port.getBlockState().getBlock() instanceof net.sprocketgames.mainframe.hardware.RecallPad
                || net.sprocketgames.mainframe.software.Dock.isDock(port.getBlockState())
                || net.sprocketgames.mainframe.software.SoftwareBay.isBay(port.getBlockState());
    }
    List<UUID> simulationIds(){return simulationIds;}
    BioNode chamber(UUID id,UUID actor){
        var port=simulationPorts.get(id);
        if(port==null || !valid() || !permits(actor))return null;
        return resolveChamber(id,port,actor);
    }
    private BioNode resolveChamber(UUID id,Terminal port,UUID actor){
        var hosts=productionHosts.get(port);
        if(cpu==null || hosts==null || hosts.size()!=1
                || !(LoadedWorld.blockEntity(port.level,port.pos) instanceof CpuEntity endpoint)
                || !endpoint.deviceId().equals(id) || !AccessPolicy.allowed(port.level,port.pos,actor))return null;
        if(softwarePeripheral(endpoint))return null;
        BioNode node;
        try(var automatic=AccessPolicy.automation()){
            if(!AccessPolicy.teammate(endpoint.ownerId(),owner()) || !AccessPolicy.automationAllowed(port.level,port.pos,owner()))return null;
            node=BioNode.fromPort(endpoint,owner());
        }
        return node!=null && AccessPolicy.allowed(port.level,node.getBlockPos(),actor)?node:null;
    }
    public List<BioNode> chambers(UUID actor){
        var result=new ArrayList<BioNode>();
        if(!simulationPorts.isEmpty() && valid() && permits(actor)){
            simulationPorts.forEach((id,port)->{
                var node=resolveChamber(id,port,actor);
                if(node!=null)result.add(node);
            });
        }
        return result;
    }

    private final Map<UUID,Terminal> producers=new LinkedHashMap<>();
    private static final Map<Terminal,Set<AdvancedNetwork>> productionHosts=new HashMap<>();
    private final Map<UUID,Terminal> routers=new LinkedHashMap<>();
    private record Bridge(LocatedEnd source,net.sprocketgames.mainframe.core.DeviceLinks.Peer peer) {}
    private record LocatedEnd(ServerLevel world,BlockPos pos,WiredDevice device) {}
    private final List<Bridge> bridges=new ArrayList<>();
    private final Map<UUID,LogicProgram.Memory> memory = new HashMap<>();
    /** Prepare at most the nodes the CPU can afford, then evaluate one coherent input snapshot. */
    private static final class GraphRun {
        int nextNode;
        final Set<SampleKey> sensors = new java.util.LinkedHashSet<>();
        final Set<TrendKey> queries = new java.util.LinkedHashSet<>();
        final Map<TrendKey,StarterRule.Reading> trends = new HashMap<>();
        net.sprocketgames.mainframe.core.RecordingPool volume;
        long queryTick = Long.MIN_VALUE;
    }
    private final Map<UUID,GraphRun> runs = new HashMap<>();
    private final Map<UUID,Observation> observations = new HashMap<>();
    private final WorkloadScheduler scheduler = new WorkloadScheduler();
    private Map<Service,Integer> admittedMemory = Map.of();
    private WorkloadScheduler.Allocation allocation = new WorkloadScheduler.Allocation(0,0,0);
    private List<LogicProgram> admittedGraphs = List.of();
    private long admissionRevision = -1, scheduleRevision = -1;
    private int previousSlots = -1;
    private boolean driveAvailable;
    private final Map<UUID,Integer> loggingCadence=new HashMap<>();
    private final Map<UUID,DashboardLease> dashboardViews=new LinkedHashMap<>();
    private record DashboardLease(UUID board,long until,Board draft,Requester requester){}
    private final Map<UUID,Frame> dashboardFrames=new LinkedHashMap<>();
    private static final int MAX_WIDGET_UPDATES=4;
    private static final int PLOT_CACHE_LIMIT=256, QUERY_SLICES_PER_VISIT=4, RECORDS_PER_VISIT=4;
    private record Binding(PhysicalKey key,Object target){}
    private static final class Frame{
        Board board;
        final List<StarterRule.Reading> values;
        final long[] nextUpdate;
        final List<List<Binding>> bindings;
        int cursor;
        Frame(net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board board){
            this.board=board;nextUpdate=new long[board.widgets().size()];
            values=new ArrayList<>(java.util.Collections.nCopies(nextUpdate.length,StarterRule.Reading.missing()));
            bindings=new ArrayList<>(Collections.nCopies(nextUpdate.length,List.of()));
        }
    }
    private Set<UUID> activeBoards=Set.of();
    private int dashboardMemoryMb, queryMemoryMb;
    private int dashboardCursor;
    public void subscribe(UUID session,UUID board){
        dashboardViews.values().removeIf(lease->lease.until<time());
        if(cpu.controlRoom.get(board)==null){dashboardViews.remove(session);return;}
        if(dashboardViews.size()<64 || dashboardViews.containsKey(session))dashboardViews.put(session,new DashboardLease(board,time()+65,null,null));
    }
    // A draft uses a private session lease and never enters the saved dashboard library.
    public void previewDashboard(UUID lease,Board board,UUID actor){
        if(board==null){dashboardViews.remove(lease);return;}
        if(dashboardViews.containsKey(lease) || dashboardViews.size()<64)
            dashboardViews.put(lease,new DashboardLease(lease,time()+65,board,Requester.capture(actor)));
    }
    private Board workloadBoard(UUID id){
        var lease=dashboardViews.get(id);
        return lease!=null && lease.draft()!=null?lease.draft():cpu.controlRoom.get(id);
    }
    public void finishPreview(UUID lease,Board saved){
        var preview=dashboardFrames.remove(lease);
        dashboardViews.remove(lease);
        if(preview!=null && preview.board.sameReadings(saved)){
            preview.board=saved;
            dashboardFrames.put(saved.id(),preview);
        }
    }
    private void dashboards(long now){
        dashboardViews.values().removeIf(lease->lease.until<now);
        var requested=new LinkedHashSet<UUID>();
        dashboardViews.values().forEach(lease->requested.add(lease.board));
        var panels=net.sprocketgames.mainframe.hardware.display.DisplaySystem.panels(cpu,owner());
        for(var panel:panels)if(panel.board()!=null)requested.add(panel.board());
        // Reserve current screens first. Prepare the next page with normal paid polls
        // before the playlist changes, without keeping the entire playlist resident.
        for(var panel:panels){
            var profile=panel.profile();
            if(!profile.cycling() || profile.playlist().size()<2)continue;
            var next=profile.current(panel.primary(),now+Math.min(40,profile.interval()));
            if(next!=null)requested.add(next);
        }
        requested.removeIf(id->workloadBoard(id)==null);
        var budget=new WorkloadScheduler.MemoryBudget(previousSlots-allocation.memoryMb()-queryMemoryMb);
        dashboardMemoryMb=0;
        var active=new LinkedHashSet<UUID>();
        for(var id:requested){
            int mb=ComputingResources.dashboardMb(workloadBoard(id).widgets().size());
            boolean admit=budget.reserve(mb);
            if(admit) dashboardMemoryMb+=mb;
            scheduler.reserve(new Job(Service.DASHBOARD,id),admit?mb:0,admit?Wait.NONE:Wait.RAM);
            if(admit)active.add(id);
        }
        activeBoards=active;
        scheduler.retain(Service.DASHBOARD,requested);
        dashboardFrames.keySet().retainAll(active);
    }
    private void updateDashboard(long now){
        if(activeBoards.isEmpty())return;
        var ids=List.copyOf(activeBoards);
        var id=ids.get(Math.floorMod(dashboardCursor++,ids.size()));
        var board=workloadBoard(id);var job=new Job(Service.DASHBOARD,id);
        if(board==null || !online()){dashboardFrames.remove(id);scheduler.waiting(job,Wait.POWER);return;}
        var frame=dashboardFrames.get(id);
        if(frame==null || !frame.board.sameReadings(board)){
            frame=new Frame(board);dashboardFrames.put(id,frame);
        }
        frame.board=board;
        var lease=dashboardViews.get(id);
        var requester=lease==null?null:lease.requester();
        if(requester==null)sampleDashboard(now,board,job,frame,owner());
        else try(var access=requester.resume()) {
            if(!requester.active() || !permits(requester.actor())){dashboardFrames.remove(id);return;}
            sampleDashboard(now,board,job,frame,requester.actor());
        }
    }
    private void sampleDashboard(long now,Board board,Job job,Frame frame,UUID actor){
        int size=board.widgets().size(),paid=0;
        for(int checked=0;checked<size && paid<MAX_WIDGET_UPDATES;checked++){
            int index=frame.cursor;frame.cursor=(index+1)%size;
            var widget=board.widgets().get(index);
            if(now<frame.nextUpdate[index] || widget.source()==null && !widget.control())continue;
            if(!fund(job,1))return;
            paid++;scheduler.complete(job);
            var source=widget.source();
            var binding=new ArrayList<Binding>(1);
            StarterRule.Reading result=widget.control()?(widget.output()==null?StarterRule.Reading.missing():RoutedControl.commandState(this,widget.output(),actor)):
                    poll(new SampleKey(source.device(),source.input(),source.resource()),actor,now,false,binding);
            if(result==null){scheduler.waiting(job,Wait.TURN);continue;}
            frame.values.set(index,result);
            frame.bindings.set(index,binding);
            frame.nextUpdate[index]=now+widget.format().interval();
        }
    }
    public List<StarterRule.Reading> dashboardValues(UUID id,UUID actor){
        var board=workloadBoard(id);var frame=dashboardFrames.get(id);
        if(board==null || frame==null || !frame.board.sameReadings(board) || !online() || !permits(actor))return List.of();
        var visible=new ArrayList<StarterRule.Reading>();
        for(int i=0;i<board.widgets().size();i++){
            var key=board.widgets().get(i).source();
            var saved=frame.values.get(i);
            if(key!=null && saved.available()){
                // A second consumer may already have sampled a replacement at the same
                // address. Never pair the previous frame with that new target.
                var binding=new ArrayList<Binding>(1);
                var value=poll(new SampleKey(key.device(),key.input(),key.resource()),actor,time(),true,binding);
                if(value==null || !value.available() || !frame.bindings.get(i).equals(binding)
                        || time()>frame.nextUpdate[i]+Math.max(20,activeBoards.size()*2))saved=StarterRule.Reading.missing();
            }
            var widget=board.widgets().get(i);
            if(widget.control() && widget.output()!=null && saved.available())saved=RoutedControl.commandState(this,widget.output(),actor);
            visible.add(saved);
        }
        return visible;
    }
    public Map<UUID,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame> chartWidgets(net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board board,UUID actor){
        return chartWidgets(board,actor,board==null?null:board.id());
    }
    public Map<UUID,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame> chartWidgets(Board board,UUID actor,UUID workload){
        if(board==null || !activeBoards.contains(workload) || !online() || !permits(actor))return Map.of();
        var pool=cpu.recordingPool(actor);
        if(pool==null)return Map.of();
        var result=new HashMap<UUID,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame>();
        long now=time();
        for(var widget:board.widgets())if(widget.kind()==net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Kind.CHART && widget.output()!=null && !result.containsKey(widget.output())){
            var chart=cpu.controlRoom.chart(widget.output());if(chart==null)continue;
            var live=widgetQueries.get(chart.id());
            if(live==null || live.revision!=chart.revision() || live.pool!=pool){
                live=new WidgetQuery(chart.revision(),pool);widgetQueries.put(chart.id(),live);
            }
            live.last=now;
            if(live.requested==0 || live.published==live.requested)
                live.requested=ControlRoomLibrary.chartWindowEnd(now);
            int bins=ControlRoomLibrary.chartBuckets(chart);
            long end=live.requested;
            long start=Math.max(0,end-chart.ticks());
            var series=chart.series().stream().map(line->plot(line.key(),start,end,bins,actor)).toList();
            boolean ready=true;
            for(int i=0;i<series.size();i++)if(series.get(i).isEmpty() && !plotReady(chart.series().get(i).key(),start,end,bins,actor)){ready=false;break;}
            var frame=new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame(chart,start,end,series,ready?"chart_no_readings":"chart_loading");
            if(ready)live.published=end;
            else if(live.published>0 && live.published!=end){
                long prior=Math.max(0,live.published-chart.ticks());
                var previous=new ArrayList<List<net.sprocketgames.mainframe.core.RecordingPool.Bucket>>();
                for(var line:chart.series()){
                    var cached=plots.get(new PlotKey(line.key(),prior,live.published,bins));
                    if(cached==null || cached.pool!=pool || cached.published==null || !cached.published.readable())break;
                    cached.last=now;previous.add(cached.result);
                }
                if(previous.size()==chart.series().size())
                    frame=new net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame(chart,prior,live.published,previous,"chart_no_readings");
            }
            result.put(chart.id(),frame);
        }
        return result;
    }
    private static final class WidgetQuery{
        final long revision;
        final net.sprocketgames.mainframe.core.RecordingPool pool;
        long requested,published,last;
        WidgetQuery(long revision,net.sprocketgames.mainframe.core.RecordingPool pool){this.revision=revision;this.pool=pool;}
    }
    private final Map<UUID,WidgetQuery> widgetQueries=new HashMap<>();
    AdvancedNetwork sensorSettingsHost(UUID device,UUID actor) {
        if(localEndpoint(device,true,actor)!=null)return this;
        for(var peer:neighbours(actor))if(routedEndpoint(peer,device,true,actor)!=null)return peer;
        return null;
    }

    public int configuredPoll(UUID device,UUID actor) {
        var host=sensorSettingsHost(device,actor);
        return host==null || host.cpu==null?0:host.cpu.programs().pollTicks(device);
    }

    public int effectivePoll(UUID device){
        if(localEndpoint(device,true,owner())!=null)return localCadence(device);
        for(var peer:neighbours(owner()))if(routedEndpoint(peer,device,true,owner())!=null)
            return Math.min(peer.localCadence(device),loggingCadence.getOrDefault(device,Integer.MAX_VALUE));
        return localCadence(device);
    }
    private final Map<AdvancedNetwork,Long> remoteLoggers=new java.util.WeakHashMap<>();
    private int localCadence(UUID device){
        int period=Math.min(cpu==null?20:cpu.programs().pollTicks(device),loggingCadence.getOrDefault(device,Integer.MAX_VALUE));
        remoteLoggers.values().removeIf(expiry->expiry<time());
        for(var peer:remoteLoggers.keySet()){
            int interval=peer.loggingCadence.getOrDefault(device,Integer.MAX_VALUE);
            if(interval<period && !peer.removed() && peer.online() && peer.neighbours(peer.owner()).contains(this)
                    && localEndpoint(device,true,peer.owner())!=null)period=interval;
        }
        return period;
    }
    private static final Job RECORDING_PAGE = new Job(Service.RECORDING_POOL,"logging service");
    public WorkloadScheduler workloads() { return scheduler; }
    public List<WorkloadScheduler.Usage> workloadUsage() {
        var entries = new ArrayList<>(scheduler.usage());
        var system = PowerSystem.baseline(cpu);
        if (system != null) entries.add(system);
        return List.copyOf(entries);
    }
    public record ProcessUse(WorkloadScheduler.Usage usage,double cpuRate,double powerRate,UUID target,HistoryLog.Channel channel){}
    private final Map<Job,WorkloadScheduler.Usage> previousCounters=new HashMap<>();
    private List<ProcessUse> currentRates=List.of();
    private long sampledAt=-1000;
    public List<ProcessUse> processRates(){
        long now=time(),ticks=now-sampledAt;
        if(ticks>=0 && ticks<20)return currentRates;
        var next=new ArrayList<ProcessUse>();
        var counters=workloadUsage();
        for(var item:counters){
            var old=previousCounters.get(item.job());
            double rate=-1,fe=-1;
            if(ticks>0 && ticks<=120 && old!=null){
                rate=Math.max(0,item.cpuUnits()-old.cpuUnits())/(double)ticks;
                fe=Math.max(0,item.workFeQuarters()-old.workFeQuarters())/(ticks*(double)net.sprocketgames.mainframe.core.WorkEnergy.QUARTERS_PER_FE);
            }
            Object id=item.job().id();
            HistoryLog.Channel source=id instanceof HistoryLog.Channel key?key:id instanceof PlotKey range?range.channel:id instanceof SampleKey k?new HistoryLog.Channel(k.device,k.input,k.resource):null;
            UUID target=id instanceof UUID uuid?uuid:source==null?null:source.device();
            next.add(new ProcessUse(item,rate,fe,target,source));
        }
        previousCounters.clear();
        for(var item:counters)previousCounters.put(item.job(),item);
        currentRates=List.copyOf(next);sampledAt=now;
        return currentRates;
    }
    private int productionMemoryMb,simulationMemoryMb;
    private final GpuWork gpu=new GpuWork();
    public GpuWork gpu(){return gpu;}
    public int productionRam(){
        return Math.max(0,previousSlots-allocation.memoryMb()-queryMemoryMb-dashboardMemoryMb-productionMemoryMb);
    }
    public boolean reserveProduction(Job job,int amount){
        boolean admitted=amount>=0 && amount<=productionRam();
        if(admitted){
            productionMemoryMb+=amount;
            if(job.service()==Service.SIMULATION)simulationMemoryMb+=amount;
        }
        scheduler.reserve(job,admitted?amount:0,admitted?Wait.NONE:Wait.RAM);
        return admitted;
    }
    public int productionWork(Job job,int requested){
        int paid=PowerSystem.requestWork(cpu,requested);
        scheduler.production(job,paid,time(),paid>0?Wait.NONE:PowerSystem.shortage(cpu));
        return paid;
    }
    public WorkloadScheduler.Allocation allocation() { return allocation; }
    private boolean fund(Job job,int cost) {
        return scheduler.fund(job,cost,time(),n -> PowerSystem.requestWork(cpu,n),() -> PowerSystem.shortage(cpu));
    }
    private void admit(boolean storage) {
        var book = cpu.programs();
        int slots = PowerSystem.canRun(level,cpu.getBlockPos()) ? cpu.formation().memoryMb() : 0;
        if (admissionRevision == book.revision() && previousSlots == slots && driveAvailable == storage
                && scheduleRevision == cpu.scheduleVersion()) return;
        if (scheduleRevision != cpu.scheduleVersion() || storage != driveAvailable) pendingWrites.clear();
        admissionRevision = book.revision();
        previousSlots = slots;
        driveAvailable = storage;
        scheduleRevision = cpu.scheduleVersion();
        var channels = cpu.recordingChannels();
        var budget = new WorkloadScheduler.MemoryBudget(slots);
        budget.reserve(Service.SYSTEM,ComputingResources.OS_MB);
        budget.reserve(Service.AUTOMATION,0);
        budget.reserve(Service.RECORDING,0);
        var previous = admittedGraphs;
        admittedGraphs = book.active(net.sprocketgames.mainframe.core.ProgramBook.MAX_PROGRAMS).stream()
                .filter(graph -> budget.reserve(Service.AUTOMATION,ComputingResources.automationMb(graph.nodes().size()))).toList();
        var sensors = new HashSet<UUID>();
        int count = 0;
        if (storage) for (var channel : channels) {
            int amount = (count == 0 ? ComputingResources.LOGGER_MB : 0)
                    + (sensors.contains(channel.device()) ? 0 : ComputingResources.SENSOR_MB);
            if (!budget.reserve(Service.RECORDING,amount)) break;
            sensors.add(channel.device());
            count++;
        }
        allocation = new WorkloadScheduler.Allocation(admittedGraphs.size(),count,slots-budget.remaining());
        admittedMemory = budget.allocations();
        loggingCadence.clear();
        for(var channel:channels.subList(0,allocation.recordingCount()))
            loggingCadence.merge(channel.device(),cpu.loggingSettings().interval(channel),Math::min);
        int loggerBase = count == 0 ? 0 : ComputingResources.LOGGER_MB;
        scheduler.reserve(RECORDING_PAGE,loggerBase,Wait.NONE);
        scheduler.complete(RECORDING_PAGE);
        var admitted = new HashSet<UUID>();
        for(var graph : admittedGraphs) admitted.add(graph.id());
        if (previous.stream().anyMatch(graph -> !admitted.contains(graph.id()))) RoutedControl.withdraw(this,false);
        var configured = new HashSet<UUID>();
        for(var graph : book.programs()) {
            configured.add(graph.id());
            boolean running = admitted.contains(graph.id());
            scheduler.reserve(new Job(Service.AUTOMATION,graph.id()),running ? ComputingResources.automationMb(graph.nodes().size()) : 0,
                    running ? Wait.NONE : graph.enabled() ? Wait.RAM : Wait.DISABLED);
        }
        scheduler.retain(Service.AUTOMATION, configured);
        runs.keySet().retainAll(admitted);
        observations.keySet().retainAll(admitted);
        memory.keySet().retainAll(admitted);
        scheduler.retain(Service.RECORDING, new HashSet<>(channels));
        pendingWrites.keySet().retainAll(channels.subList(0,allocation.recordingCount()));
        for(int i=0;i<channels.size();i++) {
            boolean running = i < allocation.recordingCount();
            scheduler.reserve(new Job(Service.RECORDING,channels.get(i)),running && sensors.remove(channels.get(i).device()) ? ComputingResources.SENSOR_MB : 0,
                    running ? Wait.NONE : storage ? Wait.RAM : Wait.STORAGE);
        }
        if (dashboardMemoryMb + queryMemoryMb > budget.remaining()) {
            releaseQueryMemory();
            dashboards(time());
        }
    }
    private long nextSurvey, revision = -1;
    private Survey survey;
    private int cursor, waiting;
    private WiredNetwork.Status status = WiredNetwork.Status.INCOMPLETE;

    public static void install(Function<BlockState,WiredNetwork.Node> classify) {
        classifier = classify;
        PassiveCableCache.install();
        RoutedControl.install();
        CpuLifecycle.listen(cpu -> NETWORKS.put(cpu,new AdvancedNetwork(cpu)), cpu -> {
            var network = NETWORKS.remove(cpu);
            if (network != null) network.clear();
        });
        NeoForge.EVENT_BUS.addListener(AdvancedNetwork::tick);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            productionHosts.clear(); SAMPLES.clear(); NETWORKS.clear(); DESKS.clear(); ROUTERS.clear(); STARTERS.clear(); STARTER_WATCH.clear(); REBUILDS.clear(); DUE.clear(); radioPresent=false;
        });
    }
    static WiredNetwork.Node classify(BlockState state) {return classifier.apply(state);}
    private final InstallationMonitor monitoring=new InstallationMonitor(this);
    private AdvancedNetwork(BlockEntity block) {
        hostBlock=block; controller=(WiredDevice)block;
        cpu=block instanceof CpuEntity assembled?assembled:null;
        level = (ServerLevel) block.getLevel();
        system=cpu==null?null:new SystemTelemetry(this,cpu);
        if (cpu != null) {
            scheduler.register(4,this::execute);
            scheduler.register(1,this::record);
            scheduler.register(20,this::dashboards);
            scheduler.register(1,this::updateDashboard);
            scheduler.register(1,this::querySlice);
            scheduler.register(1,this::eraseSlice);
        }
    }
    UUID id(){return controller.deviceId();}
    private UUID owner(){return controller.ownerId();}
    long time(){return level.getGameTime();}
    boolean removed(){return hostBlock.isRemoved();}
    public static void seenRadio(){radioPresent=true;}
    public static void watchStarter(BlockEntity block){
        STARTER_WATCH.put(block,0L);
        net.sprocketgames.mainframe.hardware.SnowMelt.watch(block);
    }
    public static void forgetStarter(BlockEntity block){
        net.sprocketgames.mainframe.hardware.SnowMelt.forget(block);
        STARTER_WATCH.remove(block);var previous=STARTERS.remove(block);
        if(previous!=null)previous.clear();
    }
    static AdvancedNetwork starter(BlockEntity block,boolean equipped){
        if(!equipped){var old=STARTERS.remove(block);if(old!=null)old.clear();return null;}
        var network=STARTERS.computeIfAbsent(block,AdvancedNetwork::new);
        network.discover(network.time());
        return network;
    }
    WiredNetwork.Status status(){return status;}
    public boolean invalidCableRoute(){return status==WiredNetwork.Status.BRANCHED;}
    public static void releaseStarterControl(BlockEntity block){
        var host=STARTERS.get(block);if(host!=null)RoutedControl.withdraw(host,false);
    }
    public static boolean starterCommand(BlockEntity block,UUID actuator,UUID actor,int strength,boolean hold){
        var host=STARTERS.get(block);
        if(host==null || !host.online())return false;
        var destination=host.destination(actuator,actor);
        if(destination==null)return false;
        int requested=hold?RoutedControl.appliedSignal(host,destination,actuator):strength;
        RoutedControl.offerSignal(host,destination,actuator,actor,requested);return true;
    }
    private static void refreshStarters(){
        if(!radioPresent || STARTER_WATCH.isEmpty())return;
        var next=STARTER_WATCH.pollFirstEntry();var block=next.getKey();
        if(block.isRemoved() || !(block.getLevel() instanceof ServerLevel world)){forgetStarter(block);return;}
        long now=world.getGameTime(), due=next.getValue();
        var device=(WiredDevice)block;
        if(now>=due && device.ownerId()!=null && LoadedWorld.blockEntity(world,block.getBlockPos())==block) {
            var existing=STARTERS.get(block);
            if(existing!=null)existing.discover(now);
            else new StarterNetwork(world,block.getBlockPos(),device.ownerId(),classifier).discover();
            due=now+(STARTERS.containsKey(block)?40:200)+Math.floorMod(device.deviceId().hashCode(),11);
        }
        STARTER_WATCH.put(block,due);
    }
    public static void displayRoute(DisplayRoute route) { display = route; }
    public static boolean graphics(ServerLevel level, BlockPos pos, UUID actor, CpuEntity cpu) {
        return display != null && display.find(level,pos,actor) == cpu;
    }
    public static AdvancedNetwork remote(CpuEntity cpu, net.minecraft.server.level.ServerPlayer player) {
        var network=forCpu(cpu);
        return network!=null && !cpu.formation().graphicsControllers().isEmpty()
                && network.wirelessSignal(player)==Signal.CONNECTED ? network : null;
    }
    public enum Signal { CONNECTED, OFFLINE, DENIED, OUT_OF_RANGE }
    /** The wireless link is independent of the graphics needed to serve a desktop. */
    public Signal wirelessSignal(net.minecraft.server.level.ServerPlayer player) {
        var actor=player.getUUID();
        if(cpu==null || cpu.formation()==null)return Signal.OFFLINE;
        if(!canView(actor))return Signal.DENIED;
        if(!PowerSystem.canRun(level,cpu.getBlockPos()))return Signal.OFFLINE;
        boolean denied=false;
        for (var entry:cpu.formation().communications().entrySet()) {
            var p=entry.getKey(); BlockPos array=new BlockPos(p.x(),p.y(),p.z());
            if (!AccessPolicy.allowed(level,array,actor)) {denied=true;continue;}
            if (player.level()!=level) {
                if(cpu.formation().quantumCommunications()) return Signal.CONNECTED;
            } else {
                long range=tabletRange(entry.getValue());
                if(range>0 && player.distanceToSqr(array.getCenter())<=(double)range*range) return Signal.CONNECTED;
            }
        }
        return denied?Signal.DENIED:Signal.OUT_OF_RANGE;
    }
    private static void tick(ServerTickEvent.Post event) {
        if (!event.getServer().isRunning()) return;
        int continuations = Math.min(2, REBUILDS.size());
        for (int i = 0; i < continuations; i++) {
            var network = REBUILDS.removeFirst();
            if (network.removed() || network.cpu != null && network.cpu.formation() == null) network.clear();
            else network.nextSegment();
        }
        refreshStarters();
        for(var network:List.copyOf(STARTERS.values()))
            if(!network.removed() && LoadedWorld.blockEntity(network.level,network.hostBlock.getBlockPos())==network.hostBlock)
                network.runManufacturing();
        int count = NETWORKS.size();
        for (int i = 0; i < count; i++) {
            var entry = NETWORKS.pollFirstEntry();
            if(entry==null)break;
            var network = entry.getValue();
            if (network.cpu.isRemoved() || network.cpu.formation() == null) { network.clear(); continue; }
            NETWORKS.put(entry.getKey(),network);
            if (LoadedWorld.blockEntity(network.level,network.hostBlock.getBlockPos()) != network.hostBlock) continue;
            long now = network.level.getGameTime();
            if (now >= network.nextSurvey && network.survey == null) DUE.add(network);
            boolean storage = !network.cpu.recordingChannels().isEmpty() && network.cpu.recordingPool(network.owner()) != null;
            if (network.revision != network.cpu.programs().revision()) {
                network.settingsChanged();
                network.cpu.faults.retain(network.cpu.programs());
                network.revision = network.cpu.programs().revision();
            }
            network.productionMemoryMb=0;
            network.simulationMemoryMb=0;
            network.admit(storage);
            network.scheduler.visit(now);
            net.sprocketgames.mainframe.hardware.MiningService.collect(network,now);
            if((now&1)==0)net.sprocketgames.mainframe.hardware.BioNode.process(network,now);
            net.sprocketgames.mainframe.manufacturing.Orders.tick(network,now);
            network.runManufacturing();
            if((now&1)!=0)net.sprocketgames.mainframe.hardware.BioNode.process(network,now);
            network.gpu.dispatch(network,now);
            network.monitoring.tick(now);
        }
        if (!DUE.isEmpty()) {
            var network = DUE.removeFirst();
            if (network.removed() || network.cpu.formation() == null) network.clear();
            else network.discover(network.time());
        }
    }
    private void releaseOrders(Map<UUID,Terminal> before,Map<UUID,Terminal> after){
        if(cpu==null)return;
        for(var entry:before.entrySet()){
            var endpoint=entry.getValue();
            if(endpoint.equals(after.get(entry.getKey())))continue;
            if(LoadedWorld.blockEntity(endpoint.level,endpoint.pos) instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity machine)
                machine.orders.disconnected(cpu.computerId());
        }
    }
    private void unindex() {
        for(var endpoints:List.of(producers,simulationPorts))for(var endpoint:endpoints.values()){
            var hosts=productionHosts.get(endpoint);
            if(hosts!=null){hosts.remove(this);if(hosts.isEmpty())productionHosts.remove(endpoint);}
        }
        producers.clear();productionDevices=List.of();
        simulationPorts.clear();simulationIds=List.of();
        for (var e : terminals.entrySet()) {
            Terminal key = new Terminal(worlds.get(e.getKey()),e.getValue());
            var owners = DESKS.get(key);
            if (owners != null) { owners.remove(this); if (owners.isEmpty()) DESKS.remove(key); }
        }
        for(var id:routers.keySet()) {
            var hosts=ROUTERS.get(id);if(hosts!=null){hosts.remove(this);if(hosts.isEmpty())ROUTERS.remove(id);}
        }
    }
    private void clear() {
        survey = null;
        REBUILDS.remove(this);
        DUE.remove(this);
        releaseOrders(producers,Map.of());
        unindex();
        productionTasks=new ProductionTask[0];
        RoutedControl.withdraw(this,true);
        pendingWrites.clear(); memory.clear(); observations.clear(); runs.clear(); scheduler.invalidate(Service.AUTOMATION); admissionRevision = -1;
        sensors.clear(); actuators.clear(); terminals.clear(); routes.clear();worlds.clear();routers.clear();bridges.clear();
    }
    private void discover(long now) {
        if (survey != null) return;
        survey = new Survey();
        nextSurvey = now + 40 + Math.floorMod(id().hashCode(),11);
        if(cpu==null)survey.add(new Terminal(level,hostBlock.getBlockPos()));
        else for (Pos p : cpu.formation().networkControllers()) {
            survey.add(new Terminal(level,new BlockPos(p.x(),p.y(),p.z())));
        }
        nextSegment();
    }
    private void nextSegment() {
        var scan = survey;
        if (scan.scheduled.size() > 64) { fail(WiredNetwork.Status.LIMIT); return; }
        if (!scan.remaining.isEmpty()) {
            var seed=scan.remaining.remove();
            BlockPos pos=seed.pos;var world=seed.level;
            if (!AccessPolicy.allowed(world,pos,owner()) || !(LoadedWorld.blockEntity(world,pos) instanceof WiredDevice entry)
                    || !AccessPolicy.teammate(entry.ownerId(),owner())) { fail(WiredNetwork.Status.INCOMPLETE); return; }
            StarterNetwork route = new StarterNetwork(world,pos,owner(),classifier);
            route.discover(false);
            if (route.status() != WiredNetwork.Status.READY) { fail(route.status()); return; }
            scan.segments.add(route);
            for(var e:route.infrastructure().entrySet()) {
                if(!(world.getBlockEntity(e.getKey()) instanceof WiredDevice part))continue;
                if(e.getValue()!=WiredNetwork.Node.BRIDGE)continue;
                if(!(part instanceof CpuEntity bridge))continue;
                var far=WirelessBridges.accepted(bridge,owner());
                if(far==null)continue;
                var peer=new net.sprocketgames.mainframe.core.DeviceLinks.Peer(
                        net.sprocketgames.mainframe.terminal.StationPlatform.dimension(world),far.getBlockPos().asLong(),
                        far.deviceId(),net.sprocketgames.mainframe.core.DeviceLinks.Kind.BRIDGE);
                scan.bridges.add(new Bridge(new LocatedEnd(world,e.getKey(),part),peer));
                scan.add(new Terminal(world,far.getBlockPos()));
            }
        }
        if (!scan.remaining.isEmpty()) { REBUILDS.add(this); return; }
        survey = null;
        if (scan.segments.size() > 1 && (scan.segments.stream().anyMatch(route -> !route.valid())
                || scan.bridges.stream().anyMatch(b -> RadioLinks.partner(b.source.world,b.source.pos,b.source.device,b.peer,owner()) == null))) {
            fail(WiredNetwork.Status.INCOMPLETE); return;
        }
        // A periodic survey should not interrupt work on unchanged machines.
        Map<UUID,Terminal> previous=cpu==null?Map.of():Map.copyOf(producers);
        indexSurvey(scan);
        releaseOrders(previous,producers);
    }
    private void indexSurvey(Survey scan){
        unindex(); sensors.clear(); actuators.clear(); terminals.clear(); routes.clear();worlds.clear();routers.clear();bridges.clear();
        routes.addAll(scan.segments);
        bridges.addAll(scan.bridges);
        status = WiredNetwork.Status.READY;
        Set<UUID> seen = new HashSet<>();
        Set<UUID> hubs = new HashSet<>();
        for (var route : routes) {
            var world = route.level();
            if (!merge(seen,sensors,route.sensors(),world) || !merge(seen,actuators,route.actuators(),world) || !merge(seen,terminals,route.terminals(),world)) {
                fail(WiredNetwork.Status.CONFLICT); return;
            }
            for (var e : route.infrastructure().entrySet()) {
                if (e.getValue()==WiredNetwork.Node.HUB && LoadedWorld.blockEntity(world,e.getKey()) instanceof CpuEntity hub)
                    hubs.add(hub.deviceId());
                if(e.getValue()==WiredNetwork.Node.MACHINE && LoadedWorld.blockEntity(world,e.getKey()) instanceof CpuEntity port){
                    if(!seen.add(port.deviceId())){fail(WiredNetwork.Status.CONFLICT);return;}
                    simulationPorts.put(port.deviceId(),new Terminal(world,e.getKey()));
                }
                if(e.getValue()==WiredNetwork.Node.MACHINE && LoadedWorld.blockEntity(world,e.getKey()) instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity m){
                    if(!seen.add(m.deviceId())){fail(WiredNetwork.Status.CONFLICT);return;}
                    producers.put(m.deviceId(),new Terminal(world,e.getKey()));
                }
                if (e.getValue() == WiredNetwork.Node.ROUTER && LoadedWorld.blockEntity(world,e.getKey()) instanceof WiredDevice part) {
                    seen.add(part.deviceId()); routers.put(part.deviceId(),new Terminal(world,e.getKey()));
                }
            }
        }
        seen.removeAll(hubs);
        int capacity=cpu==null?NetworkConfig.ADDRESSES.get():addressCapacity(cpu);
        if (!seen.isEmpty() && capacity==0) { fail(WiredNetwork.Status.INCOMPLETE); return; }
        var book=controller.addressBook();
        if (book.reconcile(seen, Math.max(1,capacity))) hostBlock.setChanged();
        for (var devices : List.of(sensors,actuators,terminals)) devices.keySet().removeIf(id -> !hubs.contains(id) && book.address(id) == 0);
        producers.keySet().removeIf(id->book.address(id)==0);
        simulationPorts.keySet().removeIf(id->book.address(id)==0);
        simulationIds=simulationPorts.entrySet().stream().filter(e->{
            var at=e.getValue();
            return LoadedWorld.blockEntity(at.level,at.pos) instanceof CpuEntity port
                    && !softwarePeripheral(port);
        }).map(Map.Entry::getKey).toList();
        productionDevices=List.copyOf(producers.keySet());
        rebuildProduction();
        scheduler.retain(Service.MANUFACTURING,producers.keySet());
        for(var endpoints:List.of(producers,simulationPorts))for(var endpoint:endpoints.values())
            productionHosts.computeIfAbsent(endpoint,k->new HashSet<>()).add(this);
        routers.keySet().removeIf(id->book.address(id)==0);
        waiting=(int)seen.stream().filter(id->book.address(id)==0).count();
        if(cpu!=null){
            terminals.forEach((id,pos)->DESKS.computeIfAbsent(new Terminal(worlds.get(id),pos),k->new HashSet<>()).add(this));
            for(var devices:List.of(sensors,actuators))devices.forEach((id,pos)->{
                if(cpu.programs().name(id).isEmpty())return;
                var block=LoadedWorld.blockEntity(worlds.get(id),pos);
                if(block instanceof ControlEndpoint endpoint)adoptLegacyName(endpoint,block);
            });
        }
        routers.keySet().forEach(id->ROUTERS.computeIfAbsent(id,k->new HashSet<>()).add(this));
    }
    public Map<UUID,CpuEntity> wirelessBridges(UUID actor){
        if(!online() || !permits(actor))return Map.of();
        var result=new LinkedHashMap<UUID,CpuEntity>();
        for(var route:routes){
            route.infrastructure().forEach((pos,type)->{
                if(type==WiredNetwork.Node.BRIDGE && LoadedWorld.blockEntity(route.level(),pos) instanceof CpuEntity bridge
                        && WirelessBridges.accessible(bridge,actor))result.put(bridge.deviceId(),bridge);
            });
        }
        for(var edge:bridges){
            var far=RadioLinks.partner(edge.source.world,edge.source.pos,edge.source.device,edge.peer,actor);
            if(far!=null && far.device() instanceof CpuEntity bridge)result.put(bridge.deviceId(),bridge);
        }
        return result;
    }
    private boolean merge(Set<UUID> seen, Map<UUID,BlockPos> all, Map<UUID,BlockPos> route,ServerLevel world) {
        for (var item : route.entrySet()) {
            var id=item.getKey();var pos=item.getValue();
            if(!seen.add(id)){
                if(worlds.get(id)!=world)return false;
                var node=classify(world.getBlockState(pos));
                if(node!=WiredNetwork.Node.SENSOR && node!=WiredNetwork.Node.ACTUATOR && node!=WiredNetwork.Node.HUB)return false;
                // A Broadcast Hub exposes both roles through the same device identity.
                if(!pos.equals(all.get(id)) && !(node==WiredNetwork.Node.HUB && all==actuators && pos.equals(sensors.get(id))))return false;
            }
            all.put(id,pos);worlds.put(id,world);
        }
        return true;
    }
    private void fail(WiredNetwork.Status reason) { clear(); status = reason; }
    private boolean valid() {
        // Viewing a computer cannot give its hardware or cables the viewer's permissions.
        try (var automated=AccessPolicy.automation()) {
            return status == WiredNetwork.Status.READY && !removed() && (cpu==null
                    ? AccessPolicy.allowed(level,hostBlock.getBlockPos(),owner())
                    : cpu.readable() && cpu.formation()!=null && CpuLifecycle.structureAllowed(cpu,owner()))
                    && routes.stream().allMatch(StarterNetwork::valid)
                    && bridges.stream().allMatch(b-> RadioLinks.partner(b.source.world,b.source.pos,b.source.device,b.peer,owner())!=null);
        }
    }
    boolean online() { return (cpu==null?hostBlock instanceof PoweredStarter sealed && sealed.starterPower().stored()>0:
            PowerSystem.canRun(level,cpu.getBlockPos())) && valid(); }
    boolean payRemoteDelivery(){
        if (cpu == null) return ((PoweredStarter)hostBlock).spendStarter(4);
        var job = new Job(Service.DELIVERY,id());
        if (!fund(job,1)) return false;
        scheduler.complete(job);
        return true;
    }
    public boolean orderAccess(UUID actor){
        return cpu!=null && online() && AccessPolicy.allowed(level,cpu.getBlockPos(),actor) && permits(actor);
    }
    boolean permits(UUID actor) {
        if(!AccessPolicy.canUse(owner(),actor))return false;
        return owner().equals(actor) || (cpu==null ? AccessPolicy.allowed(level,hostBlock.getBlockPos(),actor) : CpuLifecycle.structureAllowed(cpu,actor))
                && routes.stream().allMatch(r->r.valid(actor))
                && bridges.stream().allMatch(b->RadioLinks.partner(b.source.world,b.source.pos,b.source.device,b.peer,actor)!=null);
    }
    Set<AdvancedNetwork> neighbours(UUID actor) {
        Set<AdvancedNetwork> networks=new LinkedHashSet<>();
        if(!permits(actor) || !AccessPolicy.allowed(level,hostBlock.getBlockPos(),actor))return networks;
        for(var entry:routers.entrySet()) {
            var routerId=entry.getKey();
            var here=entry.getValue();
            if(!(LoadedWorld.blockEntity(here.level,here.pos) instanceof WiredDevice router)
                    || !routerId.equals(router.deviceId()) || !AccessPolicy.canUse(router.ownerId(),actor)
                    || !AccessPolicy.allowed(here.level,here.pos,actor))continue;
            // Each computer's local survey stops at the router. Share routed access between the local surveys.
            for(var host:ROUTERS.getOrDefault(routerId,Set.of())){
                if(host!=this && here.equals(host.routers.get(routerId)) && host.permits(actor)
                        && AccessPolicy.allowed(host.level,host.hostBlock.getBlockPos(),actor)
                        && host.online())networks.add(host);
            }
        }
        return networks;
    }
    public static boolean mayUseTerminal(ServerLevel level, BlockPos pos, UUID actor) {
        return AccessPolicy.allowed(level,pos,actor) && level.getBlockEntity(pos) instanceof WiredDevice terminal
                && AccessPolicy.canUse(terminal.ownerId(),actor);
    }
    public static AdvancedNetwork atTerminal(ServerLevel level, BlockPos pos, UUID actor) {
        if (!mayUseTerminal(level,pos,actor)) return null;
        CpuEntity host = LoadedWorld.blockEntity(level,pos) instanceof CpuEntity integrated && integrated.advanced()!=null
                ? integrated : display == null ? null : display.find(level,pos,actor);
        if (host == null || !PowerSystem.canRun(level,host.getBlockPos())) return null;
        return forViewer(host,actor);
    }
    public CpuEntity cpu() { return cpu; }
    public Map<Service,Integer> memoryReservations() {
        var reserved = new java.util.EnumMap<Service,Integer>(Service.class);
        reserved.putAll(admittedMemory);
        reserved.put(Service.HISTORY, queryMemoryMb);
        reserved.put(Service.DASHBOARD, dashboardMemoryMb);
        reserved.put(Service.MANUFACTURING, productionMemoryMb-simulationMemoryMb);
        reserved.merge(Service.SIMULATION,simulationMemoryMb,Integer::sum);
        return reserved;
    }
    public static int usedMemoryMb(CpuEntity cpu) {
        var network=NETWORKS.get(cpu);
        return network==null?0:network.allocation.memoryMb()+network.dashboardMemoryMb+network.queryMemoryMb+network.productionMemoryMb;
    }
    public static AdvancedNetwork atSensor(ServerLevel world,BlockPos pos,UUID actor){
        return atPeripheral(world,pos,actor,true);
    }
    public static AdvancedNetwork atPeripheral(ServerLevel world,BlockPos pos,UUID actor,boolean sensor){
        if(!(LoadedWorld.blockEntity(world,pos) instanceof ControlEndpoint endpoint) || !endpoint.inspectionVisible(actor))return null;
        for(var net:NETWORKS.values())if(net.level==world && (sensor?net.sensors:net.actuators).containsKey(endpoint.deviceId())
                && net.localEndpoint(endpoint.deviceId(),sensor,actor)==endpoint && net.online() && net.permits(actor))return net;
        return null;
    }
    public static AdvancedNetwork forCpu(CpuEntity cpu) {
        var network=NETWORKS.get(cpu);
        return network!=null && network.valid()?network:null;
    }
    public static AdvancedNetwork forViewer(CpuEntity cpu,UUID actor) {
        var network=forCpu(cpu);
        return network!=null && network.canView(actor) ? network : null;
    }
    private boolean canView(UUID actor) {
        return AccessPolicy.allowed(level,cpu.getBlockPos(),actor) && permits(actor);
    }
    public record ControllerReading(WiredNetwork.Status status,int localDevices,int used,int capacity,int waiting) {}

    public static ControllerReading inspectController(CpuEntity cpu,BlockPos pos,UUID actor){
        var net=NETWORKS.get(cpu);
        var formation=cpu.formation();
        if(net==null || formation==null || !formation.networkControllers().contains(new Pos(pos.getX(),pos.getY(),pos.getZ()))
                || !net.permits(actor))return null;
        boolean sole=formation.networkControllers().size()==1;
        if(!net.valid())return sole?new ControllerReading(net.status==WiredNetwork.Status.READY
                ?WiredNetwork.Status.INCOMPLETE:net.status,-1,-1,-1,-1):null;
        for(var route:net.routes){
            if(!route.startsAt(net.level,pos))continue;
            int devices=route.addressedDevices(cpu.addressBook());
            return new ControllerReading(WiredNetwork.Status.READY,devices,sole?cpu.addressBook().size():-1,
                    sole?addressCapacity(cpu):-1,sole?net.waiting:-1);
        }
        return null;
    }

    public Map<UUID,BlockPos> sensors() { return Collections.unmodifiableMap(sensors); }
    public Map<UUID,BlockPos> actuators() { return Collections.unmodifiableMap(actuators); }
    public Wait recordingWait(HistoryLog.Channel channel) {
        return scheduler.waitReason(new Job(Service.RECORDING,channel));
    }
    public int waiting() { return waiting; }
    public int programsWaitingForWork() { return scheduler.limited(Service.AUTOMATION); }
    private void awaitForAdmitted(Wait reason) {
        for(var graph : admittedGraphs) scheduler.waiting(new Job(Service.AUTOMATION,graph.id()),reason);
    }
    public ConfiguredPort port(UUID actuator,UUID actor) {
        var host=destination(actuator,actor);
        if(host==null || !host.permits(actor))return null;
        var pos=host.actuators.get(actuator);
        var world=host.worlds.get(actuator);
        if(pos==null || world==null || !AccessPolicy.allowed(world,pos,actor))return null;
        var state=world.getBlockState(pos);
        var facing=net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
        return state.hasProperty(facing) && classify(state)==WiredNetwork.Node.ACTUATOR
                ? PortProbe.at(world,pos.relative(state.getValue(facing).getOpposite()),actor):null;
    }
    public static int addressCapacity(CpuEntity cpu) {
        return Math.min(NetworkConfig.addressLimit(), installedAddresses(cpu));
    }
    public static int tabletRange(int elements) { return HardwareSurvey.BLOCKS_PER_ANTENNA * Math.min(elements,HardwareSurvey.MAX_ANTENNAS_PER_ARRAY); }
    public static int installedAddresses(CpuEntity cpu) {
        return cpu.formation()==null ? 0 : cpu.formation().networkControllers().size()*net.sprocketgames.mainframe.core.HardwareSurvey.ADDRESSES_PER_CONTROLLER;
    }
    public List<Entry> systemSources(UUID actor){return measurementSources(actor,List.of());}
    public List<Entry> measurementSources(UUID actor,List<Entry> devices){
        if(system==null)return devices;
        var result=new ArrayList<>(system.entries(actor,devices,false));
        for(var peer:neighbours(actor)){
            if(peer.system!=null)result.addAll(peer.system.entries(actor,List.of(),true));
        }
        return result;
    }
    public String sourceName(UUID id,UUID actor){
        var endpoint=endpoint(id,true,actor);
        String custom=cpu.programs().name(id);
        return endpoint==null || !endpoint.inspectionVisible(actor)?custom:deviceName(endpoint,actor);
    }
    public String deviceName(ControlEndpoint endpoint,UUID actor){
        if(endpoint instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity machine){
            var host=manufacturingHost(machine,actor);
            return machine.displayName(host==null?null:host.cpu);
        }
        if(endpoint instanceof SystemTelemetry.Source source)return source.name(actor);
        if(endpoint instanceof BlockEntity block){
            var type=block.getBlockState().getBlock();
            var name=endpoint.peripheralName();
            if(name!=null){
                adoptLegacyName(endpoint,block);
                return name.displayName(type.getName()).getString();
            }
            if(cpu==null)return type.getName().getString()+" "+controller.addressBook().address(endpoint.deviceId());
            return net.sprocketgames.mainframe.hardware.AssemblyIdentity.deviceName(cpu,type.getDescriptionId(),endpoint.deviceId(),type.getName().getString());
        }
        return cpu.programs().name(endpoint.deviceId());
    }
    private void adoptLegacyName(ControlEndpoint endpoint,BlockEntity block){
        var name=endpoint.peripheralName();
        if(cpu==null || name==null || name.customised())return;
        String legacy=cpu.programs().name(endpoint.deviceId());
        if(!legacy.isEmpty())name.rename(legacy,block::setChanged);
    }

    // Resolve only the adjacent network's own bindings. Basic Computers retain
    // direct machine connections and cannot borrow a modular computer's sources.
    private ControlEndpoint routedEndpoint(AdvancedNetwork peer,UUID id,boolean sensor,UUID actor){
        var endpoint=peer.localEndpoint(id,sensor,actor);
        if((cpu==null || peer.cpu==null) && (endpoint instanceof SystemTelemetry.Source
                || endpoint instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity))return null;
        return endpoint;
    }
    public ControlEndpoint endpoint(UUID id,boolean sensor,UUID actor){
        var local=localEndpoint(id,sensor,actor);
        if(local!=null)return local;
        for(var neighbour:neighbours(actor)) {
            var endpoint=routedEndpoint(neighbour,id,sensor,actor);
            if(endpoint!=null)return endpoint;
        }
        return null;
    }
    ControlEndpoint localEndpoint(UUID id, boolean sensor, UUID actor) {
        // Keep the original computer-scoped measurement ID for modular machine bindings.
        if(cpu==null && producers.containsKey(id)){
            var machine=machine(id,actor);
            return machine!=null && machine.supportsBasicComputer()?machine:null;
        }
        if(system!=null && id!=null && id.version()==3){
            ControlEndpoint nativeDevice=sensor?system.find(id,actor):system.production(id,actor);
            if(nativeDevice!=null)return nativeDevice;
        }
        var pos = (sensor ? sensors : actuators).get(id);
        var world=worlds.get(id);
        if (pos == null || world==null || !LoadedWorld.loaded(world,pos) || !AccessPolicy.allowed(world,pos,actor) || !(world.getBlockEntity(pos) instanceof ControlEndpoint node)
                || !id.equals(node.deviceId()) || !AccessPolicy.canUse(node.ownerId(),actor)) return null;
        return node;
    }
    public record Entry(UUID id,String role,BlockPos pos,String dimension,int address,boolean routed) {
        public boolean readable(){
            return role.equals("sensor") || role.equals("system") || role.equals("bio_simulation_controller") || net.sprocketgames.mainframe.manufacturing.MachineKind.isMachine(role);
        }
    }
    public List<Entry> devices(UUID actor){
        var entries=new ArrayList<Entry>();appendDevices(entries,actor,false,true);
        for(var pad:recallPads(actor))entries.add(new Entry(pad.deviceId(),"recall_pad",pad.getBlockPos(),
                net.sprocketgames.mainframe.terminal.StationPlatform.dimension((ServerLevel)pad.getLevel()),
                controller.addressBook().address(pad.deviceId()),false));
        for(var neighbour:neighbours(actor))neighbour.appendDevices(entries,actor,true,cpu!=null && neighbour.cpu!=null);
        return entries;
    }
    Map<UUID,BlockPos> starterDevices(UUID actor,boolean sensor){
        Map<UUID,BlockPos> result=new LinkedHashMap<>();
        if(!permits(actor))return result;
        for(var device:devices(actor))if(device.role.equals(sensor?"sensor":"actuator") || producers.containsKey(device.id))
            result.putIfAbsent(device.id,device.pos);
        return result;
    }
    public boolean supervises(net.sprocketgames.mainframe.manufacturing.MachineEntity machine,UUID host){
        return id().equals(host) && (cpu!=null || machine.supportsBasicComputer()) && online();
    }
    public static boolean operating(net.sprocketgames.mainframe.manufacturing.MachineEntity machine) {
        var host = manufacturingHost(machine, machine.ownerId());
        return host != null && (host.cpu != null || machine.supportsBasicComputer()) && host.online();
    }

    public static AdvancedNetwork manufacturingHost(net.sprocketgames.mainframe.manufacturing.MachineEntity machine,UUID actor){
        if(!(machine.getLevel() instanceof ServerLevel level))return null;
        var hosts=productionHosts.get(new Terminal(level,machine.getBlockPos()));
        if(hosts==null || hosts.size()!=1)return null;
        var host=hosts.iterator().next();
        return host.machine(machine.deviceId(),actor)==machine?host:null;
    }
    public net.sprocketgames.mainframe.manufacturing.MachineEntity machine(UUID id,UUID actor){
        var endpoint=producers.get(id);
        if(endpoint==null || !valid() || !permits(actor))return null;
        return installedMachine(id,endpoint,actor);
    }
    private net.sprocketgames.mainframe.manufacturing.MachineEntity installedMachine(UUID id,Terminal endpoint,UUID actor){
        var owners=productionHosts.get(endpoint);
        if(owners==null || owners.size()!=1)return null;
        if(!(LoadedWorld.blockEntity(endpoint.level,endpoint.pos) instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity m)
                || !m.deviceId().equals(id) || !m.allowed(actor))return null;
        try (var automated=AccessPolicy.automation()) {
            return m.allowed(owner())?m:null;
        }
    }
    private List<UUID> productionDevices=List.of();

    private long lastManufacturingTick=Long.MIN_VALUE;
    public List<UUID> machineIds(){return productionDevices;}

    /** Local diagnostic range uses the same eight blocks as an open terminal. */
    public boolean nearManufacturingMachine(net.minecraft.server.level.ServerPlayer player){
        for(var entry:producers.entrySet()){
            Terminal endpoint=entry.getValue();
            if(endpoint.level==player.level() && player.distanceToSqr(endpoint.pos.getCenter())<=64
                    && machine(entry.getKey(),player.getUUID())!=null)return true;
        }
        return false;
    }

    public int manufacturingCapacity(){return online()?hostCpuCapacity():0;}
    private int hostCpuCapacity(){return cpu==null?net.sprocketgames.mainframe.core.StarterPower.MANUFACTURING_MIPS:Math.max(0,PowerSystem.status(cpu).workLimit());}
    private final class ProductionTask implements java.util.function.IntUnaryOperator, java.util.function.BooleanSupplier {
        final UUID id;
        final Job job;
        boolean ready, synthesis, requested;
        ProductionTask(UUID id){
            this.id=id;
            job=new Job(Service.MANUFACTURING,id);
        }
        @Override public boolean getAsBoolean(){
            // Only called once the machine has found a runnable recipe.
            ready=true;
            return cpu==null || reserveProduction(job,JOB_MEMORY_MB);
        }
        @Override public int applyAsInt(int wanted){
            requested=true;
            return cpu!=null?productionWork(job,wanted):((PoweredStarter)hostBlock).spendStarterWork(wanted,false);
        }
    }
    private ProductionTask[] productionTasks=new ProductionTask[0];
    private final List<ProductionTask> lastProduction=new ArrayList<>();
    private static final int RETRY_VISITS=8, JOB_MEMORY_MB=16;
    private int serviceTurn;
    // Periodic OS jobs can otherwise give every low-capacity tick to the same machine.
    private int[] producerTurns=new int[0];

    private void rebuildProduction(){
        // Rediscovery can reorder endpoints. Never cache an entity, permission or inventory.
        var previous=new HashMap<UUID,ProductionTask>();
        for(var task:productionTasks)previous.put(task.id,task);
        var ids=machineIds();
        productionTasks=new ProductionTask[ids.size()];
        for(int i=0;i<ids.size();i++){
            UUID id=ids.get(i);
            var prior=previous.get(id);
            productionTasks[i]=prior!=null?prior:new ProductionTask(id);
        }
    }

    public void runManufacturing(){
        long tick=level.getGameTime();
        if(lastManufacturingTick==tick)return;
        lastManufacturingTick=tick;
        int size=productionTasks.length;
        if(size==0 || !online()){
            if(!lastProduction.isEmpty()){scheduler.retain(Service.MANUFACTURING,Set.of());lastProduction.clear();}
            return;
        }
        for(var old:lastProduction)if(producers.containsKey(old.id))scheduler.reserve(old.job,0,Wait.TURN);
        lastProduction.clear();
        int capacity=hostCpuCapacity();
        int remaining=cpu==null?((PoweredStarter)hostBlock).starterPower().availableWork(tick)
                :Math.max(0,capacity-PowerSystem.status(cpu).workDone());
        String hostName=cpu==null?"Basic Computer":"MainFrame";
        int opportunity=remaining;
        if(opportunity>=producerTurns.length)
            producerTurns=java.util.Arrays.copyOf(producerTurns,Math.max(capacity,opportunity)+1);
        int start=producerTurns[opportunity]%size, service=serviceTurn%size;
        serviceTurn=(service+RETRY_VISITS)%size;
        // Move first claim past the first requester, not past its idle neighbours.
        producerTurns[opportunity]=(start+1)%size;
        boolean first=true;
        int stalled=0;
        for(int i=0;i<size;i++){
            int index=(start+i)%size;
            var task=productionTasks[index];
            boolean due=(index-service+size)%size<RETRY_VISITS;
            // Only inspect cached flags outside the retry window. A synthesiser can
            // submit GPU work even if another device has spent the last CPU unit.
            boolean attempt=task.ready && (task.synthesis || remaining>0) && stalled<RETRY_VISITS
                    && (cpu==null || productionRam()>=JOB_MEMORY_MB);
            if(!due && !attempt)continue;
            var machine=installedMachine(task.id,producers.get(task.id),owner());
            if(machine==null || cpu==null && !machine.supportsBasicComputer()){
                task.ready=false;
                scheduler.forget(task.job);
                continue;
            }
            if(cpu!=null && machine.orders.bound())cpu.orders.checkHost(cpu,machine);
            task.synthesis=machine.synthesisMachine();
            if(remaining<=0 && !task.synthesis && task.ready){
                machine.serviceInventory(hostName);
                continue;
            }
            if(cpu!=null){
                lastProduction.add(task);
                scheduler.reserve(task.job,0,machine.productionPaused()?Wait.DISABLED:Wait.INPUT);
            }
            task.ready=task.requested=false;
            int paid=machine.visit(cpu,hostName,task,capacity,remaining,task);
            remaining-=paid;
            if(first && task.requested){
                producerTurns[opportunity]=(index+1)%size;
                first=false;
            }
            if(attempt && !task.ready)stalled++;
        }
    }
    private void appendDevices(List<Entry> out,UUID actor,boolean routed,boolean includeMachines){
        if(includeMachines)for(var id:producers.keySet()){
            var m=machine(id,actor);
            if(m!=null && (cpu!=null || m.supportsBasicComputer()))out.add(new Entry(system==null?id:system.productionId(id),m.type(),m.getBlockPos(),
                    net.sprocketgames.mainframe.terminal.StationPlatform.dimension(producers.get(id).level),
                    controller.addressBook().address(id),routed));
        }
        for(boolean sensor:new boolean[]{true,false}){
            for(var e:(sensor?sensors:actuators).entrySet()){
                if(localEndpoint(e.getKey(),sensor,actor)==null)continue;
                out.add(new Entry(e.getKey(),sensor?"sensor":"actuator",e.getValue(),
                        net.sprocketgames.mainframe.terminal.StationPlatform.dimension(worlds.get(e.getKey())),
                        controller.addressBook().address(e.getKey()),routed));
            }
        }
    }
    AdvancedNetwork destination(UUID actuator,UUID actor) {
        if(localEndpoint(actuator,false,actor)!=null)return this;
        for(var neighbour:neighbours(actor)){
            if(routedEndpoint(neighbour,actuator,false,actor)!=null)return neighbour;
        }
        return null;
    }
    public void configurationRestored(){
        settingsChanged();
        pendingWrites.clear();
        scheduleRevision=-1;
        loggingCadence.clear();
        releaseQueryMemory();
        plots.clear();
        widgetQueries.clear();
        dashboardViews.clear();
        dashboardFrames.clear();
        activeBoards=Set.of();
        dashboardMemoryMb=0;
        for(var service:List.of(Service.DASHBOARD,Service.MINING,Service.RECORDING))scheduler.invalidate(service);
    }
    public void settingsChanged() {
        RoutedControl.withdraw(this,false);
        observations.clear(); memory.clear(); runs.clear(); scheduler.invalidate(Service.AUTOMATION); admissionRevision = -1; cpu.setChanged();
    }
    private Observation recent(LogicProgram program) {
        if (program == null || !program.enabled() || status != WiredNetwork.Status.READY) return null;
        var state = observations.get(program.id());
        // ProgramBook replaces its immutable graph on edit, even if the UUID and node IDs are reused.
        long now = time();
        return state != null && state.graph == program && now >= state.time && now - state.time <= 20 ? state : null;
    }
    public Map<Integer,LogicProgram.Signal> signals(LogicProgram program) {
        var state = recent(program);
        return state == null ? Map.of() : state.evaluation.signals();
    }
    public record GraphValues(Map<Integer,LogicProgram.Signal> signals, Map<Integer,Long> intervals,
                              Map<Integer,Long> readings, Map<Integer,Long> remaining) {
        private static final GraphValues EMPTY = new GraphValues(Map.of(), Map.of(), Map.of(), Map.of());
    }
    /** Read the selected graph's paid evaluation. Never advance a timer, acquire a sample or execute a draft. */
    public GraphValues graphValues(LogicProgram program, UUID actor) {
        var state = recent(program);
        if (state == null || !permits(actor) || !online()) return GraphValues.EMPTY;
        var timers = memory.get(program.id());
        var remaining = new HashMap<Integer,Long>();
        var readings = state.evaluation.readings();
        for (var node : program.nodes()) {
            long ticks = timers == null ? 0 : timers.remaining(node, state.time);
            if (ticks > 0) remaining.put(node.id(), ticks);
            Long value = readings.get(node.id());
            if (value == null) continue;
            // Withhold the entire snapshot on denied access. Downstream signals can reveal a hidden reading.
            var source = endpoint(node.device(), true, actor);
            if (source == null || !source.inspectionVisible(actor) || !source.measurements(actor).contains(node.input())) return GraphValues.EMPTY;
            if (node.kind() == LogicProgram.Kind.TREND) {
                var pool = cpu.recordingPool(actor);
                if (pool == null || pool != cpu.recordingPool(owner())) return GraphValues.EMPTY;
            } else if (!actor.equals(owner()) && !(source instanceof SystemTelemetry.Source systemSource && systemSource.productionSource())) {
                // Some aggregates and system measurements depend on the viewer's permissions.
                // A viewer may see an owner sample only if their authorised cache agrees.
                var cached = poll(new SampleKey(node.device(), node.input(), node.resource()), actor, time(), true);
                if (cached == null || !cached.available() || cached.value() != value) return GraphValues.EMPTY;
            }
        }
        return new GraphValues(state.evaluation.signals(), state.evaluation.intervals(), readings, Map.copyOf(remaining));
    }
    public StarterRule.Reading inspectSample(UUID device,StarterRule.Input input,String resource,UUID actor){
        var result = poll(new SampleKey(device,input,resource),actor,time());
        return result == null ? StarterRule.Reading.missing() : result;
    }
    // Null means the CPU deferred work. A missing Reading is an actual unavailable input.
    private StarterRule.Reading poll(SampleKey key,UUID actor,long now) {return poll(key,actor,now,false);}
    private StarterRule.Reading poll(SampleKey key,UUID actor,long now,boolean cacheOnly) {
        return poll(key,actor,now,cacheOnly,null);
    }
    private StarterRule.Reading poll(SampleKey key,UUID actor,long now,boolean cacheOnly,List<Binding> binding) {
        if (!online() || !permits(actor)) return StarterRule.Reading.missing();
        AdvancedNetwork host = this;
        ControlEndpoint source=localEndpoint(key.device,true,actor);
        if (source == null) {
            for (var peer : neighbours(actor)) {
                source=routedEndpoint(peer,key.device,true,actor);
                if (source != null) { host = peer; break; }
            }
        }
        if (source == null) return StarterRule.Reading.missing();
        var payer = host.cpu == null ? this : host;
        var demand=loggingCadence.get(key.device);
        if(host!=this && !cacheOnly && demand!=null && (host.remoteLoggers.size()<64 || host.remoteLoggers.containsKey(this)))
            host.remoteLoggers.put(this,now+Math.max(100L,demand*2L));
        int interval=host.localCadence(key.device);
        if(demand!=null)interval=Math.min(interval,demand);
        final int cadence=interval;
        if (source instanceof CpuEntity hub) {
            if (!source.measurements(actor).contains(key.input)) return StarterRule.Reading.missing();
            return HubMembers.sample(hub,actor,key.input,key.resource,
                    member -> payer.physical(member,key.input,key.resource,actor,now,cadence,cacheOnly,binding));
        }
        return payer.physical(source,key.input,key.resource,actor,now,interval,cacheOnly,binding);
    }
    private StarterRule.Reading physical(ControlEndpoint endpoint,StarterRule.Input input,String resource,
                                        UUID actor,long now,int interval,boolean cacheOnly,List<Binding> binding) {
        if (!endpoint.measurements(actor).contains(input)) return StarterRule.Reading.missing();
        var nativeSource=endpoint instanceof SystemTelemetry.Source source?source:null;
        var key=new PhysicalKey(nativeSource==null?endpoint:nativeSource.host(),endpoint.deviceId(),
                input,resource,nativeSource==null?null:actor);
        Object target=nativeSource==null?endpoint:nativeSource.target(actor);
        if(target==null)return StarterRule.Reading.missing();
        if(endpoint instanceof BlockEntity entity && entity.getLevel() instanceof ServerLevel world){
            var state=entity.getBlockState();
            var facing=net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
            if(state.hasProperty(facing)){
                var pos=entity.getBlockPos().relative(state.getValue(facing).getOpposite());
                if(!LoadedWorld.loaded(world,pos) || !AccessPolicy.allowed(world,pos,actor))return StarterRule.Reading.missing();
                var attached=world.getBlockEntity(pos);
                target=attached==null?world.getBlockState(pos):attached;
            }
        }
        if(binding!=null)binding.add(new Binding(key,target));
        var cached=SAMPLES.get(key);
        if(cached!=null && (cached.unavailableTo==null || cached.unavailableTo.equals(actor))
                && cached.target==target && now>=cached.polled){
            // Dashboard presentation has its own refresh deadline. The poll interval controls acquisition.
            if(cacheOnly || now-cached.polled<interval && (!cached.value.available()
                    || now-cached.value.sampledAt()<=Math.max(20,interval)))return cached.value;
        }

        if(cacheOnly)return StarterRule.Reading.missing();
        var job = new Job(Service.POLLING,new SampleKey(endpoint.deviceId(),input,resource));
        if (!fund(job,1)) return null;
        var reading=endpoint.readMeasurement(actor,input,resource);
        scheduler.complete(job);
        if (reading.sampledAt()<0 || reading.sampledAt()>now || now-reading.sampledAt()>20) reading=StarterRule.Reading.missing();
        if (cached==null && SAMPLES.size()>=4096) SAMPLES.remove(SAMPLES.keySet().iterator().next());
        SAMPLES.put(key,new CachedSample(now,target,reading,reading.available()?null:actor));
        return reading;
    }
    public List<HistoryLog.Point> recent(HistoryLog.Channel channel,int limit,UUID actor) {
        if (!online() || !permits(actor)) return List.of();
        var sensor = endpoint(channel.device(),true,actor);
        var pool = cpu.recordingPool(actor);
        if (pool == null || sensor == null || !sensor.measurements(actor).contains(channel.input())) return List.of();
        var job = new Job(Service.HISTORY,channel);
        if (!fund(job,1)) return List.of();
        var points = pool.recent(channel,Math.min(limit,256),pool.capacity());
        scheduler.complete(job);
        return points;
    }
    public List<HistoryLog.Point> archivePage(HistoryLog.Channel channel,int limit,UUID actor){
        if(!online() || !permits(actor))return List.of();
        var pool=cpu.recordingPool(actor);
        if(pool==null)return List.of();
        var job=new Job(Service.HISTORY,channel);
        if(!fund(job,1))return List.of();
        var points=pool.recent(channel,Math.clamp(limit,1,256),pool.capacity());
        scheduler.complete(job);
        return points;
    }
    public List<HistoryLog.Point> inspectRange(HistoryLog.Channel key,long from,long to,UUID actor){
        if(!online() || !permits(actor))return List.of();
        var pool=cpu.recordingPool(actor);
        if(pool==null)return List.of();
        var job=new Job(Service.HISTORY,key);
        if(!fund(job,1))return List.of();
        var result=pool.details(key,from,to);scheduler.complete(job);return result;
    }
    private record PlotKey(HistoryLog.Channel channel,long start,long end,int bins){}
    private static final class Plot {
        net.sprocketgames.mainframe.core.RecordingPool pool;
        net.sprocketgames.mainframe.core.RecordingPool.RangeQuery cursor,published;
        List<net.sprocketgames.mainframe.core.RecordingPool.Bucket> result;
        long last;
        int memoryMb;
        final Map<UUID,Requester> readers=new LinkedHashMap<>();
    }
    private final LinkedHashMap<PlotKey,Plot> plots=new LinkedHashMap<>();
    private void releasePlot(PlotKey key,Plot plot) {
        queryMemoryMb -= plot.memoryMb;
        plot.memoryMb = 0;
        plot.cursor = null;
        plot.readers.clear();
        scheduler.forget(new Job(Service.HISTORY,key));
    }
    private void releaseQueryMemory() {
        plots.forEach(this::releasePlot);
    }
    public List<net.sprocketgames.mainframe.core.RecordingPool.Bucket> plot(HistoryLog.Channel channel,long start,long end,int bins,UUID actor){
        if(!online() || !permits(actor) || start<0 || end<=start || end-start>Integer.MAX_VALUE)return List.of();
        var pool=cpu.recordingPool(actor);
        if(pool==null)return List.of();
        var key=new PlotKey(channel,start,end,Math.clamp(bins,1,192));var plot=plots.get(key);
        if(plot==null || pool!=plot.pool){
            if(plot==null && plots.size()>=PLOT_CACHE_LIMIT){
                var oldest=plots.entrySet().stream().min(java.util.Comparator.comparingLong(entry->entry.getValue().last)).orElseThrow();
                releasePlot(oldest.getKey(),oldest.getValue());
                plots.remove(oldest.getKey());
            }
            if(plot!=null) releasePlot(key,plot);
            plot=new Plot();plot.pool=pool;plots.put(key,plot);
        }
        if(plot.published!=null && !plot.published.readable()){plot.published=null;plot.result=null;}
        if(plot.cursor!=null && !plot.cursor.readable())releasePlot(key,plot);
        if(plot.cursor==null && (plot.published==null || !plot.published.valid())) {
            int required=ComputingResources.queryMb(key.bins);
            boolean fits=required<=cpu.formation().memoryMb()-usedMemoryMb(cpu);
            var job=new Job(Service.HISTORY,key);
            scheduler.reserve(job,fits?required:0,fits?Wait.NONE:Wait.RAM);
            if(fits) {
                plot.cursor=pool.query(channel,start,end,key.bins);
                plot.memoryMb=required;
                queryMemoryMb+=required;
            }
        }
        if(plot.cursor!=null)plot.readers.put(actor,Requester.capture(actor));
        plot.last=time();return plot.result==null?List.of():plot.result;
    }
    public boolean plotReady(HistoryLog.Channel channel,long start,long end,int bins,UUID actor){
        var entry=plots.get(new PlotKey(channel,start,end,Math.clamp(bins,1,192)));
        return entry!=null && entry.published!=null && online() && permits(actor) && entry.pool==cpu.recordingPool(actor) && entry.published.readable();
    }
    public Wait historyWait(HistoryLog.Channel channel,long from,long to,int bins){
        var workspace=new Job(Service.HISTORY,new PlotKey(channel,from,to,Math.clamp(bins,1,192)));
        if(scheduler.waitReason(workspace)==Wait.RAM) return Wait.RAM;
        return scheduler.waitReason(new Job(Service.HISTORY,channel));
    }
    private record Erase(HistoryLog.Channel source,Requester requester,net.sprocketgames.mainframe.core.RecordingPool pool,long before){}
    private Erase erase;
    public boolean clearArchive(HistoryLog.Channel source,UUID actor,long before){
        var pool=cpu.recordingPool(actor);
        if(erase!=null || !online() || !permits(actor) || pool==null || pool.span(source).count()==0)return false;
        erase=new Erase(source,Requester.capture(actor),pool,before);
        return true;
    }
    private void eraseSlice(long now){
        if(erase==null)return;
        var requester=erase.requester();
        try(var access=requester.resume()){
            if(!requester.active() || !permits(requester.actor()) || cpu.recordingPool(requester.actor())!=erase.pool){erase=null;return;}
        }
        if(!online())return;
        var job=new Job(Service.HISTORY,erase.source);
        if(!fund(job,1))return;
        int removed=erase.pool.discard(erase.source,erase.before,0,16);
        scheduler.complete(job);
        if(removed<16)erase=null;
    }
    // The cursor is shared. Keep it while at least one reader still has access to this pool.
    private boolean hasReader(Plot plot){
        var readers=plot.readers.values().iterator();
        while(readers.hasNext()){
            var reader=readers.next();
            try(var access=reader.resume()){
                if(reader.active() && permits(reader.actor()) && cpu.recordingPool(reader.actor())==plot.pool)return true;
            }
            readers.remove();
        }
        return false;
    }
    private int plotCursor;
    private void querySlice(long now){
        widgetQueries.entrySet().removeIf(entry->now-entry.getValue().last>120 || cpu.controlRoom.chart(entry.getKey())==null);
        plots.entrySet().removeIf(entry->{
            if(now-entry.getValue().last<=120) return false;
            releasePlot(entry.getKey(),entry.getValue());
            return true;
        });
        if(plots.isEmpty())return;
        var keys=List.copyOf(plots.keySet());
        int completed=0;
        for(int i=0;i<keys.size() && completed<QUERY_SLICES_PER_VISIT;i++){
            var key=keys.get(Math.floorMod(plotCursor++,keys.size()));var plot=plots.get(key);
            if(plot.cursor==null)continue;
            if(!online() || !hasReader(plot) || !plot.cursor.readable()){releasePlot(key,plot);plots.remove(key);continue;}
            var job=new Job(Service.HISTORY,key.channel);
            if(!fund(job,1))return;
            plot.cursor.step();scheduler.complete(job);
            if(plot.cursor.complete()){
                plot.published=plot.cursor;plot.result=plot.cursor.buckets();releasePlot(key,plot);
            }
            completed++;
        }
    }
    private record PendingWrite(long tick,StarterRule.Reading reading) {}
    private final Map<HistoryLog.Channel,PendingWrite> pendingWrites = new HashMap<>();
    private void record(long now) {
        if (allocation.recordingCount()==0) return;
        var storage = cpu.recordingPool(owner());
        if(storage==null) return;
        for(int i=0;i<RECORDS_PER_VISIT;i++)if(!recordOne(now,storage))break;
    }
    private boolean recordOne(long now,net.sprocketgames.mainframe.core.RecordingPool storage){
        var channel=storage.due(now,allocation.recordingCount());
        if (channel==null) return false;
        var job = new Job(Service.RECORDING,channel);
        if (!PowerSystem.canRun(level,cpu.getBlockPos())) { scheduler.waiting(job,Wait.POWER); return false; }
        var pending = pendingWrites.get(channel);
        int sampleAge = Math.max(20,effectivePoll(channel.device()));
        if (pending == null || now < pending.tick || now-pending.tick > sampleAge
                || pending.reading.available() && now-pending.reading.sampledAt()>sampleAge) {
            var value = poll(new SampleKey(channel.device(),channel.input(),channel.resource()),owner(),now);
            if (value == null) { scheduler.waiting(job,Wait.INPUT); return false; }
            pending = new PendingWrite(now,value);
            pendingWrites.put(channel,pending);
        } else {
            var source = valid() ? endpoint(channel.device(),true,owner()) : null;
            if (source == null || !source.measurements(owner()).contains(channel.input()))
                pending = new PendingWrite(now,StarterRule.Reading.missing());
        }
        if (!fund(job,1)) return false;
        if(!storage.append(channel,pending.reading,now,storage.capacity(),sampleAge,sourceName(channel.device(),owner())))return false;
        pendingWrites.remove(channel);
        scheduler.complete(job);
        return true;
    }
    private boolean inputsReady(GraphRun run,Map<SampleKey,StarterRule.Reading> samples,long now) {
        for (var key : run.sensors)
            if (samples.computeIfAbsent(key,k -> poll(k,owner(),now)) == null) return false;
        if (run.queries.isEmpty()) return true;
        if (run.queryTick == Long.MIN_VALUE || now-run.queryTick>20 || now<run.queryTick) {
            run.trends.clear();
            run.queryTick=now;
        }
        var pool = cpu.recordingPool(owner());
        if (run.volume != pool) { run.trends.clear(); run.volume=pool; }
        for (var key : run.queries) {
            var source = endpoint(key.device,true,owner());
            if (pool==null || source==null || !source.measurements(owner()).contains(key.input)) {
                run.trends.put(key,StarterRule.Reading.missing());
                continue;
            }
            if (run.trends.containsKey(key)) continue;
            var channel = new HistoryLog.Channel(key.device,key.input,key.resource);
            var job = new Job(Service.HISTORY,channel);
            if (!fund(job,1)) return false;
            run.trends.put(key,pool.trend(channel,key.ticks,now,pool.capacity()));
            scheduler.complete(job);
        }
        return true;
    }
    private void execute(long now) {
        if (admittedGraphs.isEmpty()) return;
        if (status != WiredNetwork.Status.READY) { awaitForAdmitted(Wait.INPUT); return; }
        if (!valid()) {
            if (survey == null) fail(WiredNetwork.Status.INCOMPLETE);
            else { RoutedControl.withdraw(this,true); observations.clear(); memory.clear(); runs.clear(); scheduler.invalidate(Service.AUTOMATION); admissionRevision = -1; }
            return;
        }
        if (!PowerSystem.canRun(level,cpu.getBlockPos())) {
            if (!observations.isEmpty()) settingsChanged();
            awaitForAdmitted(Wait.POWER);
            return;
        }
        List<LogicProgram> active = admittedGraphs;
        Map<SampleKey,StarterRule.Reading> samples = new HashMap<>();
        int start = Math.floorMod(cursor++,active.size());
        for (int i = 0; i < Math.min(active.size(),8); i++) {
            var program = active.get((start+i)%active.size());
            var job = new Job(Service.AUTOMATION,program.id());
            var run = runs.computeIfAbsent(program.id(),id -> new GraphRun());
            while (run.nextNode < program.nodes().size()) {
                var node = program.nodes().get(run.nextNode);
                int cost = 1 + (node.kind()!=LogicProgram.Kind.ACTION && !node.resource().isEmpty() || node.profiles() ? 1 : 0);
                if (node.kind()==LogicProgram.Kind.ACTION && endpoint(node.device(),false,owner()) instanceof CpuEntity hub)
                    cost+=HubMembers.extraWork(hub,owner(),true);
                if (!fund(job,cost)) break;
                if (node.kind()==LogicProgram.Kind.SENSOR)
                    run.sensors.add(new SampleKey(node.device(),node.input(),node.resource()));
                if (node.kind()==LogicProgram.Kind.TREND)
                    run.queries.add(new TrendKey(node.device(),node.input(),node.resource(),(int)node.value()));
                run.nextNode++;
                scheduler.complete(job);
            }
            if (run.nextNode < program.nodes().size()) continue;
            if (!inputsReady(run,samples,now)) {
                scheduler.waiting(job,Wait.INPUT);
                observations.remove(program.id());
                memory.remove(program.id());
                continue;
            }
            runs.remove(program.id());
            scheduler.complete(job);
            var prior=observations.get(program.id());
            if(prior!=null && (now<prior.time || now-prior.time>20))memory.remove(program.id());
            var result = program.evaluate(new LogicProgram.Inputs() {
                public StarterRule.Reading sample(UUID id,StarterRule.Input input) {
                    return sample(id,input,"");
                }
                public StarterRule.Reading sample(UUID id,StarterRule.Input input,String resource) {
                    return samples.get(new SampleKey(id,input,resource));
                }
                public StarterRule.Reading trend(UUID id,StarterRule.Input input,int ticks,String resource) {
                    return run.trends.get(new TrendKey(id,input,resource,ticks));
                }
            },now,net.sprocketgames.mainframe.core.ProgramBook.maximumPollAge(),memory.computeIfAbsent(program.id(),k -> new LogicProgram.Memory()));
            observations.put(program.id(),new Observation(program,now,result));
            cpu.faults.evaluated(program,result,alert->
                    net.sprocketgames.mainframe.hardware.NotificationService.automation(cpu,program,alert));
        }
        var claimed = new HashSet<LogicProgram.Output>();
        for (var program : active) {
            var observation = observations.get(program.id());
            for (var node : program.nodes()) {
                if (node.kind() != LogicProgram.Kind.ACTION || !claimed.add(node.target())) continue;
                var destination=destination(node.device(),cpu.ownerId());
                if(destination==null)continue;
                var signal = observation == null || now-observation.time>20 ? LogicProgram.Signal.UNKNOWN
                        : observation.evaluation.signals().getOrDefault(node.id(),LogicProgram.Signal.UNKNOWN);
                var profile = !node.profiles() ? null : switch (signal) {
                    case ON -> node.onProfile();
                    case OFF -> node.offProfile();
                    case UNKNOWN -> net.sprocketgames.mainframe.core.TransferProfile.CLOSED;
                };
                RoutedControl.offerProgram(this,destination,node.device(),cpu.ownerId(),signal==LogicProgram.Signal.ON,
                        program.priority(),profile,signal!=LogicProgram.Signal.UNKNOWN,node.resource());
            }
        }
    }
}
