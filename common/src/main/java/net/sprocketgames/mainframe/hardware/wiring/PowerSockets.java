package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.sprocketgames.mainframe.manufacturing.MachineAttachment;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.hardware.power.SupplyBlock;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.core.PowerFanout;
import java.util.function.ToIntBiFunction;

/** Red sockets occupy their own saved port IDs, including on the Basic Computer. */
public final class PowerSockets {
    private static final ThreadLocal<Boolean> DISTRIBUTING=new ThreadLocal<>();
    record Recipient(BlockPos pos,Direction side) {}
    private PowerSockets() {}

    static boolean output(BlockState state) {
        String id=CableRoutes.id(state);
        return state.getBlock() instanceof PowerInterface && state.getValue(PowerInterface.IMPORT)
                || id.equals("mainframe:thermoelectric_generator") || id.equals("mainframe:thermoelectric_output");
    }

    static boolean endpoint(BlockState state) {
        return state.getBlock() instanceof PowerInterface || output(state) || PowerDistributor.junction(state) || MachineAttachment.powerSocket(state)
                || CableRoutes.id(state).equals("mainframe:device_dock") || CableRoutes.id(state).equals("mainframe:wireless_charging_station")
                || state.getBlock() instanceof SupplyBlock.Input
                || (CableRoutes.id(state).equals("mainframe:basic_computer") || CableRoutes.id(state).equals("mainframe:advanced_computer"));
    }

    private static boolean top(WireMap.Port port) {
        return (port.index()-WireMap.Port.POWER)/4==Direction.UP.ordinal();
    }

    static boolean compatible(BlockState first,WireMap.Port a, BlockState second,WireMap.Port b) {
        return anchor(first,a)>=0 && anchor(second,b)>=0
                && (PowerDistributor.junction(first) || PowerDistributor.junction(second)
                || output(first)!=output(second));
    }

    enum Role { DISTRIBUTOR, SOURCE, CONSUMER, UNAVAILABLE }

    private static Role role(ServerLevel world,WireMap.Port port) {
        if(!LoadedWorld.loaded(world,port.pos()))return Role.UNAVAILABLE;
        var state=world.getBlockState(port.pos());
        if(anchor(state,port)<0)return Role.UNAVAILABLE;
        if(PowerDistributor.junction(state))return Role.DISTRIBUTOR;
        return output(state)?Role.SOURCE:Role.CONSUMER;
    }

    // Follow the physical lane, including the proposed segment, before charging for it.
    // A temporary permission failure must never turn a loop into an allowed connection.
    private static java.util.Set<BlockPos> plates(ServerLevel world,WireMap data,BlockPos wall,int color){
        var found=new java.util.LinkedHashSet<BlockPos>();
        var seen=new java.util.HashSet<BlockPos>();
        var queue=new java.util.ArrayDeque<BlockPos>();
        queue.add(wall);
        while(!queue.isEmpty()){
            var cell=queue.remove();
            if(!seen.add(cell))continue;
            if(seen.size()>128)return null;
            for(var face:Direction.values()){
                var next=cell.relative(face);
                if(data.cell(next,CableRoutes.Domain.POWER,color)!=null)queue.add(next);
                var tap=data.binding(WireMap.Port.rear(next,color));
                if(tap==null || tap.domain()!=CableRoutes.Domain.POWER)continue;
                if(!LoadedWorld.loaded(world,next))return null;
                var state=world.getBlockState(next);
                if(state.getBlock() instanceof PowerDistributor.Plate && CableRoutes.back(state)==face.getOpposite())
                    found.add(next);
            }
        }
        return found;
    }

    static String concealedFault(ServerLevel world,WireMap data,BlockPos wall,int color,BlockPos newTap){
        var ends=plates(world,data,wall,color);
        if(ends==null)return "unavailable_route";
        if(newTap!=null)ends.add(newTap);
        if(ends.size()<2)return "";
        if(ends.size()>2)return "branch";
        var it=ends.iterator();
        return joinFault(world,data,it.next(),it.next(),port->role(world,port));
    }

    // Walk distributor links only. Sources and consumers terminate a branch.
    private static java.util.Set<BlockPos> component(ServerLevel world,WireMap data,BlockPos root,
            java.util.function.Function<WireMap.Port,Role> roles) {
        var visited=new java.util.LinkedHashSet<BlockPos>();
        var pending=new java.util.ArrayDeque<BlockPos>();
        visited.add(root);
        pending.add(root);
        while(!pending.isEmpty()){
            var pos=pending.remove();
            if(world!=null)for(var binding:data.bindingsAt(pos)){
                if(binding.domain()!=CableRoutes.Domain.POWER)continue;
                var wall=pos.relative(CableRoutes.back(world.getBlockState(pos)));
                if(data.cell(wall,binding.domain(),binding.color())==null)continue;
                var peers=plates(world,data,wall,binding.color());
                if(peers==null)return null;
                for(var peer:peers)if(visited.add(peer))pending.add(peer);
                if(visited.size()>256)return null;
            }
            for(int index=WireMap.Port.POWER;index<WireMap.Port.COUNT;index++){
                var port=new WireMap.Port(pos,index);
                var lead=data.at(port);
                if(lead==null || lead.domain()!=CableRoutes.Domain.POWER)continue;
                var peer=lead.other(port);
                var role=roles.apply(peer);
                if(role==Role.UNAVAILABLE)return null;
                if(role==Role.DISTRIBUTOR && visited.add(peer.pos())){
                    if(visited.size()>256)return null;
                    pending.add(peer.pos());
                }
            }
        }
        return visited;
    }

    static String connectionFault(ServerLevel world,WireMap.Port a,WireMap.Port b) {
        return connectionFault(world,NativeWireData.at(world),a,b,port->role(world,port));
    }

    static String connectionFault(WireMap data,WireMap.Port a,WireMap.Port b,
                                  java.util.function.Function<WireMap.Port,Role> roles) {
        return connectionFault(null,data,a,b,roles);
    }

    private static String connectionFault(ServerLevel world,WireMap data,WireMap.Port a,WireMap.Port b,
                                  java.util.function.Function<WireMap.Port,Role> roles) {
        Role first=roles.apply(a),second=roles.apply(b);
        if(first==Role.UNAVAILABLE || second==Role.UNAVAILABLE)return "unavailable_route";
        if(first!=Role.DISTRIBUTOR && second!=Role.DISTRIBUTOR)
            return first==second?"power_direction":"";
        return first==second?joinFault(world,data,a.pos(),b.pos(),roles):"";
    }

    private static String joinFault(ServerLevel world,WireMap data,BlockPos a,BlockPos b,
                                   java.util.function.Function<WireMap.Port,Role> roles){
        var left=component(world,data,a,roles);
        if(left==null)return "unavailable_route";
        if(left.contains(b))return "power_loop";
        var right=component(world,data,b,roles);
        return right==null || left.size()+right.size()>256?"unavailable_route":"";
    }
    static int anchor(BlockState state, WireMap.Port port) {
        return anchor(state,port,false);
    }

    static boolean previousInputAnchor(BlockState state,WireMap.Port port,int saved) {
        return saved>=0 && (state.getBlock() instanceof SupplyBlock.Input || MachineAttachment.part(state))
                && anchor(state,port,true)==saved;
    }

    private static int anchor(BlockState state,WireMap.Port port,boolean previous) {
        if(!port.power() || !endpoint(state))return -1;
        int index=port.index()-WireMap.Port.POWER;
        Direction face=Direction.values()[index/4];
        int slot=index%4;
        if(state.getBlock() instanceof PowerInterface)
            return slot==0 && face==PowerInterface.socket(state)
                    ?PortGeometry.pack(new Vec3(.5,.5,.5).add(PortGeometry.normal(face).scale(.5)),face):-1;
        if(state.getBlock() instanceof PowerDistributor.Plate plate)
            return face==JackFixtureBlock.front(state) && plate.hasJack(state,slot)?plate.anchor(state,slot):-1;
        if(state.getBlock() instanceof PowerDistributor){
            var socket=distributorSocket(PowerDistributor.end(state),face,slot);
            return socket==null?-1:PortGeometry.pack(socket,face);
        }
        Vec3 normal=PortGeometry.normal(face);
        Vec3 right=JackFixtureBlock.right(face);
        if(state.getBlock() instanceof SupplyBlock.Input) {
            boolean advanced=CableRoutes.id(state).equals("mainframe:advanced_power_input");
            if(!SupplyBlock.Input.socket(state,face) || slot>=(advanced?4:2))return -1;
            Vec3 up=face.getAxis().isVertical()?new Vec3(0,0,1):JackFixtureBlock.up(face);
            double height=advanced || previous?(slot<2?4.55:-3.5):0;
            Vec3 offset=right.scale((slot%2==0?-4.55:4.55)/16).add(up.scale(height/16));
            if(!previous && face.getAxis().isVertical())offset=new Vec3(-offset.z,0,offset.x);
            return PortGeometry.pack(new Vec3(.5,.5,.5).add(normal.scale(7.76/16)).add(offset),face);
        }
        if (MachineAttachment.powerSocket(state)) {
            if(face!=MachineAttachment.rear(state) || slot!=0)return -1;
            var socket=!previous && MachineAttachment.part(state)?CableGeometry.attachmentSocket(state,face,true)
                    :CableGeometry.machineSocket(face,true);
            return PortGeometry.pack(socket,face);
        }
        Direction rear=(state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ?state.getValue(BlockStateProperties.HORIZONTAL_FACING):state.getValue(BlockStateProperties.FACING)).getOpposite();
        if(face!=rear || slot!=0)return -1;
        if(CableRoutes.id(state).equals("mainframe:wireless_charging_station"))return PortGeometry.pack(new Vec3(.5,.5,.5).add(normal.scale(.5)),face);
        if(CableRoutes.id(state).equals("mainframe:device_dock"))return PortGeometry.pack(LegacySockets.dockSocket(face,true),face);
        if(output(state))return PortGeometry.pack(outputSocket(face),face);
        return PortGeometry.pack(new Vec3(.5,10.25/16,.5)
                .add(normal.scale(7/16d)).subtract(right.scale(4.5/16)),face);
    }

    static Vec3 outputSocket(Direction rear){
        // Rotate the standard rear jack with the block model.
        if(rear.getAxis().isVertical())
            return new Vec3(12.5/16,rear==Direction.UP?15/16d:1/16d,rear==Direction.UP?3.5/16:12.5/16);
        return new Vec3(.5,12.5/16,.5).add(PortGeometry.normal(rear).scale(7/16d))
                .subtract(PortGeometry.normal(rear.getClockWise()).scale(4.5/16));
    }

    static WireMap.Port target(BlockState state,BlockHitResult hit) {
        if(!endpoint(state))return null;
        var face=hit.getDirection();
        for(int slot=0;slot<4;slot++){
            var port=new WireMap.Port(hit.getBlockPos(),WireMap.Port.POWER+face.ordinal()*4+slot);
            int anchor=anchor(state,port);
            if(anchor<0)continue;
            Vec3 delta=hit.getLocation().subtract(PortGeometry.tip(port,anchor));
            if(Math.abs(delta.dot(JackFixtureBlock.right(face)))<=1.25/16
                    && Math.abs(delta.dot(JackFixtureBlock.up(face)))<=1.25/16)return port;
        }
        return null;
    }

    public static int deliver(ServerLevel world,BlockPos source,Direction face,ToIntBiFunction<BlockPos,Direction> accept) {
        var data=NativeWireData.at(world);
        var start=new WireMap.Port(source,WireMap.Port.POWER+face.ordinal()*4);
        var end=destination(world,data,start);
        return end==null?0:accept.applyAsInt(end.pos(),end.side());
    }

    private static Recipient destination(ServerLevel world,WireMap data,WireMap.Port start){
        BlockPos source=start.pos();
        if(!LoadedWorld.loaded(world,source))return null;
        var lead=data.at(start);
        if(lead==null || lead.domain()!=CableRoutes.Domain.POWER)return null;
        var end=lead.other(start);
        if(!LoadedWorld.loaded(world,end.pos()))return null;
        var origin=world.getBlockState(source);
        var target=world.getBlockState(end.pos());
        int startAnchor=lead.start().equals(start)?lead.startAnchor():lead.endAnchor();
        int endAnchor=lead.start().equals(start)?lead.endAnchor():lead.startAnchor();
        if(!compatible(origin,start,target,end) || anchor(origin,start)!=startAnchor
                || !PortGeometry.installedAnchor(target,end,endAnchor)
                || !CableRoutes.permitted(world,source,lead.owner()) || !CableRoutes.permitted(world,end.pos(),lead.owner())
                || lead.path()==null || lead.path().chunks.stream().anyMatch(chunk->!LoadedWorld.loaded(world,chunk))
                || !CableSections.get(world,lead).allowed(world,lead.owner(),new java.util.HashMap<>())
                || !PatchShape.clear(world,lead))return null;
        if (!CableRoutes.assemblySocket(world,end,lead.owner())) return null;
        return new Recipient(end.pos(),PortGeometry.face(end,endAnchor));
    }

    record Branch(BlockPos pos,Role role,Recipient recipient) {}

    static java.util.List<Recipient> consumers(BlockPos pos,
            java.util.function.Function<BlockPos,java.util.List<Branch>> branches) {
        var visited=new java.util.HashSet<BlockPos>();
        var pending=new java.util.ArrayDeque<BlockPos>();
        var consumers=new java.util.LinkedHashSet<Recipient>();
        visited.add(pos);
        pending.add(pos);
        while(!pending.isEmpty()){
            var current=pending.remove();
            for(var branch:branches.apply(current)){
                if(branch.role()==Role.DISTRIBUTOR){
                    if(visited.add(branch.pos())){
                        if(visited.size()>256)return null;
                        pending.add(branch.pos());
                    }
                }else if(branch.role()==Role.CONSUMER)consumers.add(branch.recipient());
            }
        }
        return java.util.List.copyOf(consumers);
    }

    static int distribute(ServerLevel world,BlockPos pos,Direction side,int offer,
                          ToIntBiFunction<Recipient,Integer> accept) {
        if(offer<=0 || DISTRIBUTING.get()!=null || !world.getServer().isSameThread()
                || !LoadedWorld.loaded(world,pos))return 0;
        var state=world.getBlockState(pos);
        if(!PowerDistributor.junction(state) || !PowerDistributor.socketFace(state,side))return 0;
        var data=NativeWireData.at(world);
        var consumers=consumers(pos,current->{
            var branches=new java.util.ArrayList<Branch>();
            for(int index=WireMap.Port.POWER;index<WireMap.Port.COUNT;index++){
                var port=new WireMap.Port(current,index);
                var lead=data.at(port);
                if(lead==null || lead.domain()!=CableRoutes.Domain.POWER)continue;
                var end=destination(world,data,port);
                if(end==null)continue;
                var peer=lead.other(port);
                branches.add(new Branch(peer.pos(),role(world,peer),end));
            }
            for(var binding:data.bindingsAt(current)){
                if(binding.domain()!=CableRoutes.Domain.POWER)continue;
                var link=CableRoutes.link(world,current,binding.port().index(),binding.owner(),binding.domain(),ignored->{});
                if(link==null || !link.special() || !LoadedWorld.loaded(world,link.destination()))continue;
                var peer=data.binding(new WireMap.Port(link.destination(),link.arrivalPort()));
                if(peer!=null && peer.domain()==binding.domain() && peer.color()==binding.color()
                        && world.getBlockState(link.destination()).getBlock() instanceof PowerDistributor.Plate
                        && net.sprocketgames.mainframe.runtime.AccessPolicy.canUse(peer.owner(),binding.owner()))
                    branches.add(new Branch(link.destination(),Role.DISTRIBUTOR,null));
            }
            return branches;
        });
        if(consumers==null)return 0;
        DISTRIBUTING.set(true);
        try{
            return PowerFanout.sendTo(consumers,offer,world.getGameTime(),accept);
        }finally{
            DISTRIBUTING.remove();
        }
    }

    static WireMap.Port outlet(BlockPos pos,int slot){
        return new WireMap.Port(pos,WireMap.Port.POWER+Direction.UP.ordinal()*4+slot);
    }

    static Vec3 distributorSocket(Direction end,Direction face,int slot){
        if(face==end && slot==0)return new Vec3(.5,1.5/16,.5).add(PortGeometry.normal(end).scale(7/16d));
        if(face!=Direction.UP || slot<0 || slot>=4)return null;
        return new Vec3(.5,3/16d,.5).add(PortGeometry.normal(end.getOpposite()).scale((slot*3.5-5.25)/16));
    }
}
