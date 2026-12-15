package net.sprocketgames.mainframe.hardware.power;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.runtime.*;

/** Rebuilt on plumbing or hardware changes. Ports are the only edges through a hardware casing. */
final class CoolingPlumbing {
    private static final Direction[] FACES = Direction.values();

    record Device(CpuEntity cpu, Pos card, CpuThermals thermal) {}
    record Cell(Device device, int pipe, Direction outward) {
        boolean port() { return outward != null; }
    }
    record BoilerPort(ThermalStationNode chamber, Direction outside, boolean inlet) {}
    record Segment(Link link, int index, int inward, int outward) {
        double fraction() { return link.loop.fraction(index); }
    }

    static final class Readings {
        int circuits;
        double share, inlet, outlet, heat;
    }

    static final class Link implements CoolantReservoir.Exchanger {
        final ReservoirNetwork.Group group;
        final Map<Long,BlockPos> chunks;
        final CoolantLoop loop;
        final BlockPos source;
        final Set<BlockPos> cells;
        final Map<BlockPos,Segment> ports=new HashMap<>();
        final Map<BlockPos,Segment> segments = new HashMap<>();
        final Map<Device,Readings> devices = new LinkedHashMap<>();
        final Set<ThermalStationNode> chambers = new HashSet<>();
        final Readings[] readings;
        final int[] boundary;
        int flow;
        double supplyTemperature,returnTemperature,rejected,exchanged;
        boolean paintedActive,hardwareAttached;

        Link(ReservoirNetwork.Group group, Map<Long,BlockPos> chunks, CoolantLoop loop, Set<BlockPos> cells, BlockPos source) {
            this.cells=Set.copyOf(cells);
            int size=cells.size();
            this.source = source;
            this.group = group;
            this.chunks = chunks;
            this.loop = loop;
            readings = new Readings[size];
            boundary = new int[size];
        }

        boolean allowed() {
            var owner = group.members.getFirst().owner;
            for (var device : devices.keySet()) {
                if (!PowerSystem.canExchange(device.cpu) || !AccessPolicy.teammate(owner, device.cpu.ownerId())) return false;
            }
            for (var chamber : chambers) {
                if (!chamber.permitted(owner) || !ThermalStations.current(group.world,chamber.assembly)
                        || !chamber.assembly.allowed(group.world,chamber.owner)) return false;
            }
            for (var pos : chunks.values()) if (!AccessPolicy.automationAllowed(group.world, pos, owner)) return false;
            return true;
        }

        @Override public void exchange(CoolantReservoir.Pass pass) {
            supplyTemperature=pass.temperature();
            loop.exchange(pass);
            returnTemperature=pass.temperature();
            int volume = pass.volume();
            flow = volume;
            for (var r : devices.values()) r.inlet = r.outlet = r.heat = 0;
            for (int i = 0; i < readings.length; i++) {
                var r = readings[i];
                if (r == null) continue;
                r.heat += loop.transferred(i);
                double weighted = loop.fraction(i) * loop.temperature(i);
                if (boundary[i] > 0) r.inlet += weighted;
                if (boundary[i] < 0) r.outlet += weighted;
            }
            for (var entry : devices.entrySet()) {
                var r = entry.getValue();
                r.inlet /= r.share;
                r.outlet /= r.share;
                if(volume>0 && r.heat>0)net.sprocketgames.mainframe.hardware.MainframeMilestones.award(group.world,entry.getKey().cpu.ownerId(),net.sprocketgames.mainframe.hardware.MainframeMilestones.KEEPING_YOUR_COOL);
                if (entry.getKey().card == null) PowerSystem.recordFlow(entry.getKey().cpu, (int)Math.round(volume*r.share));
            }
        }
    }

    private final ServerLevel world;
    private final Map<BlockPos,Cell> hardware = new HashMap<>();
    private final Map<BlockPos,BoilerPort> boilers = new HashMap<>();
    private final Map<BlockPos,ThermalStationNode> boilerPipes = new HashMap<>();
    private final List<BlockPos> ports = new ArrayList<>();
    private final Set<BlockPos> visited = new HashSet<>();
    private final ThermalConductors conductors;

    CoolingPlumbing(ServerLevel world,ThermalConductors conductors) { this.world = world; this.conductors=conductors; }

    void addChamber(ThermalStationNode chamber){
        var inlet=chamber.assembly.inlet();
        var outlet=chamber.assembly.outlet();
        boilers.put(inlet.getBlockPos(),new BoilerPort(chamber,inlet.front(),true));
        boilers.put(outlet.getBlockPos(),new BoilerPort(chamber,outlet.front(),false));
        boilerPipes.put(chamber.assembly.pipe(),chamber);
    }

    void add(CpuEntity cpu) {
        if (cpu.formation() == null) return;
        addDevice(new Device(cpu, null, PowerSystem.coolantThermals(cpu)), cpu.formation().coolantPorts());
        for (var point : cpu.formation().graphicsControllers().keySet()) {
            var gpu = GraphicsNode.at(world, point);
            if (gpu != null && gpu.shape() != null && gpu.permitted(cpu.ownerId()))
                addDevice(new Device(cpu, point, gpu.coolantThermals()), gpu.shape().ports());
        }
    }

    private void addDevice(Device device, Collection<Pos> sockets) {
        if (device.thermal == null) return;
        device.thermal.visitConductors(p->conductors.internal(new BlockPos(p.x(),p.y(),p.z())));
        device.thermal.visitCoolantPipes((p,index) ->
                hardware.putIfAbsent(new BlockPos(p.x(),p.y(),p.z()), new Cell(device,index,null)));
        for (var p : sockets) {
            if (!device.thermal.hasCoolantPort(p)) continue;
            var pos = new BlockPos(p.x(),p.y(),p.z());
            var state = world.getBlockState(pos);
            if (HardwareBlocks.part(state) != Part.COOLANT_PORT) continue;
            var face = state.getValue(BlockStateProperties.FACING);
            if (hardware.putIfAbsent(pos, new Cell(device,-1,face)) == null) ports.add(pos);
        }
    }

    private static boolean accepts(Cell from, Cell to, Direction face) {
        if (from == null) return to == null || to.port();
        if (from.port()) {
            if (face == from.outward) return to == null || to.port() && to.device != from.device;
            return face == from.outward.getOpposite() && to != null && !to.port() && to.device == from.device;
        }
        return to != null && to.device == from.device;
    }

    List<Link> discover(Collection<ReservoirNode> supplies) {
        var result = new ArrayList<Link>();
        for (var port : ports) {
            if (!visited.add(port)) continue;
            var link = discover(port, hardware.get(port).device.cpu.ownerId());
            if (link != null) result.add(link);
        }
        for(var supply:supplies){
            if(supply.isRemoved() || supply.owner==null)continue;
            var pipe=supply.getBlockPos().relative(supply.getBlockState().getValue(BlockStateProperties.FACING));
            if(!ReservoirNetwork.loaded(world,pipe) || (HardwareBlocks.part(world.getBlockState(pipe))!=Part.COOLANT_PIPE
                    && !boilers.containsKey(pipe))
                    || !visited.add(pipe))continue;
            var link=discover(pipe,supply.owner);
            if(link!=null)result.add(link);
        }
        return result;
    }

    private Link discover(BlockPos start, UUID owner) {
        var ids = new LinkedHashMap<BlockPos,Integer>();
        var edges = new ArrayList<List<Integer>>();
        var queue = new ArrayDeque<BlockPos>();
        var fittings = new HashMap<BlockPos,Integer>();
        var supply = new LinkedHashSet<Integer>();
        var outlet = new LinkedHashSet<Integer>();
        var chunks = new HashMap<Long,BlockPos>();
        ReservoirNetwork.Group group = null;
        boolean complete = true,hardwareAttached=false;
        ids.put(start,0);
        edges.add(new ArrayList<>(3));
        queue.add(start);
        while (!queue.isEmpty()) {
            var pos = queue.remove();
            var originState = world.getBlockState(pos);
            int index = ids.get(pos);
            var cell = hardware.get(pos);
            var boiler=boilers.get(pos);
            var chamber=boilerPipes.get(pos);
            if (cell != null && !AccessPolicy.teammate(owner,cell.device.cpu.ownerId())) complete = false;
            if (!AccessPolicy.automationAllowed(world,pos,owner)) complete = false;
            chunks.putIfAbsent(ReservoirNetwork.chunkKey(pos.getX()>>4,pos.getZ()>>4),pos);
            for (var face : FACES) {
                if (cell != null && cell.port() && cell.outward.getAxis() != face.getAxis()) continue;
                var q = pos.relative(face);
                var otherBoiler=boilers.get(q);
                if(chamber!=null || boiler!=null && face!=boiler.outside){
                    boolean internal=chamber!=null?otherBoiler!=null && otherBoiler.chamber==chamber:
                            q.equals(boiler.chamber.assembly.pipe());
                    if(!internal)continue;
                    int next=enqueue(q,ids,edges,queue);
                    if(next<0)return null;
                    edges.get(index).add(next);
                    continue;
                }
                if (!ReservoirNetwork.loaded(world,q)) { complete = false; continue; }
                var other = hardware.get(q);
                var state = world.getBlockState(q);
                if(ReservoirNetwork.isolated(originState,face,state))continue;
                if(other!=null || HardwareBlocks.part(state)==Part.COOLANT_PORT &&
                        state.getValue(BlockStateProperties.FACING).getAxis()==face.getAxis())hardwareAttached=true;
                if ((cell == null || cell.port() && face == cell.outward) &&
                        ReservoirBlock.circulationFace(state,face.getOpposite())) {
                    if (!(LoadedWorld.blockEntity(world,q) instanceof ReservoirNode node) ||
                            !AccessPolicy.teammate(owner,node.owner) || node.group() == null ||
                            group != null && group != node.formed) { complete = false; continue; }
                    group = node.formed;
                    int shift=node.role()==ReservoirBlock.Role.SUPPLY ? 0 : 6;
                    fittings.merge(pos,1 << (shift+face.ordinal()),(a,b)->a|b);
                    (node.role()==ReservoirBlock.Role.SUPPLY ? supply : outlet).add(index);
                    continue;
                }
                if (otherBoiler!=null && (otherBoiler.outside!=face.getOpposite()
                        || boiler!=null && boiler.chamber==otherBoiler.chamber))continue;
                if(boilerPipes.containsKey(q))continue;
                if (other == null && otherBoiler==null && HardwareBlocks.part(state) != Part.COOLANT_PIPE ||
                        !accepts(cell,other,face) || !accepts(other,cell,face.getOpposite())) continue;
                int next = enqueue(q,ids,edges,queue);
                if(next<0)return null;
                edges.get(index).add(next);
            }
        }
        if (!complete || group == null || supply.isEmpty() || outlet.isEmpty()) return null;
        int source = edges.size(), sink = source+1;
        edges.add(new ArrayList<>(supply));
        edges.add(new ArrayList<>(outlet));
        for (int i : supply) edges.get(i).add(source);
        for (int i : outlet) edges.get(i).add(sink);
        int[][] adjacent = new int[edges.size()][];
        for (int i = 0; i < edges.size(); i++) {
            var row = edges.get(i);
            adjacent[i] = new int[row.size()];
            for (int j = 0; j < row.size(); j++) adjacent[i][j] = row.get(j);
        }
        var contacts = new CoolantLoop.Contact[adjacent.length];
        int[] blocked=new int[adjacent.length];
        Arrays.fill(blocked,-1);
        ids.forEach((pos,i) -> {
            var boiler=boilers.get(pos);
            if(boiler!=null){
                if(!boiler.inlet)blocked[i]=ids.get(boiler.chamber.assembly.pipe());
                return;
            }
            var chamber=boilerPipes.get(pos);
            if(chamber!=null){
                blocked[i]=ids.get(chamber.assembly.inlet().getBlockPos());
                contacts[i]=(t,m,fluid)->ThermalStations.heatFlow(chamber,t,m,fluid,chamber.route.loop.phaseRoom(i));
                return;
            }
            var cell = hardware.get(pos);
            if (cell != null && !cell.port())
                contacts[i] = (t,m,fluid) -> cell.device.thermal.exchangeAtPipe(cell.pipe,t,m,fluid);
        });
        var loop = new CoolantLoop(adjacent,source,sink,contacts,(from,to)->blocked[from]!=to);
        if (!loop.complete()) return null;
        var link = new Link(group,chunks,loop,ids.keySet(),fittings.entrySet().stream()
                .filter(e -> (e.getValue() & 63) != 0).map(Map.Entry::getKey).min(BlockPos::compareTo).orElseThrow());
        link.hardwareAttached=hardwareAttached;
        var driven = new HashSet<BlockPos>();
        // Lookup only. The topology retains the immutable positions discovered above.
        var neighbour = new BlockPos.MutableBlockPos();
        ids.forEach((pos,i) -> {
            var boiler=boilers.get(pos);
            if(boiler!=null){
                link.ports.put(pos,new Segment(link,i,0,0));
                boiler.chamber.route=link;
                link.chambers.add(boiler.chamber);
                return;
            }
            var cell = hardware.get(pos);
            if (cell!=null && cell.port())link.ports.put(pos,new Segment(link,i,0,0));
            if (cell == null || !cell.port()) {
                int mask=fittings.getOrDefault(pos,0);
                int inward=loop.flowsTo(source,i) ? mask & 63 : 0;
                int outward=loop.flowsTo(i,sink) ? mask >> 6 : 0;
                for (var face:FACES) {
                    var next=ids.get(neighbour.setWithOffset(pos,face));
                    if(next==null || !edges.get(i).contains(next))continue;
                    if(loop.flowsTo(i,next))outward|=1<<face.ordinal();
                    if(loop.flowsTo(next,i))inward|=1<<face.ordinal();
                }
                link.segments.put(pos,new Segment(link,i,inward,outward));
                if(cell==null && !boilerPipes.containsKey(pos) && loop.fraction(i)>0)conductors.external(pos);
            }
            if (cell == null || loop.fraction(i) <= 0) return;
            var r = link.devices.computeIfAbsent(cell.device, k -> new Readings());
            link.readings[i] = r;
            driven.add(pos);
            if (!cell.port()) return;
            var inside = ids.get(pos.relative(cell.outward.getOpposite()));
            if (inside != null && loop.flowsTo(i,inside)) {
                link.boundary[i] = 1;
                r.share += loop.fraction(i);
            } else link.boundary[i] = -1;
        });
        // Separate internal channels can share both external manifolds.
        for (var pos : ids.keySet()) {
            if (!driven.remove(pos)) continue;
            var device = hardware.get(pos).device;
            link.devices.get(device).circuits++;
            queue.add(pos);
            while (!queue.isEmpty()) {
                var current = queue.remove();
                for (var face : FACES) {
                    var q = current.relative(face);
                    if (!driven.contains(q) || hardware.get(q).device != device ||
                            !edges.get(ids.get(current)).contains(ids.get(q))) continue;
                    driven.remove(q);
                    queue.add(q);
                }
            }
        }
        return link;
    }

    private int enqueue(BlockPos pos,Map<BlockPos,Integer> ids,List<List<Integer>> edges,ArrayDeque<BlockPos> queue){
        var existing=ids.get(pos);
        if(existing!=null)return existing;
        if(ids.size()>=ReservoirNetwork.DISCOVERY_LIMIT || !visited.add(pos))return -1;
        int index=ids.size();
        ids.put(pos,index);
        edges.add(new ArrayList<>(3));
        queue.add(pos);
        return index;
    }
}
