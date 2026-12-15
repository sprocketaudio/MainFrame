package net.sprocketgames.mainframe.hardware.wiring;

import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.manufacturing.MachineAttachment;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.WiredDevice;
import net.sprocketgames.mainframe.runtime.WiredNetwork;

/** A physical port has exactly one route within its dimension. Hidden lanes are identified by domain and dye. */
public final class CableRoutes {
    public enum Domain { NETWORK, DISPLAY, POWER }
    public record Link(BlockPos destination, int arrivalPort, int copperUnits, WiredNetwork.Status status,
                       List<BlockPos> path, Domain domain, int color, long revision, BlockPos start, int departurePort) {
        public boolean special() {return !path.isEmpty();}
        public boolean valid(ServerLevel world,UUID actor) {
            if(!special())return true;
            var data=NativeWireData.at(world);
            if(status!=WiredNetwork.Status.READY || !permitted(world,start,actor) || !permitted(world,destination,actor))return false;
            if(color<0) {
                if(!LoadedWorld.loaded(world,start) || !LoadedWorld.loaded(world,destination))return false;
                var port=new WireMap.Port(start,departurePort);
                var lead=data.at(port);
                if(lead==null || data.installedAt(lead)!=revision || lead.domain()!=domain
                        || !lead.other(port).equals(new WireMap.Port(destination,arrivalPort)) || !AccessPolicy.canUse(lead.owner(),actor)
                        || !endpoint(world.getBlockState(start),domain) || !endpoint(world.getBlockState(destination),domain)
                        || !machinePort(world.getBlockState(start),departurePort) || !machinePort(world.getBlockState(destination),arrivalPort)
                        || !assemblySocket(world,port,actor)
                        || !assemblySocket(world,new WireMap.Port(destination,arrivalPort),actor))return false;
                for(var p:path)if(!AccessPolicy.passiveRouteAllowed(world,p,actor))return false;
                return PatchShape.clear(world,lead);
            }
            boolean witnessed=data.proofs.covers(this);
            if(lane(data,new WireMap.Port(start,departurePort),world.getBlockState(start),domain)!=color
                    || lane(data,new WireMap.Port(destination,arrivalPort),world.getBlockState(destination),domain)!=color)return false;
            for(var p:path) {
                var c=data.cell(p,domain,color);
                if(c==null || !AccessPolicy.canUse(c.owner(),actor) || !AccessPolicy.passiveRouteAllowed(world,p,actor))return false;
                if(LoadedWorld.loaded(world,p)) {
                    if(!hostMatches(world,p,c) || !witnessed && data.changedSince(p,revision))return false;
                } else if(!witnessed)return false;
            }
            if(witnessed)return true;
            var fresh=concealed(world,data,new WireMap.Port(start,departurePort),path.getFirst(),domain,color,actor,p->{});
            return fresh!=null && fresh.status()==WiredNetwork.Status.READY && fresh.destination().equals(destination)
                    && fresh.arrivalPort()==arrivalPort && fresh.path().equals(path);
        }
    }
    private CableRoutes(){}
    static String id(BlockState state){return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();}
    static boolean hostMatches(ServerLevel world,BlockPos pos,WireMap.Cell cell) {
        var state=world.getBlockState(pos);
        return !state.hasBlockEntity() && id(state).equals(cell.host()) && state.isCollisionShapeFullBlock(world,pos);
    }
    static boolean permitted(ServerLevel level,BlockPos p,UUID actor) {
        if(!AccessPolicy.allowed(level,p,actor))return false;
        if(level.getBlockEntity(p) instanceof WiredDevice device && !AccessPolicy.canUse(device.ownerId(),actor))return false;
        return net.sprocketgames.mainframe.hardware.display.DisplaySystem.panelPermits(level,p,actor);
    }
    public static boolean networkCable(BlockState state){return fibre(state);}
    static boolean rigidNetwork(BlockState state){return id(state).equals("mainframe:network_cable") || fibre(state);}
    static boolean rigidBranch(ServerLevel world, WireMap data, BlockPos pos, BlockState cable) {
        int connections = 0;
        for (var direction : Direction.values()) {
            var adjacent = pos.relative(direction);
            boolean connected;
            if (!LoadedWorld.loaded(world, adjacent)) {
                connected = cable.getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(direction));
            } else {
                var target = world.getBlockState(adjacent);
                connected = rigidConnection(data, cable, direction, adjacent, target);
            }
            if (connected && ++connections > 2) return true;
        }
        return false;
    }
    static boolean rigidConnection(WireMap data,BlockState cable,Direction side,BlockPos pos,BlockState target){
        if(!rigidNetwork(target) && !endpoint(target,Domain.NETWORK))return false;
        var port=adjacentPort(cable,side,pos,target,Domain.NETWORK);
        return port!=null && direct(data,port,target,Domain.NETWORK);
    }
    static Domain rigidDomain(BlockState state){
        if(rigidNetwork(state))return Domain.NETWORK;
        return id(state).equals("mainframe:display_cable")?Domain.DISPLAY:null;
    }
    static boolean displayPhysical(BlockState state,Direction face){
        if(state.getBlock() instanceof JackFixtureBlock fixture && fixture.freestanding())
            return fixture.domain==Domain.DISPLAY && PortGeometry.allows(state,face);
        return (rigidDomain(state)==Domain.DISPLAY || endpoint(state,Domain.DISPLAY))
                && PortGeometry.allows(state,face,Domain.DISPLAY);
    }
    public static boolean displaySocket(BlockState state){return state.is(WireRegistration.DISPLAY_SOCKET.get());}
    public static boolean fibre(BlockState state){return state.is(WireRegistration.FIBRE.get());}
    static boolean machine(BlockState s){return MachineAttachment.part(s) || s.getBlock() instanceof net.sprocketgames.mainframe.manufacturing.MachineBlock;}
    static boolean assemblySocket(ServerLevel world, WireMap.Port port, UUID actor) {
        if (!LoadedWorld.loaded(world, port.pos())) return false;
        var state = world.getBlockState(port.pos());
        if (!MachineAttachment.host(state) && !MachineAttachment.part(state)) return true;
        return MachineAttachment.exposed(world,port.pos(),back(state))
                && (!MachineAttachment.part(state) || MachineAttachment.connection(world, port.pos(), actor) != null);
    }
    public static boolean networkSocketAvailable(ServerLevel world,BlockPos pos,BlockPos host){
        var data=NativeWireData.at(world);
        return !MachineAttachment.networkOccupied(world,host,member->{
            if(member.equals(pos))return false;
            var state=world.getBlockState(member);
            var rear=back(state);
            if(!MachineAttachment.exposed(world,member,rear))return false;
            var port=new WireMap.Port(member,rear);
            var lead=data.at(port);
            if(lead!=null)return lead.domain()==Domain.NETWORK;
            if(lane(data,port,state,Domain.NETWORK)>=0)return true;
            return direct(data,port,state,Domain.NETWORK) && Wiring.directNeighbour(world,port,state,Domain.NETWORK);
        });
    }
    private static boolean machinePort(BlockState state,int index){
        return !machine(state) || index==back(state).ordinal();
    }
    static boolean socket(BlockState s,Domain d){return d==Domain.DISPLAY && displaySocket(s) || d==Domain.NETWORK && machine(s) && !MachineAttachment.part(s);}
    static boolean distributor(BlockState s,Domain d){
        return s.getBlock() instanceof JackFixtureBlock fixture?fixture.domain==d:
                d==Domain.DISPLAY && id(s).equals("mainframe:display_bus");
    }
    static boolean distributorHost(String id){
        return switch(id){
            case "mainframe:display_bus","mainframe:compact_display_bus","mainframe:standard_display_bus",
                    "mainframe:advanced_display_bus","mainframe:network_switch","mainframe:compact_network_switch",
                    "mainframe:advanced_network_switch" -> true;
            default -> false;
        };
    }
    static Direction back(BlockState s){if(machine(s))return MachineAttachment.rear(s);return s.hasProperty(BlockStateProperties.FACING)
            ?s.getValue(BlockStateProperties.FACING).getOpposite():Direction.DOWN;}
    static boolean endpoint(BlockState s,Domain domain) {
        if(domain==Domain.POWER)return PowerSockets.endpoint(s);
        var name=id(s);
        if(domain==Domain.DISPLAY) return socket(s,domain) || distributor(s,domain) || HardwareBlocks.isTerminal(s.getBlock())
                || name.equals("mainframe:graphics_output") || name.equals("mainframe:display_panel");
        return machine(s) || HardwareBlocks.isSwitch(s.getBlock())
                || HardwareBlocks.isNetworkController(s.getBlock()) || net.sprocketgames.mainframe.hardware.NetworkHardware.kind(s.getBlock())!=WiredNetwork.Node.EMPTY || switch(name) {
                    case "mainframe:basic_computer","mainframe:sensor","mainframe:actuator" -> true;
                    default -> false;
                };
    }
    static int lane(WireMap data,WireMap.Port p,BlockState s,Domain d) {
        if(socket(s,d) && p.index()==back(s).ordinal()) {
            var binding=data.binding(p);
            return binding==null?-1:binding.color();
        }
        if(distributor(s,d) && !p.physical() && !p.jack()) {
            var binding=data.binding(p);
            if(binding!=null && binding.domain()==d && id(s).equals(binding.host()))return binding.color();
        }
        return -1;
    }
    static boolean direct(WireMap data,WireMap.Port p,BlockState s,Domain d) {
        if(s.getBlock() instanceof JackFixtureBlock fixture){
            if(d!=fixture.domain || data.at(p)!=null)return false;
            if(p.jack())return fixture.hasJack(s,p.jackIndex());
            if(fixture.freestanding())return p.physical() && p.face()==back(s);
            return p.physical() && (d==Domain.DISPLAY ? p.face()!=JackFixtureBlock.front(s) : p.face()==back(s));
        }
        if(!p.physical() || data.at(p)!=null || lane(data,p,s,d)>=0)return false;
        if(!LegacySockets.allows(s,p.face(),d))return false;
        if(LegacySockets.single(s) && data.attachedLead(p.pos(),d)!=null)return false;
        return machine(s)?d==Domain.NETWORK && p.face()==back(s):!socket(s,d)||p.face()==back(s).getOpposite();
    }
    static WireMap.Port adjacentPort(BlockState source,Direction face,BlockPos pos,BlockState target,Domain domain){
        Direction opposite=face.getOpposite();
        if(target.getBlock() instanceof JackFixtureBlock fixture){
            if(fixture.domain!=domain)return null;
            if(fixture.freestanding() && !PortGeometry.allows(target,opposite))return null;
            if(domain==Domain.NETWORK){
                if(!rigidNetwork(source))return null;
                if(opposite==JackFixtureBlock.front(target))return WireMap.Port.jack(pos,0);
                return opposite==back(target)?new WireMap.Port(pos,opposite):null;
            }
            if(!displayPhysical(source,face))return null;
            return JackFixtureBlock.front(target)==opposite?WireMap.Port.jack(pos,0):new WireMap.Port(pos,opposite);
        }
        // Adjoining Basic Computers are independent until wired explicitly.
        if(domain==Domain.NETWORK && independentStarters(id(source),id(target)))return null;
        // A rigid cable bridges the space between a recessed plate and the block boundary.
        if(domain==Domain.NETWORK && !rigidNetwork(source) && !rigidNetwork(target)
                && endpoint(source,domain) && endpoint(target,domain)
                && (!directContact(source,face) || !directContact(target,opposite)))return null;
        return new WireMap.Port(pos,opposite);
    }
    static boolean independentStarters(String source,String target){
        return source.equals("mainframe:basic_computer") && target.equals("mainframe:basic_computer");
    }
    private static boolean directContact(BlockState state,Direction face) {
        // The starter's built-in contacts also serve adjoining machines without a cable run.
        String host=id(state);
        return host.equals("mainframe:basic_computer")
                || host.equals("mainframe:network_router") && face.getAxis().isHorizontal()
                || PortGeometry.flush(state,face);
    }
    static boolean rigidAttached(ServerLevel level,BlockPos pos,BlockState state){
        var front=JackFixtureBlock.front(state);
        var adjacent=pos.relative(front);
        if(!LoadedWorld.loaded(level,adjacent))return state.getValue(JackFixtureBlock.RIGID);
        var target=level.getBlockState(adjacent);
        return state.getBlock() instanceof DisplayJunctionBlock?displayPhysical(target,front.getOpposite()):rigidNetwork(target);
    }
    private static boolean rigidBehind(ServerLevel level,BlockPos pos,BlockState state){
        var rear=pos.relative(back(state));
        return LoadedWorld.loaded(level,rear)?rigidNetwork(level.getBlockState(rear)):state.getValue(NetworkSwitchBlock.REAR_RIGID);
    }
    static boolean fixtureWired(ServerLevel level,BlockPos pos,BlockState state){
        if(state.getBlock() instanceof DisplayJunctionBlock){
            for(var face:Direction.values()){
                var adjacent=pos.relative(face);
                if(!LoadedWorld.loaded(level,adjacent) || displayPhysical(level.getBlockState(adjacent),face.getOpposite()))return true;
            }
            return false;
        }
        return !LoadedWorld.loaded(level,pos.relative(JackFixtureBlock.front(state))) || rigidAttached(level,pos,state)
                || rigidBehind(level,pos,state);
    }
    public static Link link(ServerLevel level,BlockPos source,Direction face,UUID actor,Domain domain) {
        return link(level,source,face,actor,domain,p->{});
    }
    public static Link hubOutput(ServerLevel level,BlockPos source,int output,UUID actor) {
        return link(level,source,WireMap.Port.jack(source,output).index(),actor,Domain.NETWORK,p->{});
    }
    public static Link link(ServerLevel level,BlockPos source,Direction face,UUID actor,Domain domain,java.util.function.Consumer<BlockPos> observer) {
        var state=LoadedWorld.loaded(level,source)?level.getBlockState(source):null;
        int port=state!=null && state.getBlock() instanceof JackFixtureBlock fixture && JackFixtureBlock.front(state)==face
                && domain==fixture.domain?WireMap.Port.FRONT:face.ordinal();
        return link(level,source,port,actor,domain,observer);
    }
    public static int portCount(BlockState state,Domain domain){
        if(!distributor(state,domain))return WireMap.Port.FACE_COUNT;
        return state.getBlock() instanceof JackFixtureBlock fixture?WireMap.Port.FRONT+fixture.frontCount(state):WireMap.Port.FRONT;
    }
    public static Link link(ServerLevel level,BlockPos source,int index,UUID actor,Domain domain,java.util.function.Consumer<BlockPos> observer) {
        if(!LoadedWorld.loaded(level,source))return fault(source,index,domain,WiredNetwork.Status.INCOMPLETE);
        var data=NativeWireData.at(level);
        var port=new WireMap.Port(source,index);
        var state=level.getBlockState(source);
        if(!assemblySocket(level,port,actor))return null;
        var lead=data.at(port);
        if(lead!=null) {
            if(lead.domain()!=domain)return null;
            var far=lead.other(port);
            if(LoadedWorld.loaded(level,far.pos()) && !assemblySocket(level,far,actor)){
                observer.accept(far.pos());
                return null;
            }
            if (retiredSocket(state,port,lead) || LoadedWorld.loaded(level,far.pos())
                    && retiredSocket(level.getBlockState(far.pos()),far,lead)) return null;
            var path=List.copyOf(PatchShape.cells(lead));
            var found=new Link(far.pos(),far.index(),lead.networkCost(),
                    WiredNetwork.Status.READY,path,domain,-1,data.installedAt(lead),source,index);
            return found.valid(level,actor) ? found : fault(source,index,domain,WiredNetwork.Status.INCOMPLETE);
        }
        int color=lane(data,port,state,domain);
        if(color>=0) {
            var known=data.proofs.lookup(port,domain,color,data.revision);
            if(known!=null){
                known.path().forEach(observer);
                return known.valid(level,actor)?known:fault(source,index,domain,WiredNetwork.Status.INCOMPLETE);
            }
            return concealed(level,data,port,source.relative(back(state)),domain,color,actor,observer);
        }
        if(!direct(data,port,state,domain))return null;
        if(state.getBlock() instanceof JackFixtureBlock fixture && fixture.domain==Domain.NETWORK
                && port.physical() && !rigidBehind(level,source,state))return null;
        var face=port.jack()?JackFixtureBlock.front(state):port.face();
        var p=source.relative(face);
        if(state.getBlock() instanceof DisplayJunctionBlock && (!port.jack() || port.jackIndex()==0)){
            observer.accept(p);
            if(!LoadedWorld.loaded(level,p) || !displayPhysical(level.getBlockState(p),face.getOpposite()))return null;
        }else if(port.jack() && (port.jackIndex()!=0 || !rigidAttached(level,source,state)))return null;
        var opposite=face.getOpposite();
        var arrival=new WireMap.Port(p,opposite);
        if(LoadedWorld.loaded(level,p)){
            var next=level.getBlockState(p);
            arrival=adjacentPort(state,face,p,next,domain);
            if(arrival==null || !direct(data,arrival,next,domain))return null;
            if(!assemblySocket(level,arrival,actor)){
                observer.accept(p);
                return null;
            }
        }
        return new Link(p,arrival.index(),0,WiredNetwork.Status.READY,List.of(),domain,-1,0,source,index);
    }
    private static boolean retiredSocket(BlockState state,WireMap.Port port,WireMap.Lead lead) {
        if (HardwareBlocks.isTerminal(state.getBlock())) return lead.domain()==Domain.NETWORK;
        if (id(state).equals("mainframe:network_router"))
            return !port.physical() || !LegacySockets.routerSocket(port.face(),lead.domain());
        if (!(state.getBlock() instanceof BroadcastHubBlock) || !port.physical()) return false;
        int saved=port.equals(lead.start())?lead.startAnchor():lead.endAnchor();
        return !BroadcastHubBlock.isInput(state,port.index()) || !PortGeometry.installedAnchor(state,port,saved);
    }
    private static Link fault(BlockPos p,int index,Domain domain,WiredNetwork.Status status) {
        return new Link(p,index,0,status,List.of(),domain,-1,0,p,index);
    }
    static List<WireMap.Port> taps(ServerLevel level,WireMap data,BlockPos cell,Domain d,int color) {
        var ports=new ArrayList<WireMap.Port>();
        for(var face:Direction.values()){
            var p=cell.relative(face);
            if(!LoadedWorld.loaded(level,p))continue;
            var state=level.getBlockState(p);
            if(!(socket(state,d)||distributor(state,d)) || !p.relative(back(state)).equals(cell))continue;
            var port=socket(state,d)?new WireMap.Port(p,back(state)):WireMap.Port.rear(p,color);
            if(lane(data,port,state,d)==color)ports.add(port);
        }
        return ports;
    }
    static int neighbours(ServerLevel level,WireMap data,BlockPos p,Domain d,int color) {
        int count=taps(level,data,p,d,color).size();
        for(var side:Direction.values())if(data.cell(p.relative(side),d,color)!=null)count++;
        return count;
    }
    private static Link concealed(ServerLevel world,WireMap data,WireMap.Port source,BlockPos entry,Domain d,int color,UUID actor,
                                  java.util.function.Consumer<BlockPos> observer) {
        observer.accept(entry);
        if(data.cell(entry,d,color)==null)return null;
        var visited=new LinkedHashSet<BlockPos>();
        BlockPos pos=entry,from=null;
        while(true) {
            if(!visited.add(pos))return fault(source.pos(),source.index(),d,WiredNetwork.Status.BRANCHED);
            if(visited.size()>128)return fault(source.pos(),source.index(),d,WiredNetwork.Status.OUT_OF_RANGE);
            var cell=data.cell(pos,d,color);
            if(!AccessPolicy.allowed(world,pos,actor) || !AccessPolicy.canUse(cell.owner(),actor)
                    || !hostMatches(world,pos,cell))return fault(source.pos(),source.index(),d,WiredNetwork.Status.INCOMPLETE);
            // A new certificate must also rule out a competing socket on every adjacent face.
            for(var direction:Direction.values())if(!LoadedWorld.loaded(world,pos.relative(direction)))
                return fault(source.pos(),source.index(),d,WiredNetwork.Status.INCOMPLETE);
            var taps=taps(world,data,pos,d,color);
            if(pos.equals(entry))taps.remove(source);
            BlockPos next=null;
            int exits=taps.size();
            for(var face:Direction.values()) {
                var n=pos.relative(face);
                observer.accept(n);
                if(!n.equals(from) && data.cell(n,d,color)!=null) {next=n;exits++;}
            }
            if(exits>1)return fault(source.pos(),source.index(),d,WiredNetwork.Status.BRANCHED);
            if(!taps.isEmpty()) {
                var end=taps.getFirst();
                if(end.equals(source) || !permitted(world,end.pos(),actor))return fault(source.pos(),source.index(),d,WiredNetwork.Status.INCOMPLETE);
                var link=new Link(end.pos(),end.index(),8*visited.size(),WiredNetwork.Status.READY,List.copyOf(visited),d,color,data.revision,source.pos(),source.index());
                data.proofs.remember(world,link);
                return link;
            }
            if(next==null)return null;
            from=pos;pos=next;
        }
    }
}
