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
    // Late block entity teardown can follow LevelEvent.Unload. Do not enqueue new work for it.
    private static final Set<ServerLevel> unloading=Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<CpuEntity> computers=new LinkedHashSet<>();
    private static final Map<ServerLevel,Long> surveyed=new IdentityHashMap<>();
    private static final Map<ServerLevel,List<Link>> networks=new IdentityHashMap<>();
    private static final Set<Group> running=new LinkedHashSet<>();
    private static Group[] snowGroups;
    private static final Map<ServerLevel,LinkedHashSet<BlockPos>> changedTanks=new IdentityHashMap<>();
    private static final Map<ServerLevel,Long> revisions=new IdentityHashMap<>();
    private static final Map<ServerLevel,Set<Long>> watchedChunks=new IdentityHashMap<>();
    private static final Map<ServerLevel,Set<ReservoirNode>> supplies=new IdentityHashMap<>();
    private static final Map<ServerLevel,Set<BlockPos>> thermalWatched=new IdentityHashMap<>();
    private static final Map<ServerLevel,Set<Long>> thermalChunks=new IdentityHashMap<>();
    private static final Map<ServerLevel,ThermalConductors> conductors=new IdentityHashMap<>();
    private static final Map<ServerLevel,Map<BlockPos,Segment>> contacts=new IdentityHashMap<>();
    private ReservoirNetwork(){}
    static void install(){
        CpuLifecycle.listen(cpu->{computers.add(cpu);if(cpu.getLevel() instanceof ServerLevel w)bump(w);},
                cpu->{computers.remove(cpu);if(cpu.getLevel() instanceof ServerLevel w)bump(w);});
        NeoForge.EVENT_BUS.addListener(ReservoirNetwork::tick);
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e)->chunk(e));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e)->chunk(e));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload e)->{
            if(e.getLevel() instanceof ServerLevel world)unload(world);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{unloading.clear();computers.clear();surveyed.clear();networks.clear();running.clear();snowGroups=null;revisions.clear();changedTanks.clear();watchedChunks.clear();supplies.clear();thermalWatched.clear();thermalChunks.clear();conductors.clear();contacts.clear();});
    }
    private static void unload(ServerLevel world){
        unloading.add(world);
        computers.removeIf(cpu->cpu.getLevel()==world);
        if(running.removeIf(group->group.world==world))snowGroups=null;
        surveyed.remove(world);
        networks.remove(world);
        revisions.remove(world);
        changedTanks.remove(world);
        watchedChunks.remove(world);
        supplies.remove(world);
        thermalWatched.remove(world);
        thermalChunks.remove(world);
        conductors.remove(world);
        contacts.remove(world);
    }
    static void supply(ReservoirNode node,boolean added){
        if(node.role()!=ReservoirBlock.Role.SUPPLY || !(node.getLevel() instanceof ServerLevel world) || unloading.contains(world))return;
        var nodes=supplies.computeIfAbsent(world,key->new LinkedHashSet<>());
        if(added?nodes.add(node):nodes.remove(node))bump(world);
    }
    static void watchThermal(ServerLevel world,BlockPos pos){
        thermalWatched.computeIfAbsent(world,key->new HashSet<>()).add(pos);
        thermalChunks.computeIfAbsent(world,key->new HashSet<>()).add(chunkKey(pos.getX()>>4,pos.getZ()>>4));
    }
    static ThermalConductors conductors(ServerLevel world){return conductors.get(world);}
    static Segment contact(ServerLevel world,BlockPos pos){
        return contacts.getOrDefault(world,Map.of()).get(pos);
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
                if(thermalChunks.getOrDefault(w,Set.of()).contains(key)){
                    watchedChunks.computeIfAbsent(w,k->new HashSet<>()).add(key);
                    bump(w);
                }
                for(var group:running)if(group.world==w)
                    for(var link:group.links)if(link.chunks.containsKey(key)){bump(w);return;}
            }
        }
    }
    private static void bump(ServerLevel w){if(!unloading.contains(w))revisions.merge(w,1L,Long::sum);}
    public static void topologyChanged(ServerLevel w){bump(w);}
    public static void graphicsChanged(ServerLevel w){bump(w);}
    static boolean measured(ServerLevel w){return Objects.equals(surveyed.get(w),epoch(w));}
    static long epoch(ServerLevel w){return revisions.getOrDefault(w,0L);}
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
        if(!tank && !ThermalStations.watches(w,p) && !thermalWatched.getOrDefault(w,Set.of()).contains(p)
                && HardwareBlocks.part(old)!=Part.COOLANT_PIPE && HardwareBlocks.part(state)!=Part.COOLANT_PIPE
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
        for(var member:group.members){
            member.saveShare();
            member.formed=null;
            member.failedEpoch=Long.MIN_VALUE;
            schedule(member);
        }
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
        boolean valid=true,industrial=true,commissioning;
        ThermalStationNode boiler;
        final int faces;
        double phaseChange;
        boolean vaporising(){return !tank.fluid().steam() && (commissioning || tank.charge()>0);}
        int cursor,actualFlow,minY,height,lastBand=-1;
        int produced;
        final Set<ThermalStationNode> feeds=new LinkedHashSet<>();
        int steamRoom(){return tank.capacity()-tank.volume()-produced;}
        int freeSpace(){
            int space=steamRoom();
            if(tank.volume()==0)return space;
            for(var chamber:feeds){
                space-=chamber.feedWater;
                if(space<=0)return 0;
            }
            return space;
        }
        double absorbed,rejected;
        final Map<BlockPos,Segment> samples=new HashMap<>();
        List<HardwareSurvey.Pos> snowPositions = List.of();
        Set<CpuEntity> connectedComputers = Set.of();
        Set<HardwareSurvey.Pos> snowVessel = Set.of();
        int uniquePipes;
        int lastVisual=-1;
        long reserve(){return (long)uniquePipes*NetworkConfig.reservePerPipe();}
        int available(){refresh(world);return valid?tank.drainable(reserve()):0;}
        void drain(int amount){tank.drainExternal(amount);}
        boolean accepts(boolean steam){
            if(steam)refresh(world);
            return valid && tank.accepts(tank.medium(steam)) && (!steam || industrial);
        }
        int fill(boolean steam,int amount){
            var fluid=tank.medium(steam);
            return tank.fill(CoolantReservoir.Portion.at(fluid,amount,fluid.freshTemperature()));
        }
        void rebuildSamples(){
            for(var p:samples.keySet())visual(p,0,0,0);
            samples.clear();
            industrial=true;
            feeds.clear();
            var routed=new HashSet<BlockPos>();
            for(var link:links){
                samples.putAll(link.segments);
                for(var chamber:link.chambers)if(chamber.assembly.feed()!=null)feeds.add(chamber);
                routed.addAll(link.cells);
                if(link.hardwareAttached || !link.devices.isEmpty())industrial=false;
            }
            // Every connected takeoff and return must be part of a completely surveyed route.
            for(var n:members)if(n.role()==ReservoirBlock.Role.SUPPLY || n.role()==ReservoirBlock.Role.RETURN){
                var peer=n.getBlockPos().relative(n.getBlockState().getValue(BlockStateProperties.FACING));
                if(!routed.contains(peer) && (!loaded(world,peer) || !world.getBlockState(peer).isAir()))industrial=false;
            }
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
            if(status>0 && tank.fluid().steam())status+=2;
            boolean changed=status!=lastVisual;
            for(var link:links){if(link.paintedActive!=(link.flow>0))changed=true;link.paintedActive=link.flow>0;}
            if(!changed)return;
            lastVisual=status;
            samples.forEach((p,s)->visual(p,s.fraction()<=0 || lastVisual==0 ? 0 :
                    tank.fluid().steam()?(s.link().flow>0?5:4):(s.link().flow>0?3:1),s.inward(),s.outward()));
        }
        Group(ServerLevel w,List<ReservoirNode> members,Map<LevelChunk,BlockPos> chunks,int capacity){
            world=w;this.members=members;this.chunks=chunks;
            tank=new CoolantReservoir(NetworkConfig.coolant(),capacity,NetworkConfig.circulationRate());
            int volume=0;double energy=0,charge=0;boolean steam=false;
            minY=members.stream().mapToInt(n->n.getBlockPos().getY()).min().orElseThrow();
            height=1+members.stream().mapToInt(n->n.getBlockPos().getY()).max().orElseThrow()-minY;
            for(var member:members){
                volume+=member.stored;energy+=member.energy;charge+=member.charge;
                steam|=member.stored>0 && member.steam;
            }
            tank.restore(new CoolantReservoir.Portion(tank.medium(steam),volume,energy,charge));
            transfers=new NativeReservoir.Transfers(this);
            var positions=new HashSet<BlockPos>();
            for(int i=0;i<members.size();i++){
                var n=members.get(i);n.formed=this;n.index=i;
                positions.add(n.getBlockPos());
            }
            int exterior=0;
            for(var n:members){
                for(var side:FACES)if(!positions.contains(n.getBlockPos().relative(side)))exterior++;
                var state=n.getBlockState();
                var next=ReservoirBlock.panels(state,n.getBlockPos(),positions::contains);
                if(state!=next)world.setBlock(n.getBlockPos(),next,2);
            }
            faces=exterior;
            dirty();
        }
        boolean permitted(){
            if(!valid)return false;
            var owner=members.getFirst().owner;
            for(var p:chunks.values())if(!AccessPolicy.automationAllowed(world,p,owner))return false;
            return true;
        }
        void dirty(){
            for(var chunk:chunks.keySet())NativePowerNode.markHeatDirty(chunk);
            if(!valid)return;
            // Steam still loses heat if its last pipe route is disconnected.
            if(tank.fluid().steam() && tank.volume()>0 && running.add(this))snowGroups=null;
            int band=(int)Math.ceilDiv((long)tank.volume()*height*16,tank.capacity());
            int visual=tank.fluid().steam()?-band-2:band;
            if(lastBand==visual)return;
            lastBand=visual;
            for(var n:members)if(n.getBlockState().hasProperty(ReservoirBlock.Glass.LEVEL)){
                var p=n.getBlockPos();var state=n.getBlockState();
                int level=Math.clamp(band-16*(p.getY()-minY),0,17);
                var next=state.setValue(ReservoirBlock.Glass.LEVEL,level>0 && tank.fluid().steam()?17+level:level);
                if(next!=state)world.setBlock(p,next,2);
            }
        }
        void run(long tick){
            actualFlow=0;absorbed=rejected=0;commissioning=false;boiler=null;
            phaseChange=tank.fluid().steam()?tank.requiredHeat()-tank.energy():0;
            for(var link:links){link.flow=0;link.rejected=link.exchanged=0;}
            if(!valid || links.isEmpty() || tank.fluid().steam() && !industrial || tank.volume()==0 || tank.volume()<reserve() || !permitted()){paintPipes();return;}
            availableLinks.clear();
            for(var link:links)if(link.allowed())availableLinks.add(link);
            if(availableLinks.isEmpty()){paintPipes();return;}
            double before=tank.totalHeat();
            int start=Math.floorMod(cursor++,availableLinks.size());
            actualFlow=tank.circulateParallel(tick,tank.rate(),availableLinks,start);
            availableLinks.clear();
            absorbed=tank.totalHeat()-before;
            // A pass borrows from the original mixture. Add paid whole mB only after every branch returns.
            boolean replenished=produced>0;
            if(replenished){
                fill(true,produced);
                produced=0;
            }
            if(commissioning && tank.commission()){
                stopFlow();
                commissioning=false;
                ThermalAudio.steamRelease(world,boiler.getBlockPos());
            }
            if(replenished || absorbed!=0)dirty();
            paintPipes();
        }

        private void stopFlow(){
            actualFlow=0;
            for(var link:links)link.flow=0;
        }

        // Apply standing loss after the last cell. Never change medium under a live pass.
        void finish(ThermalBalance balance){
            if(!valid || !tank.fluid().steam() || tank.volume()==0 || boiler!=null || !permitted()){
                phaseChange=0;
                return;
            }
            double excess=Math.max(0,tank.temperature()-balance.ambient());
            double loss=Math.min(tank.availableHeat(),ThermalPlant.transfer(excess,
                    tank.volume()*tank.fluid().specificHeat(),faces*balance.natural()));
            if(loss>0){
                tank.adjustHeat(-loss);
                absorbed-=loss;
                rejected+=loss;
            }
            phaseChange-=tank.requiredHeat()-tank.energy();
            if(tank.condense()){
                stopFlow();
                paintPipes();
                dirty();
            }else if(loss>0)dirty();
        }
    }
    static void schedule(ReservoirNode node) {
        if (node.getLevel() instanceof ServerLevel world && !unloading.contains(world))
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
        var next=ReservoirBlock.panels(state,node.getBlockPos(),ignored->false);
        if(state.hasProperty(ReservoirBlock.Glass.LEVEL))next=next.setValue(ReservoirBlock.Glass.LEVEL,0);
        if(next!=state)world.setBlock(node.getBlockPos(),next,2);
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
        boolean unowned=false,multipleOwners=false,water=false,steam=false;
        double minSteamEnergy=CoolantReservoir.steamFor(NetworkConfig.coolant()).minimumEnergy();
        for(var node:seen){
            if(node.owner==null)unowned=true;
            else if(!node.owner.equals(owner))multipleOwners=true;
            if(node.formed!=null)invalidate(node);
            volume+=node.stored;
            if(node.stored>0){
                steam|=node.steam;water|=!node.steam;
                if(water && steam)complete=false;
                // A changed thermal configuration must not create heat or invalidate saved contents.
                if(node.steam && (node.charge!=0 || node.energy<node.stored*minSteamEnergy-1e-6))complete=false;
            }
            if(owner==null || !AccessPolicy.automationAllowed(w,node.getBlockPos(),owner)
                    || (node.owner!=null && !AccessPolicy.teammate(owner,node.owner))
                    || (node.owner==null && (node.stored!=0 || node.energy!=0)))complete=false;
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
    public record Circuit(BlockPos source, int flow, double supply, double returned, int segments,
                          double rejected,double exchanged,List<DeviceCooling> devices) {}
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
            circuits.add(new Circuit(link.source,link.flow,link.supplyTemperature,link.returnTemperature,link.segments.size(),
                    link.rejected,link.exchanged,List.copyOf(devices)));
        }
        return new Installation(List.copyOf(vessels.values()),circuits);
    }
    public static List<net.sprocketgames.mainframe.hardware.AssemblyLocation.Box> location(CpuEntity cpu,UUID viewer,String kind,BlockPos anchor){
        for(var link:networks.getOrDefault(cpu.getLevel(),List.of())){
            var group=link.group;
            if(!group.valid || link.devices.keySet().stream().noneMatch(device->device.cpu()==cpu))continue;
            if(link.chunks.values().stream().anyMatch(p->!AccessPolicy.allowed(group.world,p,viewer)))continue;
            if(kind.equals("circuit")){
                if(link.source.equals(anchor) && AccessPolicy.canUse(group.members.getFirst().owner,viewer) && group.permitted())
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
        if(n==null || n.owner!=null && !AccessPolicy.canUse(n.owner,viewer))return null;
        var g=n.group();
        return g!=null && AccessPolicy.canUse(n.owner,viewer) && g.permitted()?g:null;
    }
    /** Identity within one supervising computer's world. Do not merge independent machines on a shared circuit. */
    public static String instrumentScope(ServerLevel world,BlockPos pos,UUID viewer){
        if(!LoadedWorld.loaded(world,pos) || !AccessPolicy.allowed(world,pos,viewer))return null;
        var node=ThermalStations.member(world,pos);
        if(node!=null && node.permitted(viewer) && node.assembly.allowed(world,node.owner) && node.assembly.allowed(world,viewer))
            return node.kind().name()+"/"+node.getBlockPos().asLong();
        var tank=inspectTank(world,pos,viewer);
        return tank==null?null:"tank/"+tank.members.getFirst().getBlockPos().asLong();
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
    private static boolean transport(ServerLevel world,BlockPos p){
        var state=world.getBlockState(p);
        var part=HardwareBlocks.part(state);
        return part==Part.COOLANT_PIPE || part==Part.COOLANT_PORT
                || state.getBlock() instanceof ThermalStationBlock block &&
                (block.kind==ThermalStationBlock.Kind.FLUID_INPUT || block.kind==ThermalStationBlock.Kind.FLUID_OUTPUT);
    }

    public static void discover(ServerLevel world,BlockPos p,UUID viewer,Set<StarterRule.Input> inputs){
        if(!LoadedWorld.loaded(world,p) || !AccessPolicy.allowed(world,p,viewer))return;
        if(inspectTank(world,p,viewer)!=null){
            inputs.addAll(MEASUREMENTS);
            inputs.add(StarterRule.Input.COOLANT_STEAM);
            ThermalMeasurements.discoverPhase(inputs);
        }else if(transport(world,p) && segment(world,p,viewer)!=null){
            if(ThermalStations.member(world,p)!=null){
                inputs.add(StarterRule.Input.PORT_TEMPERATURE);
                inputs.add(StarterRule.Input.PORT_CIRCULATION);
                return;
            }
            inputs.add(StarterRule.Input.COOLANT_TEMPERATURE);
            inputs.add(StarterRule.Input.COOLANT_CIRCULATION);
            inputs.add(StarterRule.Input.COOLANT_STEAM);
            ThermalMeasurements.discoverPhase(inputs);
        }
    }
    private static Segment segment(ServerLevel world,BlockPos p,UUID viewer){
        var s=measured(world)?contact(world,p):null;
        if(s==null)return null;
        var g=s.link().group;
        return g.permitted() && AccessPolicy.canUse(g.members.getFirst().owner,viewer)
                && s.link().allowed()?s:null;
    }
    public static StarterRule.Reading read(ServerLevel world,BlockPos p,UUID viewer,StarterRule.Input input){
        if(!LoadedWorld.loaded(world,p) || !AccessPolicy.allowed(world,p,viewer))return StarterRule.Reading.missing();
        long now=world.getGameTime();
        boolean local=input==StarterRule.Input.PORT_TEMPERATURE || input==StarterRule.Input.PORT_CIRCULATION;
        if(ThermalStations.member(world,p)!=null){
            if(!local)return ThermalMeasurements.read(world,p,viewer,input);
            input=input==StarterRule.Input.PORT_TEMPERATURE?StarterRule.Input.COOLANT_TEMPERATURE:StarterRule.Input.COOLANT_CIRCULATION;
        }else if(local)return StarterRule.Reading.missing();
        if(transport(world,p)){
            var s=segment(world,p,viewer);
            if(s==null || s.fraction()<=0)return StarterRule.Reading.missing();
            var link=s.link();
            double rate=link.flow*s.fraction();
            if(input==StarterRule.Input.COOLANT_CIRCULATION)return StarterRule.Reading.of(Math.round(rate),now);
            if(input==StarterRule.Input.STEAM_PROGRESS || input==StarterRule.Input.CONDENSATION_PROGRESS
                    || input==StarterRule.Input.PHASE_TRANSITION)return ThermalMeasurements.phaseReading(link.group,input,now);
            if(input==StarterRule.Input.COOLANT_STEAM && link.group.tank.volume()>0)
                return StarterRule.Reading.of(link.group.tank.fluid().steam()?1:0,now);
            if(rate<=0)return StarterRule.Reading.missing();
            return switch(input){
                case COOLANT_TEMPERATURE -> ThermalMeasurements.thermometer(link.group,link.loop.temperature(s.index()),now);
                default -> StarterRule.Reading.missing();
            };
        }
        var g=inspectTank(world,p,viewer);if(g==null)return StarterRule.Reading.missing();
        var t=g.tank;
        return switch(input){
            case STEAM_PROGRESS, CONDENSATION_PROGRESS, PHASE_TRANSITION -> ThermalMeasurements.phaseReading(g,input,now);
            case COOLANT_VOLUME -> StarterRule.Reading.of(t.volume(),now);
            case COOLANT_CAPACITY -> StarterRule.Reading.of(t.capacity(),now);
            case COOLANT_FILL -> StarterRule.Reading.storage(input,t.volume(),t.capacity(),now);
            case COOLANT_STEAM -> t.volume()==0?StarterRule.Reading.missing():StarterRule.Reading.of(t.fluid().steam()?1:0,now);
            case COOLANT_TEMPERATURE -> t.volume()==0?StarterRule.Reading.missing():ThermalMeasurements.thermometer(g,t.temperature(),now);
            case COOLANT_CIRCULATION -> measured(world)?StarterRule.Reading.of(g.actualFlow,now):StarterRule.Reading.missing();
            case COOLANT_HEAT -> measured(world)?StarterRule.Reading.of(Math.round(g.absorbed*1000),now):StarterRule.Reading.missing();
            default -> StarterRule.Reading.missing();
        };
    }
    public static long[] reservoirPanel(ServerLevel world,BlockPos pos,UUID viewer){
        var base=inspect(world,pos,viewer);
        if(base.length!=8)return base;
        var group=inspectTank(world,pos,viewer);
        if(group==null)return new long[0];
        var result=java.util.Arrays.copyOf(base,ThermalMeasurements.TANK_VAPORISING+1);
        ThermalMeasurements.reservoirPhase(group,result);
        result[8]=result[9]=result[10]=ThermalMeasurements.NA;
        if(group.actualFlow<=0)return result;
        double supply=0,returned=0,flow=0;
        for(var link:group.links){
            if(link.flow<=0)continue;
            supply+=link.supplyTemperature*link.flow;
            returned+=link.returnTemperature*link.flow;
            flow+=link.flow;
        }
        if(flow>0){
            result[8]=ThermalMeasurements.value(supply/flow);
            result[9]=ThermalMeasurements.value(returned/flow);
            result[10]=ThermalMeasurements.value(group.absorbed);
        }
        return result;
    }

    /** Server-authoritative inspection. Unmeasured segments carry no temperature. */
    public static long[] inspect(ServerLevel world,BlockPos p,UUID viewer){
        if(!LoadedWorld.loaded(world,p) || !AccessPolicy.allowed(world,p,viewer))return new long[0];
        if(world.getBlockState(p).getBlock() instanceof ReservoirBlock){
            var g=inspectTank(world,p,viewer);
            if(g==null){
                var node=section(world,p);
                if(node!=null && node.owner!=null && !AccessPolicy.canUse(node.owner,viewer))return new long[0];
                return new long[]{0};
            }
            if(!measured(world))return new long[]{10};
            return new long[]{1,g.tank.volume(),g.tank.capacity(),Math.round(g.tank.temperature()*1000),
                    g.actualFlow,g.reserve(),Math.round(g.rejected*1000),g.tank.fluid().steam()?1:0};
        }
        if(!transport(world,p))return new long[0];
        if(!measured(world))return new long[]{10};
        var sample=segment(world,p,viewer);
        if(sample==null)return contact(world,p)==null?new long[]{unconnected(world,p)}:new long[0];
        var g=sample.link().group;
        double weight=sample.fraction(),rate=weight*sample.link().flow;
        if(rate>0){
            long temperature=ThermalMeasurements.value(sample.link().loop.temperature(sample.index()));
            if(g.commissioning)return new long[]{2,Math.round(rate*1000),temperature,0,ThermalMeasurements.vaporisation(g.tank)};
            return new long[]{2,Math.round(rate*1000),temperature,g.tank.fluid().steam()?1:0};
        }
        return new long[]{weight<=0?5:g.tank.volume()==0?4:g.tank.volume()<g.reserve()?8:g.tank.fluid().steam()?9:3};
    }
    public static String pipeJoinFault(ServerLevel world,BlockPos first,BlockPos second){
        // A previous edit may still be awaiting this tick's circulation survey.
        if(!measured(world))return "pipe_pending";
        var a=contact(world,first);
        var b=contact(world,second);
        if(a==null || b==null)return null;
        var left=a.link().group.tank;
        var right=b.link().group.tank;
        return left.volume()>0 && right.volume()>0 && !left.fluid().id().equals(right.fluid().id())
                ? "pipe_mixed" : null;
    }

    static boolean isolated(BlockState from,Direction side,BlockState to){
        return HardwareBlocks.part(from)==Part.COOLANT_PIPE && HardwareBlocks.part(to)==Part.COOLANT_PIPE &&
                (HardwareBlocks.pipeClosed(from,side) || HardwareBlocks.pipeClosed(to,side.getOpposite()));
    }
    private static long unconnected(ServerLevel world,BlockPos p){
        if(HardwareBlocks.part(world.getBlockState(p))!=Part.COOLANT_PIPE)return 7;
        for(var side:FACES){
            var q=p.relative(side);
            if(!LoadedWorld.loaded(world,q))continue;
            var state=world.getBlockState(q);
            if(isolated(world.getBlockState(p),side,state))continue;
            if(HardwareBlocks.part(state)==Part.COOLANT_PIPE || HardwareBlocks.part(state)==Part.COOLANT_PORT
                    || ReservoirBlock.circulationFace(state,side.getOpposite())
                    || ThermalStationBlock.fluidFace(state,side.getOpposite()))return 7;
        }
        return 6;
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
            g.links.clear();g.actualFlow=0;g.absorbed=g.rejected=0;running.remove(g);
        }
        var banks=new ThermalConductors(world);
        var plumbing=new CoolingPlumbing(world,banks);
        for(var cpu:computers)if(cpu.getLevel()==world)plumbing.add(cpu);
        ThermalStations.addRoutes(world,plumbing,revision);
        thermalWatched.remove(world);
        thermalChunks.remove(world);
        var current=plumbing.discover(supplies.getOrDefault(world,Set.of()));
        networks.put(world,current);
        var pipes=new HashMap<BlockPos,Segment>();
        for(var link:current){
            link.group.links.add(link);groups.add(link.group);running.add(link.group);
            pipes.putAll(link.segments);
        }
        contacts.put(world,pipes);
        banks.prepare(pipes);
        // Ports have loop samples but are neither extra pipe inventory nor conductor contacts.
        for(var link:current)pipes.putAll(link.ports);
        conductors.put(world,banks);
        for(var g:groups){
            g.rebuildSamples();
            if(g.valid && g.tank.fluid().steam() && g.tank.volume()>0)running.add(g);
        }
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
        // Read the live configuration once per pass, not once for each contact.
        var balance=NetworkConfig.thermals();
        double film=ThermalPlant.bankFilm(balance);
        for(var world:e.getServer().getAllLevels()){
            refresh(world);
            ThermalStations.preparePasses(world,balance.ambient());
        }
        for(var g:running)g.run(e.getServer().getTickCount());
        for(var world:e.getServer().getAllLevels()){
            conductors.get(world).exchange(balance);
            ThermalStations.tick(world,film);
        }
        for(var it=running.iterator();it.hasNext();){
            var group=it.next();
            group.finish(balance);
            if(group.links.isEmpty() && (!group.tank.fluid().steam() || group.tank.volume()==0)){
                it.remove();
                snowGroups=null;
            }
        }
        if (snowGroups == null) snowGroups = running.toArray(Group[]::new);
        for (var group : snowGroups) group.clearSnow();
    }
}
