package net.sprocketgames.mainframe.hardware.power;

import java.util.*;
import net.minecraft.core.*;
import net.sprocketgames.mainframe.hardware.power.CoolingPlumbing.Link;
import net.sprocketgames.mainframe.hardware.power.CoolingPlumbing.Segment;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.runtime.*;

/** Reservoir formation and external pipe routes. All inventories and exchange steps are server-thread owned. */
public final class ReservoirNetwork {
    private static final Direction[] FACES=Direction.values();
    static final int DISCOVERY_LIMIT=4096;
    private static final Set<CpuEntity> computers=new LinkedHashSet<>();
    private static final Map<ServerLevel,Long> surveyed=new IdentityHashMap<>();
    private static final Map<ServerLevel,List<Link>> networks=new IdentityHashMap<>();
    private static final Set<Group> running=new LinkedHashSet<>();
    private static Group[] snowGroups;
    private static final Map<ServerLevel,LinkedHashSet<BlockPos>> changedTanks=new IdentityHashMap<>();
    private static final Map<ServerLevel,Long> revisions=new IdentityHashMap<>();
    private static final Map<ServerLevel,Set<Long>> watchedChunks=new IdentityHashMap<>();
    private ReservoirNetwork(){}
    static void install(){
        CpuLifecycle.listen(cpu->{computers.add(cpu);if(cpu.getLevel() instanceof ServerLevel w)bump(w);},
                cpu->{computers.remove(cpu);if(cpu.getLevel() instanceof ServerLevel w)bump(w);});
        NeoForge.EVENT_BUS.addListener(ReservoirNetwork::tick);
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e)->chunk(e));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e)->chunk(e));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{computers.clear();surveyed.clear();networks.clear();running.clear();snowGroups=null;revisions.clear();openPipes.clear();changedTanks.clear();watchedChunks.clear();});
    }
    private static void chunk(ChunkEvent e){
        if(e.getLevel() instanceof ServerLevel w && w.getServer().isSameThread()){
            var watched=watchedChunks.get(w);
            var pos=e.getChunk().getPos();
            int chunkX=pos.getMinBlockX()>>4,chunkZ=pos.getMinBlockZ()>>4;
            long key=chunkKey(chunkX,chunkZ);
            if(e instanceof ChunkEvent.Load && watched!=null && watched.remove(key)){
                bump(w);
                // An empty chunk has no reservoir node of its own to wake a waiting tank.
                for(var face:Direction.Plane.HORIZONTAL){
                    var neighbour=w.getChunkSource().getChunkNow(chunkX+face.getStepX(),chunkZ+face.getStepZ());
                    if(neighbour==null)continue;
                    for(var entity:neighbour.getBlockEntities().values()){
                        if(!(entity instanceof ReservoirNode node) || node.formed!=null)continue;
                        var border=node.getBlockPos().relative(face.getOpposite());
                        if((border.getX()>>4)==chunkX && (border.getZ()>>4)==chunkZ)schedule(node);
                    }
                }
            }
            if(e instanceof ChunkEvent.Unload){
                for(var group:running)if(group.world==w)
                    for(var link:group.links)if(link.chunks.containsKey(key)){bump(w);return;}
            }
        }
    }
    private static void bump(ServerLevel w){revisions.merge(w,1L,Long::sum);openPipes.remove(w);}
    public static void graphicsChanged(ServerLevel w){bump(w);}
    private static long epoch(ServerLevel w){return revisions.getOrDefault(w,0L);}
    static long chunkKey(int x,int z){return ((long)x<<32)|Integer.toUnsignedLong(z);}
    static boolean loaded(ServerLevel w,BlockPos p){
        if(LoadedWorld.loaded(w,p))return true;
        watchedChunks.computeIfAbsent(w,k->new HashSet<>()).add(chunkKey(p.getX()>>4,p.getZ()>>4));
        return false;
    }
    public static void changed(ServerLevel w,BlockPos p,BlockState old,BlockState state){
        if(old.getBlock()==state.getBlock() && (!state.hasProperty(BlockStateProperties.FACING)
                || old.getValue(BlockStateProperties.FACING)==state.getValue(BlockStateProperties.FACING)))return;
        boolean tank=old.getBlock() instanceof ReservoirBlock || state.getBlock() instanceof ReservoirBlock;
        if(!tank && HardwareBlocks.part(old)!=Part.COOLANT_PIPE && HardwareBlocks.part(state)!=Part.COOLANT_PIPE
                && HardwareBlocks.part(old)!=Part.COOLANT_PORT && HardwareBlocks.part(state)!=Part.COOLANT_PORT)return;
        bump(w);
        if(tank){
            var pending=changedTanks.computeIfAbsent(w,k->new LinkedHashSet<>());
            pending.add(p.immutable());
            if(LoadedWorld.blockEntity(w,p) instanceof ReservoirNode n)invalidate(n);
            for(Direction face:FACES)if(LoadedWorld.blockEntity(w,p.relative(face)) instanceof ReservoirNode n){invalidate(n);pending.add(n.getBlockPos());}
        }
    }
    static void invalidate(ReservoirNode n){
        var group=n.formed;
        if(group==null)return;
        group.valid=false;if (running.remove(group)) snowGroups=null;
        for(var member:group.members){member.saveShare();member.formed=null;member.failedEpoch=Long.MIN_VALUE;}
        // Live inventory changes already dirtied the owning chunks. Re-dirtying a saved
        // neighbour during unload can overwrite its chunk after its entities have cleared.
        bump(group.world);
    }
    static final class Group {
        final ServerLevel world;
        final List<ReservoirNode> members;
        final Map<LevelChunk,BlockPos> chunks;
        final CoolantReservoir tank;
        final List<Link> links=new ArrayList<>(), availableLinks=new ArrayList<>();
        final NativeReservoir.Transfers transfers;
        boolean valid=true;
        int cursor,actualFlow,minY,height,lastBand=-1;
        double conversionLoss,absorbed;
        final Map<BlockPos,Segment> samples=new HashMap<>();
        List<HardwareSurvey.Pos> snowPositions = List.of();
        Set<CpuEntity> connectedComputers = Set.of();
        Set<HardwareSurvey.Pos> snowVessel = Set.of();
        int uniquePipes;
        int lastVisual=-1;
        long reserve(){return (long)uniquePipes*NetworkConfig.reservePerPipe();}
        int available(){refresh(world);return valid?tank.exportable(reserve(),NetworkConfig.hotTemperature()):0;}
        void export(int amount){conversionLoss+=tank.exportHot(amount,reserve(),NetworkConfig.hotTemperature()).conversionLoss();}
        void rebuildSamples(){
            for(var p:samples.keySet())visual(p,0,0,0);
            samples.clear();
            for(var link:links)samples.putAll(link.segments);
            uniquePipes=(int)samples.values().stream().filter(s->s.fraction()>0).count();
            var positions = new HashSet<HardwareSurvey.Pos>();
            var attached = new HashSet<CpuEntity>();
            for (var member : members) positions.add(snowPosition(member.getBlockPos()));
            snowVessel = Set.copyOf(positions);
            for (var link : links) {
                for (var device : link.devices.keySet()) attached.add(device.cpu());
                for (var position : link.cells) positions.add(snowPosition(position));
            }
            snowPositions = net.sprocketgames.mainframe.core.SnowSweep.ordered(positions);
            connectedComputers = Set.copyOf(attached);
            lastVisual=-1;
        }
        private static HardwareSurvey.Pos snowPosition(BlockPos pos) {
            return new HardwareSurvey.Pos(pos.getX(), pos.getY(), pos.getZ());
        }
        private boolean computerOnline() {
            if (!valid) return false;
            for (var cpu : connectedComputers) if (PowerSystem.canRun(world, cpu.getBlockPos())) return true;
            return false;
        }
        void clearSnow() {
            boolean warm = tank.volume() > 0 && tank.temperature() >= SnowSweep.MELT_TEMPERATURE;
            if (!valid || !warm && !computerOnline()) return;
            SnowMelt.sweep(world, members.getFirst().getBlockPos(), snowPositions,
                    point -> warm && snowVessel.contains(point) || computerOnline(), () -> valid);
        }
        void visual(BlockPos p,int mode,int inward,int outward){
            if(!LoadedWorld.loaded(world,p))return;
            var s=world.getBlockState(p);var next=HardwareBlocks.pipeWater(world,p,s,mode,inward,outward);
            if(s!=next)world.setBlock(p,next,2);
        }
        void paintPipes(){
            int status=actualFlow>0?2:tank.volume()==0 || tank.volume()<reserve()?0:1;
            boolean changed=status!=lastVisual;
            for(var link:links){if(link.paintedActive!=(link.flow>0))changed=true;link.paintedActive=link.flow>0;}
            if(!changed)return;
            lastVisual=status;
            samples.forEach((p,s)->visual(p,s.fraction()<=0 || status==0 ? 0 : s.link().flow>0 ? 3 : 1,s.inward(),s.outward()));
        }
        Group(ServerLevel w,List<ReservoirNode> members,Map<LevelChunk,BlockPos> chunks,int capacity){
            world=w;this.members=members;this.chunks=chunks;
            tank=new CoolantReservoir(NetworkConfig.coolant(),capacity,NetworkConfig.circulationRate());
            int volume=0;double energy=0;
            minY=members.stream().mapToInt(n->n.getBlockPos().getY()).min().orElseThrow();
            height=1+members.stream().mapToInt(n->n.getBlockPos().getY()).max().orElseThrow()-minY;
            for(var member:members){volume+=member.stored;energy+=member.energy;conversionLoss+=member.conversionLoss;}
            tank.restore(new CoolantReservoir.Portion(tank.fluid(),volume,energy));
            transfers=new NativeReservoir.Transfers(this);
            for(int i=0;i<members.size();i++){var n=members.get(i);n.formed=this;n.index=i;}
            dirty();
        }
        boolean permitted(){
            if(!valid)return false;
            var owner=members.getFirst().owner;
            for(var p:chunks.values())if(!AccessPolicy.allowed(world,p,owner))return false;
            return true;
        }
        void dirty(){
            for(var chunk:chunks.keySet())NativePowerNode.markHeatDirty(chunk);
            if(!valid)return;
            int band=(int)Math.ceilDiv((long)tank.volume()*height*16,tank.capacity());
            if(lastBand==band)return;
            lastBand=band;
            for(var n:members)if(n.getBlockState().hasProperty(ReservoirBlock.Glass.LEVEL)){
                var p=n.getBlockPos();var state=n.getBlockState();
                var next=state.setValue(ReservoirBlock.Glass.LEVEL,Math.clamp(band-16*(p.getY()-minY),0,17));
                if(next!=state)world.setBlock(p,next,2);
            }
        }
        void run(long tick){
            actualFlow=0;absorbed=0;
            for(var link:links)link.flow=0;
            if(!valid || links.isEmpty() || tank.volume()==0 || tank.volume()<reserve() || !permitted()){paintPipes();return;}
            availableLinks.clear();
            for(var link:links)if(link.allowed())availableLinks.add(link);
            if(availableLinks.isEmpty()){paintPipes();return;}
            double before=tank.energy();
            int start=Math.floorMod(cursor++,availableLinks.size());
            actualFlow=tank.circulateParallel(tick,tank.rate(),availableLinks,start);
            availableLinks.clear();
            absorbed=tank.energy()-before;
            if(absorbed!=0)dirty();
            paintPipes();
        }
    }
    static void schedule(ReservoirNode node) {
        if (node.getLevel() instanceof ServerLevel world)
            changedTanks.computeIfAbsent(world, k -> new LinkedHashSet<>()).add(node.getBlockPos());
    }

    static void ownerAssigned(ReservoirNode node) {
        if(node.formed!=null)invalidate(node);
        else if(node.failedEpoch!=Long.MIN_VALUE && node.getLevel() instanceof ServerLevel world)bump(world);
        schedule(node);
    }

    private static ReservoirNode section(ServerLevel world, BlockPos pos) {
        var chunk = LoadedWorld.chunk(world, pos);
        if (chunk == null || !(chunk.getBlockState(pos).getBlock() instanceof ReservoirBlock)) return null;
        var entity = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
        return entity instanceof ReservoirNode node ? node : null;
    }

    private static void clearWaterLevel(ServerLevel world, ReservoirNode node) {
        var state = node.getBlockState();
        if (state.hasProperty(ReservoirBlock.Glass.LEVEL) && state.getValue(ReservoirBlock.Glass.LEVEL) != 0)
            world.setBlock(node.getBlockPos(), state.setValue(ReservoirBlock.Glass.LEVEL, 0), 2);
    }

    static Group form(ReservoirNode first,ServerLevel w){
        long revision=epoch(w);
        if(first.failedEpoch==revision)return null;
        var queue=new ArrayDeque<ReservoirNode>();var seen=new LinkedHashSet<ReservoirNode>();
        var chunks=new HashMap<LevelChunk,BlockPos>();
        queue.add(first);seen.add(first);
        BlockPos min=first.getBlockPos(),max=min;
        UUID owner=first.owner;
        boolean complete=true;
        while(!queue.isEmpty() && seen.size()<=DISCOVERY_LIMIT){
            var node=queue.remove();var p=node.getBlockPos();
            if(owner==null)owner=node.owner;
            min=new BlockPos(Math.min(min.getX(),p.getX()),Math.min(min.getY(),p.getY()),Math.min(min.getZ(),p.getZ()));
            max=new BlockPos(Math.max(max.getX(),p.getX()),Math.max(max.getY(),p.getY()),Math.max(max.getZ(),p.getZ()));
            chunks.putIfAbsent(LoadedWorld.chunk(w,p),p);
            for(var face:FACES){
                var q=p.relative(face);
                if(!loaded(w,q)){complete=false;continue;}
                if(w.getBlockState(q).getBlock() instanceof ReservoirBlock){
                    var other=section(w,q);
                    if(other==null){complete=false;continue;}
                    if(node.role()!=ReservoirBlock.Role.SECTION && node.role()!=ReservoirBlock.Role.GLASS && node.getBlockState().getValue(BlockStateProperties.FACING)==face)complete=false;
                    if(seen.add(other))queue.add(other);
                }
            }
        }
        long cells=(long)(1+max.getX()-min.getX())*(1+max.getY()-min.getY())*(1+max.getZ()-min.getZ());
        int capacity=seen.size()*NetworkConfig.tankSection();
        // An older partial group can still hold the authoritative inventory until its shares are saved.
        long volume=0;
        boolean unowned=false,multipleOwners=false;
        for(var node:seen){
            if(node.owner==null)unowned=true;
            else if(!node.owner.equals(owner))multipleOwners=true;
            if(node.formed!=null)invalidate(node);
            volume+=node.stored;
            if(owner==null || !AccessPolicy.allowed(w,node.getBlockPos(),owner)
                    || (node.owner!=null && !AccessPolicy.teammate(owner,node.owner))
                    || (node.owner==null && (node.stored!=0 || node.energy!=0 || node.conversionLoss!=0)))complete=false;
        }
        if(!complete || (unowned && multipleOwners) || seen.size()>DISCOVERY_LIMIT || seen.size()!=cells || volume>capacity){
            long failed=epoch(w);
            for(var n:seen){n.failedEpoch=failed;clearWaterLevel(w,n);}
            return null;
        }
        // Only empty sections in a fully validated, owned cuboid can inherit its owner.
        for(var node:seen)if(node.owner==null){node.owner=owner;node.setChanged();}
        var members=new ArrayList<>(seen);
        members.sort(Comparator.comparing(ReservoirNode::getBlockPos));
        return new Group(w,members,chunks,capacity);
    }

    public record Circulation(int circuits, int flow, double inlet, double outlet, double transferred) {}
    public static Circulation circulation(CpuEntity cpu) { return circulation(cpu,null); }
    public static Circulation circulation(CpuEntity cpu,HardwareSurvey.Pos card) {
        int count=0;
        double flow=0, inlet=0, outlet=0, heat=0;
        for(var link:networks.getOrDefault(cpu.getLevel(),List.of())){
            if(!link.group.valid)continue;
            for(var entry:link.devices.entrySet()){
                var device=entry.getKey();
                if(device.cpu()!=cpu || !Objects.equals(device.card(),card))continue;
                var r=entry.getValue();
                count+=r.circuits;
                double rate=r.share*link.flow;
                if(rate<=0)continue;
                flow+=rate;inlet+=r.inlet*rate;outlet+=r.outlet*rate;heat+=r.heat;
            }
        }
        return new Circulation(count,(int)Math.round(flow),flow==0?Double.NaN:inlet/flow,
                flow==0?Double.NaN:outlet/flow,heat);
    }
    public static Circulation systemCirculation(CpuEntity cpu){
        int circuits=0,flow=0;
        double supply=0,returned=0,heat=0;
        for(var link:networks.getOrDefault(cpu.getLevel(),List.of())){
            if(!link.group.valid)continue;
            boolean attached=false;
            for(var entry:link.devices.entrySet())if(entry.getKey().cpu()==cpu){
                attached=true;
                if(link.flow>0)heat+=entry.getValue().heat;
            }
            if(!attached)continue;
            circuits++;flow+=link.flow;
            supply+=link.flow*link.supplyTemperature;
            returned+=link.flow*link.returnTemperature;
        }
        return new Circulation(circuits,flow,flow==0?Double.NaN:supply/flow,flow==0?Double.NaN:returned/flow,heat);
    }
    public static boolean stalledCircuit(CpuEntity cpu){
        for(var link:networks.getOrDefault(cpu.getLevel(),List.of())){
            if(link.group.valid && link.flow==0 && link.devices.keySet().stream().anyMatch(device->device.cpu()==cpu))return true;
        }
        return false;
    }
    public record Vessel(BlockPos anchor, long volume, long capacity, double temperature, int flow, int blocks) {}
    public record DeviceCooling(HardwareSurvey.Pos card, int circuits, double flow, double inlet, double outlet, double transferred) {}
    public record Circuit(BlockPos source, int flow, double supply, double returned, int segments, List<DeviceCooling> devices) {}
    public record Installation(List<Vessel> vessels, List<Circuit> circuits) {}
    public static Installation installation(CpuEntity cpu, UUID viewer) {
        var vessels=new LinkedHashMap<Group,Vessel>();
        var circuits=new ArrayList<Circuit>();
        for(var link:networks.getOrDefault(cpu.getLevel(),List.of())){
            var g=link.group;
            if(!g.valid || link.devices.keySet().stream().noneMatch(device->device.cpu()==cpu))continue;
            if(link.chunks.values().stream().anyMatch(p->!AccessPolicy.allowed(g.world,p,viewer)))continue;
            if(!vessels.containsKey(g)){
                var anchor=g.members.stream().map(ReservoirNode::getBlockPos).min(BlockPos::compareTo).orElseThrow();
                if(inspectTank(g.world,anchor,viewer)!=g)continue;
                vessels.put(g,new Vessel(anchor,g.tank.volume(),g.tank.capacity(),g.tank.temperature(),g.actualFlow,g.members.size()));
            }
            var devices=new ArrayList<DeviceCooling>();
            link.devices.forEach((device,reading)->{
                if(device.cpu()!=cpu)return;
                if(device.card()!=null){
                    var card=GraphicsNode.at(g.world,device.card());
                    if(card==null || !card.permitted(viewer))return;
                }
                double flow=reading.share*link.flow;
                devices.add(new DeviceCooling(device.card(),reading.circuits,flow,
                        flow>0?reading.inlet:Double.NaN,flow>0?reading.outlet:Double.NaN,flow>0?reading.heat:Double.NaN));
            });
            circuits.add(new Circuit(link.source,link.flow,link.supplyTemperature,link.returnTemperature,link.segments.size(),List.copyOf(devices)));
        }
        return new Installation(List.copyOf(vessels.values()),circuits);
    }
    public static List<net.sprocketgames.mainframe.hardware.AssemblyLocation.Box> location(CpuEntity cpu,UUID viewer,String kind,BlockPos anchor){
        for(var link:networks.getOrDefault(cpu.getLevel(),List.of())){
            var group=link.group;
            if(!group.valid || link.devices.keySet().stream().noneMatch(device->device.cpu()==cpu))continue;
            if(link.chunks.values().stream().anyMatch(p->!AccessPolicy.allowed(group.world,p,viewer)))continue;
            if(kind.equals("circuit")){
                if(link.source.equals(anchor) && AccessPolicy.teammate(group.members.getFirst().owner,viewer) && group.permitted())
                    return AssemblyLocation.cover(link.cells);
            }else{
                var cells=group.members.stream().map(ReservoirNode::getBlockPos).toList();
                if(Collections.min(cells).equals(anchor) && inspectTank(group.world,anchor,viewer)==group)
                    return AssemblyLocation.cover(cells);
            }
        }
        return List.of();
    }
    private static final Set<StarterRule.Input> MEASUREMENTS=EnumSet.range(StarterRule.Input.COOLANT_VOLUME,StarterRule.Input.COOLANT_HEAT);
    private static Group inspectTank(ServerLevel world,BlockPos p,UUID viewer){
        if(!AccessPolicy.allowed(world,p,viewer))return null;
        var n=section(world,p);
        if(n==null || n.owner!=null && !AccessPolicy.teammate(n.owner,viewer))return null;
        var g=n.group();
        return g!=null && AccessPolicy.teammate(n.owner,viewer) && g.permitted()?g:null;
    }
    public static InspectionLocation readoutLocation(ServerLevel world,BlockPos member,UUID viewer){
        var group=inspectTank(world,member,viewer);
        if(group==null || group.chunks.values().stream().anyMatch(p->!AccessPolicy.allowed(world,p,viewer)))return null;
        // Formed tank membership is already sorted by block position.
        var anchor=group.members.getFirst().getBlockPos();
        CpuEntity host=null;
        for(var link:group.links){
            if(link.chunks.values().stream().anyMatch(p->!AccessPolicy.allowed(world,p,viewer)))continue;
            for(var device:link.devices.keySet()){
                var cpu=device.cpu();
                if(CpuLifecycle.report(cpu,viewer)==null)continue;
                if(host==null || cpu.getBlockPos().compareTo(host.getBlockPos())<0)host=cpu;
            }
        }
        return new InspectionLocation(host,"reservoir",anchor,anchor,false,
                ()->AssemblyLocation.cover(group.members.stream().map(ReservoirNode::getBlockPos).toList()));
    }
    public static void discover(ServerLevel world,BlockPos p,UUID viewer,Set<StarterRule.Input> inputs){
        if(inspectTank(world,p,viewer)!=null)inputs.addAll(MEASUREMENTS);
    }
    public static StarterRule.Reading read(ServerLevel world,BlockPos p,UUID viewer,StarterRule.Input input){
        var g=inspectTank(world,p,viewer);if(g==null)return StarterRule.Reading.missing();
        var t=g.tank;long now=world.getGameTime();
        return switch(input){
            case COOLANT_VOLUME -> StarterRule.Reading.of(t.volume(),now);
            case COOLANT_CAPACITY -> StarterRule.Reading.of(t.capacity(),now);
            case COOLANT_FILL -> StarterRule.Reading.storage(input,t.volume(),t.capacity(),now);
            case COOLANT_TEMPERATURE -> t.volume()==0?StarterRule.Reading.missing():StarterRule.Reading.of(Math.round(t.temperature()),now);
            case COOLANT_CIRCULATION -> StarterRule.Reading.of(g.actualFlow,now);
            case COOLANT_HEAT -> StarterRule.Reading.of(Math.round(g.absorbed*1000),now);
            default -> StarterRule.Reading.missing();
        };
    }
    /** Server-authoritative inspection. Unmeasured segments carry no temperature. */
    public static long[] inspect(ServerLevel world,BlockPos p,UUID viewer){
        if(!LoadedWorld.loaded(world,p) || !AccessPolicy.allowed(world,p,viewer))return new long[0];
        if(world.getBlockState(p).getBlock() instanceof ReservoirBlock){
            var g=inspectTank(world,p,viewer);
            if(g==null)return new long[]{0};
            int available=g.available();
            return new long[]{1,g.tank.volume(),g.tank.capacity(),Math.round(g.tank.temperature()*1000),
                    g.actualFlow,g.reserve(),available};
        }
        if(HardwareBlocks.part(world.getBlockState(p))!=Part.COOLANT_PIPE)return new long[0];
        refresh(world);
        for(var g:running)if(g.world==world){
            var sample=g.samples.get(p);if(sample==null)continue;
            if(!AccessPolicy.teammate(g.members.getFirst().owner,viewer) || !g.permitted())return new long[0];
            double weight=sample.fraction(),rate=weight*sample.link().flow;
            if(rate>0)return new long[]{2,Math.round(rate*1000),Math.round(sample.link().loop.temperature(sample.index())*1000)};
            return new long[]{weight<=0?5:g.tank.volume()==0?4:g.tank.volume()<g.reserve()?8:3};
        }
        return new long[]{openPipeStatus(world,p)};
    }
    private static final Map<ServerLevel,Map<BlockPos,Integer>> openPipes=new IdentityHashMap<>();
    private static int openPipeStatus(ServerLevel world,BlockPos start){
        var cache=openPipes.computeIfAbsent(world,w->new HashMap<>());
        var known=cache.get(start);if(known!=null)return known;
        var seen=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();
        seen.add(start);queue.add(start);boolean attached=false;
        while(!queue.isEmpty() && seen.size()<=DISCOVERY_LIMIT){
            var p=queue.remove();
            for(var face:FACES){
                var q=p.relative(face);if(!loaded(world,q))continue;
                var state=world.getBlockState(q);
                if(HardwareBlocks.part(state)==Part.COOLANT_PIPE && seen.add(q))queue.add(q);
                if(ReservoirBlock.circulationFace(state,face.getOpposite()) || HardwareBlocks.part(state)==Part.COOLANT_PORT
                    && state.getValue(BlockStateProperties.FACING).getAxis()==face.getAxis())attached=true;
            }
        }
        int status=attached?7:6;
        if(cache.size()+seen.size()>DISCOVERY_LIMIT*4)cache.clear();
        if(seen.size()<=DISCOVERY_LIMIT)for(var pos:seen)cache.put(pos,status);
        return status;
    }
    private static void refresh(ServerLevel world){
        long revision=epoch(world);
        if(Objects.equals(surveyed.get(world),revision))return;
        surveyed.put(world,revision);
        snowGroups = null;
        var old=networks.getOrDefault(world,List.of());
        var groups=new LinkedHashSet<Group>();
        for(var link:old)groups.add(link.group);
        for(var g:groups){
            g.links.clear();g.actualFlow=0;g.absorbed=0;running.remove(g);
        }
        var plumbing=new CoolingPlumbing(world);
        for(var cpu:computers)if(cpu.getLevel()==world)plumbing.add(cpu);
        var current=plumbing.discover();
        networks.put(world,current);
        for(var link:current){
            link.group.links.add(link);groups.add(link.group);running.add(link.group);
        }
        for(var g:groups)g.rebuildSamples();
    }
    private static void tick(ServerTickEvent.Post e){
        for(var entry:changedTanks.entrySet()){
            var pending=entry.getValue();
            while(!pending.isEmpty()){
                var pos=pending.removeFirst();
                var n=section(entry.getKey(),pos);
                if(n!=null && n.group()==null)clearWaterLevel(entry.getKey(),n);
            }
        }
        changedTanks.clear();
        for(var world:e.getServer().getAllLevels())refresh(world);
        for(var g:running)g.run(e.getServer().getTickCount());
        if (snowGroups == null) snowGroups = running.toArray(Group[]::new);
        for (var group : snowGroups) group.clearSnow();
    }
}
