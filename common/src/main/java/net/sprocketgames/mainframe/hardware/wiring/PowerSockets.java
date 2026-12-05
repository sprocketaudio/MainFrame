package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.hardware.power.SupplyBlock;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import java.util.function.ToIntBiFunction;

/** Red sockets occupy their own saved port IDs, including on the Basic Computer. */
public final class PowerSockets {
    private PowerSockets() {}

    static boolean output(BlockState state) {
        return CableRoutes.id(state).equals("mainframe:thermoelectric_generator");
    }

    static boolean endpoint(BlockState state) {
        return output(state) || state.getBlock() instanceof SupplyBlock.Input
                || CableRoutes.id(state).equals("mainframe:basic_computer");
    }

    static boolean compatible(BlockState first, BlockState second) {
        return endpoint(first) && endpoint(second) && output(first) != output(second);
    }

    static int anchor(BlockState state, WireMap.Port port) {
        return anchor(state,port,false);
    }

    static boolean previousInputAnchor(BlockState state,WireMap.Port port,int saved) {
        return saved>=0 && state.getBlock() instanceof SupplyBlock.Input && anchor(state,port,true)==saved;
    }

    private static int anchor(BlockState state,WireMap.Port port,boolean previous) {
        if(!port.power() || !endpoint(state))return -1;
        int index=port.index()-WireMap.Port.POWER;
        Direction face=Direction.values()[index/4];
        int slot=index%4;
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
        Direction rear=state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        if(face!=rear || slot!=0)return -1;
        return PortGeometry.pack(new Vec3(.5,(output(state)?12.5:10.25)/16,.5)
                .add(normal.scale(7/16d)).subtract(right.scale(4.5/16)),face);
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
        var lead=data.at(start);
        if(lead==null || lead.domain()!=CableRoutes.Domain.POWER)return 0;
        var end=lead.other(start);
        if(!LoadedWorld.loaded(world,end.pos()))return 0;
        var origin=world.getBlockState(source);
        var target=world.getBlockState(end.pos());
        int startAnchor=lead.start().equals(start)?lead.startAnchor():lead.endAnchor();
        int endAnchor=lead.start().equals(start)?lead.endAnchor():lead.startAnchor();
        if(!compatible(origin,target) || !output(origin) || anchor(origin,start)!=startAnchor
                || !CableRoutes.permitted(world,source,lead.owner()) || !CableRoutes.permitted(world,end.pos(),lead.owner())
                || lead.path()==null || lead.path().chunks.stream().anyMatch(chunk->!LoadedWorld.loaded(world,chunk))
                || !CableSections.get(world,lead).allowed(world,lead.owner(),new java.util.HashMap<>())
                || !PatchShape.clear(world,lead))return 0;
        return accept.applyAsInt(end.pos(),PortGeometry.face(end,endAnchor));
    }
}
