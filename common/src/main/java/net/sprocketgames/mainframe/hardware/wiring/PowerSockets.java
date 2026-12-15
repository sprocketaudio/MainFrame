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
        return id.equals("mainframe:thermoelectric_generator") || id.equals("mainframe:thermoelectric_output");
    }

    static boolean endpoint(BlockState state) {
        return output(state) || state.getBlock() instanceof PowerDistributor || MachineAttachment.powerSocket(state)
                || state.getBlock() instanceof SupplyBlock.Input
                || CableRoutes.id(state).equals("mainframe:basic_computer");
    }

    private static boolean top(WireMap.Port port) {
        return (port.index()-WireMap.Port.POWER)/4==Direction.UP.ordinal();
    }

    static boolean compatible(BlockState first,WireMap.Port a, BlockState second,WireMap.Port b) {
        return anchor(first,a)>=0 && anchor(second,b)>=0
                && (first.getBlock() instanceof PowerDistributor || second.getBlock() instanceof PowerDistributor
                || output(first)!=output(second));
    }

    enum Role { DISTRIBUTOR, SOURCE, CONSUMER, UNAVAILABLE }

    private static Role role(ServerLevel world,WireMap.Port port) {
        if(!LoadedWorld.loaded(world,port.pos()))return Role.UNAVAILABLE;
        var state=world.getBlockState(port.pos());
        if(anchor(state,port)<0)return Role.UNAVAILABLE;
        if(state.getBlock() instanceof PowerDistributor)return Role.DISTRIBUTOR;
        return output(state)?Role.SOURCE:Role.CONSUMER;
    }

    record Link(WireMap.Port first,WireMap.Port second) {
        WireMap.Port peer(WireMap.Port port) {
            return port.equals(first)?second:port.equals(second)?first:null;
        }
    }

    // A distributor has one polarity: the end is an output exactly when combining.
    static java.util.Map<BlockPos,Boolean> directions(WireMap data,WireMap.Port root,boolean combining,
            Link proposed,java.util.function.Function<WireMap.Port,Role> roles,boolean strict) {
        var modes=new java.util.HashMap<BlockPos,Boolean>();
        var pending=new java.util.ArrayDeque<BlockPos>();
        modes.put(root.pos(),combining);
        pending.add(root.pos());
        while(!pending.isEmpty()){
            var pos=pending.remove();
            if(modes.size()>256)return null;
            for(int index=WireMap.Port.POWER;index<WireMap.Port.COUNT;index++){
                var port=new WireMap.Port(pos,index);
                var lead=data.at(port);
                var peer=lead!=null && lead.domain()==CableRoutes.Domain.POWER?lead.other(port):
                        proposed==null?null:proposed.peer(port);
                if(peer==null)continue;
                Role peerRole=roles.apply(peer);
                if(roles.apply(port)!=Role.DISTRIBUTOR || peerRole==Role.UNAVAILABLE){
                    if(strict)return null;
                    continue;
                }
                boolean sends=modes.get(pos)!=top(port);
                if(peerRole!=Role.DISTRIBUTOR){
                    if(sends==(peerRole==Role.SOURCE))return null;
                    continue;
                }
                boolean needed=!sends!=top(peer);
                Boolean previous=modes.putIfAbsent(peer.pos(),needed);
                if(previous==null)pending.add(peer.pos());
                else if(previous!=needed)return null;
            }
        }
        return modes;
    }

    static String connectionFault(ServerLevel world,WireMap.Port a,WireMap.Port b) {
        return connectionFault(NativeWireData.at(world),a,b,port->role(world,port));
    }

    static String connectionFault(WireMap data,WireMap.Port a,WireMap.Port b,
                                  java.util.function.Function<WireMap.Port,Role> roles) {
        Role first=roles.apply(a),second=roles.apply(b);
        if(first==Role.UNAVAILABLE || second==Role.UNAVAILABLE)return "unavailable_route";
        var root=first==Role.DISTRIBUTOR?a:second==Role.DISTRIBUTOR?b:null;
        if(root==null)return first==second?"power_direction":"";
        boolean loop=false;
        for(boolean combining:new boolean[]{false,true}){
            var modes=directions(data,root,combining,new Link(a,b),roles,true);
            if(modes==null)continue;
            boolean forward=first==Role.DISTRIBUTOR?modes.get(a.pos())!=top(a):first==Role.SOURCE;
            var source=forward?a:b;
            var sink=forward?b:a;
            if(!closesLoop(data,source.pos(),sink.pos(),port->{
                Boolean mode=modes.get(port.pos());
                return mode!=null && mode!=top(port);
            }))return "";
            loop=true;
        }
        return loop?"power_loop":"power_direction";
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

    static int distribute(ServerLevel world,BlockPos pos,Direction side,int offer,
                          ToIntBiFunction<Recipient,Integer> accept){
        if(offer<=0 || DISTRIBUTING.get()!=null || !world.getServer().isSameThread()
                || !LoadedWorld.loaded(world,pos))return 0;
        var state=world.getBlockState(pos);
        if(!(state.getBlock() instanceof PowerDistributor) || !PowerDistributor.socketFace(state,side))return 0;
        var endSocket=new WireMap.Port(pos,WireMap.Port.POWER+PowerDistributor.end(state).ordinal()*4);
        var incoming=new WireMap.Port(pos,WireMap.Port.POWER+side.ordinal()*4);
        var data=NativeWireData.at(world);
        if(side==Direction.UP && data.at(endSocket)==null)return 0;
        var modes=directions(data,incoming,side==Direction.UP,null,port->role(world,port),false);
        if(modes==null)return 0;
        DISTRIBUTING.set(true);
        try{
            return PowerFanout.send(new Recipient(pos,null),offer,world.getGameTime(),
                    (source,slot)->{
                        var block=world.getBlockState(source.pos());
                        if(!(block.getBlock() instanceof PowerDistributor))return null;
                        boolean combining=modes.get(source.pos());
                        var endPort=new WireMap.Port(source.pos(),WireMap.Port.POWER+PowerDistributor.end(block).ordinal()*4);
                        if(!source.pos().equals(pos) && data.at(endPort)==null)return null;
                        var port=outputPort(source.pos(),PowerDistributor.end(block),combining,slot);
                        if(port==null)return null;
                        var end=destination(world,data,port);
                        if(end==null)return null;
                        boolean distributor=world.getBlockState(end.pos()).getBlock() instanceof PowerDistributor;
                        return new PowerFanout.Link<>(distributor?new Recipient(end.pos(),null):end,distributor);
                    },accept);
        }finally{
            DISTRIBUTING.remove();
        }
    }

    static WireMap.Port outlet(BlockPos pos,int slot){
        return new WireMap.Port(pos,WireMap.Port.POWER+Direction.UP.ordinal()*4+slot);
    }

    static WireMap.Port outputPort(BlockPos pos, Direction end, boolean combining, int slot) {
        if(!combining)return outlet(pos,slot);
        return slot==0?new WireMap.Port(pos,WireMap.Port.POWER+end.ordinal()*4):null;
    }

    static Vec3 distributorSocket(Direction input,Direction face,int slot){
        if(face==input && slot==0)return new Vec3(.5,1.5/16,.5).add(PortGeometry.normal(input).scale(7/16d));
        if(face!=Direction.UP || slot<0 || slot>=4)return null;
        return new Vec3(.5,3/16d,.5).add(PortGeometry.normal(input.getOpposite()).scale((slot*3.5-5.25)/16));
    }

    /** A new source-to-sink link cannot close an existing downstream path back to the source. */
    static boolean closesLoop(WireMap data,BlockPos from,BlockPos to,java.util.function.Predicate<WireMap.Port> outgoing){
        var seen=new java.util.HashSet<BlockPos>();
        var pending=new java.util.ArrayDeque<BlockPos>();
        seen.add(to);
        pending.add(to);
        while(!pending.isEmpty()){
            var current=pending.remove();
            if(current.equals(from) || seen.size()>256)return true;
            for(int i=WireMap.Port.POWER;i<WireMap.Port.COUNT;i++){
                var port=new WireMap.Port(current,i);
                var lead=data.at(port);
                if(lead==null || lead.domain()!=CableRoutes.Domain.POWER || !outgoing.test(port))continue;
                var next=lead.other(port).pos();
                if(seen.add(next))pending.add(next);
            }
        }
        return false;
    }
}
