package net.sprocketgames.basecontrol.hardware.wiring;

import net.sprocketgames.basecontrol.runtime.LoadedWorld;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.basecontrol.hardware.HardwareBlocks;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;
import net.sprocketgames.basecontrol.runtime.WiredDevice;
import net.sprocketgames.basecontrol.runtime.WiredNetwork;

/** A physical port has exactly one route within its dimension. Hidden lanes are identified by domain and dye. */
public final class CableRoutes {
    public enum Domain { NETWORK, DISPLAY }
    public record Link(BlockPos destination, int arrivalPort, int copperUnits, WiredNetwork.Status status,
                       List<BlockPos> path, Domain domain, int color, long revision, BlockPos start, int departurePort) {
        public boolean special() {return !path.isEmpty();}
        public boolean valid(ServerLevel world,UUID actor) {
            if(!special())return true;
            var data=NativeWireData.at(world);
            if(status!=WiredNetwork.Status.READY || !permitted(world,start,actor) || !permitted(world,destination,actor))return false;
            if(color<0) {
                if(!LoadedWorld.loaded(world,start) || !LoadedWorld.loaded(world,destination)
                        || data.changedSince(start,revision) || data.changedSince(destination,revision))return false;
                var lead=data.at(new WireMap.Port(start,departurePort));
                if(lead==null || !AccessPolicy.teammate(lead.owner(),actor)
                        || !endpoint(world.getBlockState(start),domain) || !endpoint(world.getBlockState(destination),domain))return false;
                for(var p:path)if(!AccessPolicy.allowed(world,p,actor))return false;
                return PatchShape.clear(world,lead);
            }
            boolean witnessed=data.proofs.covers(this);
            if(lane(data,new WireMap.Port(start,departurePort),world.getBlockState(start),domain)!=color
                    || lane(data,new WireMap.Port(destination,arrivalPort),world.getBlockState(destination),domain)!=color)return false;
            for(var p:path) {
                var c=data.cell(p,domain,color);
                if(c==null || !AccessPolicy.teammate(c.owner(),actor) || !AccessPolicy.passiveRouteAllowed(world,p,actor))return false;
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
        if(level.getBlockEntity(p) instanceof WiredDevice device && !AccessPolicy.teammate(device.ownerId(),actor))return false;
        return net.sprocketgames.basecontrol.hardware.display.DisplaySystem.panelPermits(level,p,actor);
    }
    public static boolean networkCable(BlockState state){return fibre(state);}
    static boolean rigidNetwork(BlockState state){return id(state).equals("basecontrol:network_cable") || fibre(state);}
    static Domain rigidDomain(BlockState state){
        if(rigidNetwork(state))return Domain.NETWORK;
        return id(state).equals("basecontrol:display_cable")?Domain.DISPLAY:null;
    }
    static boolean displayPhysical(BlockState state,Direction face){
        return (rigidDomain(state)==Domain.DISPLAY || endpoint(state,Domain.DISPLAY))
                && (!displaySocket(state) || face==back(state).getOpposite());
    }
    public static boolean displaySocket(BlockState state){return state.is(WireRegistration.DISPLAY_SOCKET.get());}
    public static boolean fibre(BlockState state){return state.is(WireRegistration.FIBRE.get());}
    static boolean socket(BlockState s,Domain d){return d==Domain.DISPLAY && displaySocket(s);}
    static boolean distributor(BlockState s,Domain d){
        return s.getBlock() instanceof JackFixtureBlock fixture?fixture.domain==d:
                d==Domain.DISPLAY && id(s).equals("basecontrol:display_bus");
    }
    static boolean distributorHost(String id){
        return switch(id){
            case "basecontrol:display_bus","basecontrol:compact_display_bus","basecontrol:standard_display_bus",
                    "basecontrol:advanced_display_bus","basecontrol:network_switch","basecontrol:compact_network_switch",
                    "basecontrol:advanced_network_switch" -> true;
            default -> false;
        };
    }
    static Direction back(BlockState s){return s.hasProperty(BlockStateProperties.FACING)
            ?s.getValue(BlockStateProperties.FACING).getOpposite():Direction.DOWN;}
    static boolean endpoint(BlockState s,Domain domain) {
        var name=id(s);
        if(domain==Domain.DISPLAY) return socket(s,domain) || distributor(s,domain) || HardwareBlocks.isTerminal(s.getBlock())
                || name.equals("basecontrol:graphics_controller") || name.equals("basecontrol:display_panel");
        return HardwareBlocks.isSwitch(s.getBlock()) || HardwareBlocks.isTerminal(s.getBlock())
                || HardwareBlocks.isNetworkController(s.getBlock()) || net.sprocketgames.basecontrol.hardware.NetworkHardware.kind(s.getBlock())!=WiredNetwork.Node.EMPTY || switch(name) {
                    case "basecontrol:basic_computer","basecontrol:sensor","basecontrol:actuator" -> true;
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
            return d==Domain.DISPLAY && p.physical() && p.face()!=JackFixtureBlock.front(s);
        }
        if(!p.physical() || data.at(p)!=null || lane(data,p,s,d)>=0)return false;
        return !socket(s,d)||p.face()==back(s).getOpposite();
    }
    static WireMap.Port adjacentPort(BlockState source,Direction face,BlockPos pos,BlockState target,Domain domain){
        Direction opposite=face.getOpposite();
        if(target.getBlock() instanceof JackFixtureBlock fixture){
            if(fixture.domain!=domain)return null;
            if(domain==Domain.NETWORK)
                return rigidNetwork(source) && JackFixtureBlock.front(target)==opposite?WireMap.Port.jack(pos,0):null;
            if(!displayPhysical(source,face))return null;
            return JackFixtureBlock.front(target)==opposite?WireMap.Port.jack(pos,0):new WireMap.Port(pos,opposite);
        }
        // A rigid cable bridges the space between a recessed plate and the block boundary.
        if(domain==Domain.NETWORK && !rigidNetwork(source) && !rigidNetwork(target)
                && endpoint(source,domain) && endpoint(target,domain)
                && (!PortGeometry.flush(source,face) || !PortGeometry.flush(target,opposite)))return null;
        return new WireMap.Port(pos,opposite);
    }
    static boolean rigidAttached(ServerLevel level,BlockPos pos,BlockState state){
        var front=JackFixtureBlock.front(state);
        var adjacent=pos.relative(front);
        if(!LoadedWorld.loaded(level,adjacent))return state.getValue(JackFixtureBlock.RIGID);
        var target=level.getBlockState(adjacent);
        return state.getBlock() instanceof DisplayJunctionBlock?displayPhysical(target,front.getOpposite()):rigidNetwork(target);
    }
    static boolean fixtureWired(ServerLevel level,BlockPos pos,BlockState state){
        if(state.getBlock() instanceof DisplayJunctionBlock){
            for(var face:Direction.values()){
                var adjacent=pos.relative(face);
                if(!LoadedWorld.loaded(level,adjacent) || displayPhysical(level.getBlockState(adjacent),face.getOpposite()))return true;
            }
            return false;
        }
        return !LoadedWorld.loaded(level,pos.relative(JackFixtureBlock.front(state))) || rigidAttached(level,pos,state);
    }
    public static Link link(ServerLevel level,BlockPos source,Direction face,UUID actor,Domain domain) {
        return link(level,source,face,actor,domain,p->{});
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
        var lead=data.at(port);
        if(lead!=null) {
            if(lead.domain()!=domain)return null;
            var far=lead.other(port);
            var path=List.copyOf(PatchShape.cells(lead));
            var found=new Link(far.pos(),far.index(),Math.max(1,(int)Math.ceil(lead.from().distanceTo(lead.to())))*8,
                    WiredNetwork.Status.READY,path,domain,-1,data.revision,source,index);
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
        }
        return new Link(p,arrival.index(),0,WiredNetwork.Status.READY,List.of(),domain,-1,0,source,index);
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
            if(!AccessPolicy.allowed(world,pos,actor) || !AccessPolicy.teammate(cell.owner(),actor)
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
