package net.sprocketgames.mainframe.hardware.wiring;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.Vec3;

/** Port dimensions are shared with the multipart model generator. */
public final class PortGeometry {
    private static final int JACK_ANCHOR=1<<24;
    private static final Map<String,int[]> DIMENSIONS;
    static {
        try(var in=PortGeometry.class.getResourceAsStream("/assets/mainframe/construction/ports.json")){
            DIMENSIONS=new Gson().fromJson(new InputStreamReader(in,StandardCharsets.UTF_8),new TypeToken<Map<String,int[]>>(){}.getType());
        }catch(java.io.IOException e){throw new ExceptionInInitializerError(e);}
    }
    private static final Map<String,net.minecraft.world.phys.shapes.VoxelShape[]> PLATES = new java.util.HashMap<>();
    static {
        DIMENSIONS.forEach((id, dimensions) -> {
            var faces=new net.minecraft.world.phys.shapes.VoxelShape[Direction.values().length];
            for(var face:Direction.values())faces[face.ordinal()]=plate(dimensions,face);
            PLATES.put(id,faces);
        });
    }
    private PortGeometry(){}
    static int anchor(BlockState state,Direction face) {
        var socket=LegacySockets.housingSocket(state,face);
        if(socket!=null)return faceAnchor(socket);
        if(state.getBlock() instanceof JackFixtureBlock fixture && fixture.freestanding() && face==JackFixtureBlock.front(state).getOpposite()){
            return faceAnchor(fixture.rearCenter(state));
        }
        int[] size=DIMENSIONS.get(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
        return centredAnchor(state,face,size);
    }
    static int faceAnchor(Vec3 p) {
        return (int)Math.round(p.x*32) | (int)Math.round(p.y*32)<<6 | (int)Math.round(p.z*32)<<12;
    }
    private static int centredAnchor(BlockState state,Direction face,int[] size) {
        int[] min={0,0,0},max={32,32,32};
        if(size!=null && state.hasProperty(BlockStateProperties.FACING)){
            var normal=state.getValue(BlockStateProperties.FACING);
            for(var axis:Direction.Axis.values()){
                int i=axis.ordinal();
                if(axis!=normal.getAxis()){min[i]=size[1]*2;max[i]=32-size[1]*2;}
                else if(normal.getAxisDirection()==Direction.AxisDirection.POSITIVE)max[i]=size[0]*2;
                else min[i]=32-size[0]*2;
            }
        }
        int value=0;
        for(var axis:Direction.Axis.values()){
            int i=axis.ordinal(),coordinate=(max[i]+min[i])/2;
            if(axis==face.getAxis())coordinate=face.getAxisDirection()==Direction.AxisDirection.POSITIVE?max[i]:min[i];
            value|=coordinate<<(6*i);
        }
        return value;
    }
    static boolean flush(BlockState state,Direction face){
        int coordinate=(anchor(state,face) >>> (6*face.getAxis().ordinal())) & 63;
        return coordinate==(face.getAxisDirection()==Direction.AxisDirection.POSITIVE?32:0);
    }
    static Vec3 normal(Direction face){return new Vec3(face.getStepX(),face.getStepY(),face.getStepZ());}
    static int pack(Vec3 center,Direction face){
        return JACK_ANCHOR | face.ordinal()<<21 | (int)Math.round(center.z*64)<<14
                | (int)Math.round(center.y*64)<<7 | (int)Math.round(center.x*64);
    }
    static boolean isJackAnchor(int anchor){return (anchor&JACK_ANCHOR)!=0;}
    static int anchor(BlockState state,WireMap.Port port){
        if(port.power())return PowerSockets.anchor(state,port);
        if(net.sprocketgames.mainframe.manufacturing.MachineAttachment.part(state)){
            return port.physical() && port.face()==CableRoutes.back(state)
                    ? faceAnchor(CableGeometry.fabricationNetworkSocket(port.face())) : -1;
        }
        if(port.jack())return state.getBlock() instanceof JackFixtureBlock fixture && fixture.hasJack(state,port.jackIndex())
                ?fixture.anchor(state,port.jackIndex()):-1;
        return port.physical()?anchor(state,port.face()):-1;
    }
    static boolean installedAnchor(BlockState state, WireMap.Port port, int saved) {
        if(anchor(state,port)==saved)return true;
        if(port.power())return PowerSockets.previousInputAnchor(state,port,saved);
        if(state.getBlock() instanceof BroadcastHubBlock)
            return saved>=0 && BroadcastHubBlock.previousAnchor(JackFixtureBlock.front(state),port.index())==saved;
        if(net.sprocketgames.mainframe.manufacturing.MachineAttachment.part(state)
                && port.physical() && port.face()==CableRoutes.back(state)){
            var previous=CableGeometry.machineSocket(port.face(),false);
            return saved==faceAnchor(previous) || saved==pack(previous,port.face());
        }
        if(state.getBlock() instanceof net.sprocketgames.mainframe.manufacturing.MachineBlock)
            return port.physical() && port.face()==CableRoutes.back(state)
                    && saved==pack(CableGeometry.machineSocket(port.face(),false),port.face());
        if(!port.physical())return false;
        // Existing worlds store the approved endpoint on the previous housing.
        return switch(CableRoutes.id(state)){
            case "mainframe:sensor","mainframe:actuator" -> saved==centredAnchor(state,port.face(),new int[]{3,1});
            case "mainframe:graphics_output" -> saved==centredAnchor(state,port.face(),null);
            case "mainframe:network_router" -> port.face().getAxis().isHorizontal() && saved==centredAnchor(state,port.face(),null);
            case "mainframe:basic_computer" -> saved==centredAnchor(state,port.face(),null)
                    || port.face()==state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite()
                    && saved==faceAnchor(new Vec3(.5,.5,.5).add(normal(port.face()).scale(7/16d)));
            case "mainframe:terminal","mainframe:wireless_bridge" ->
                    saved==centredAnchor(state,port.face(),null);
            default -> false;
        };
    }
    static boolean validAnchor(WireMap.Port port,int anchor){
        if(port.jack())return isJackAnchor(anchor) && (anchor>>>21&7)<Direction.values().length
                && (anchor&127)<=64 && (anchor>>>7&127)<=64 && (anchor>>>14&127)<=64;
        return port.physical() && (anchor>>>18)==0;
    }
    static Direction face(WireMap.Port port,int anchor){
        return isJackAnchor(anchor)?Direction.values()[anchor>>>21&7]:port.face();
    }
    /** Convert between the original saved depths and the current casing depths in either direction. */
    static int switchAnchorDepth(CableRoutes.Domain domain,WireMap.Port port,int anchor){
        if(domain!=CableRoutes.Domain.NETWORK || !port.jack())return anchor;
        var face=face(port,anchor);
        int shift=7*face.getAxis().ordinal();
        boolean positive=face.getAxisDirection()==Direction.AxisDirection.POSITIVE;
        int coordinate=(anchor>>>shift)&127;
        int depth=positive?coordinate:64-coordinate;
        int adjusted=switch(depth){case 20->32;case 32->20;default->depth;};
        int mapped=positive?adjusted:64-adjusted;
        return (anchor&~(127<<shift))|(mapped<<shift);
    }
    static Vec3 tip(WireMap.Port port,int anchor){
        Vec3 local=isJackAnchor(anchor)?new Vec3((anchor&127)/64d,(anchor>>>7&127)/64d,(anchor>>>14&127)/64d)
                :new Vec3((anchor&63)/32d,(anchor>>>6&63)/32d,(anchor>>>12&63)/32d);
        return Vec3.atLowerCornerOf(port.pos()).add(local).add(normal(face(port,anchor)).scale(.003));
    }
    public static net.minecraft.world.phys.shapes.VoxelShape plate(BlockState state){
        String id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return PLATES.get(id)[state.getValue(BlockStateProperties.FACING).ordinal()];
    }
    private static net.minecraft.world.phys.shapes.VoxelShape plate(int[] dims,Direction f){
        int span=16-2*dims[1];
        return plate(dims[0],span,span,f);
    }
    static net.minecraft.world.phys.shapes.VoxelShape plate(int depth,int width,int height,Direction f){
        var low=new double[3];var high=new double[3];
        var vertical=f.getAxis()==Direction.Axis.Y?Direction.Axis.Z:Direction.Axis.Y;
        for(var axis:Direction.Axis.values()){
            int i=axis.ordinal();
            if(axis==f.getAxis()){
                boolean positive=f.getAxisDirection()==Direction.AxisDirection.POSITIVE;
                low[i]=positive?0:16-depth;
                high[i]=positive?depth:16;
            }else{
                double halfSpan=(axis==vertical?height:width)/2d;
                low[i]=8-halfSpan;
                high[i]=8+halfSpan;
            }
        }
        return net.minecraft.world.phys.shapes.Shapes.box(low[0]/16,low[1]/16,low[2]/16,high[0]/16,high[1]/16,high[2]/16);
    }
    public static BlockState defaults(BlockState state){
        for(var property:PipeBlock.PROPERTY_BY_DIRECTION.values())state=state.setValue(property,false);
        return state;
    }
    public static boolean allows(BlockState state,Direction face){
        if(state.getBlock() instanceof JackFixtureBlock fixture && fixture.freestanding())return face.getAxis()==JackFixtureBlock.front(state).getAxis();
        if(CableRoutes.machine(state))return face==CableRoutes.back(state);
        if(state.getBlock() instanceof NetworkSwitchBlock)return face.getAxis()==JackFixtureBlock.front(state).getAxis();
        return !CableRoutes.displaySocket(state)
                || state.getValue(BlockStateProperties.FACING)==face;
    }
    public static boolean allows(BlockState state,Direction face,CableRoutes.Domain domain){
        return allows(state,face) && LegacySockets.allows(state,face,domain);
    }
    public static BlockState arm(BlockState state,Direction face,BlockState next) {
        if(state.getBlock() instanceof JackFixtureBlock fixture){
            if(fixture.freestanding() && !allows(state,face))return state;
            if(fixture.domain==CableRoutes.Domain.NETWORK){
                var front=JackFixtureBlock.front(state);
                if(face==front)return state.setValue(JackFixtureBlock.RIGID,CableRoutes.rigidNetwork(next));
                if(face==front.getOpposite())return state.setValue(NetworkSwitchBlock.REAR_RIGID,CableRoutes.rigidNetwork(next));
                return state;
            }
            boolean connected=CableRoutes.displayPhysical(next,face.getOpposite());
            return JackFixtureBlock.front(state)==face?state.setValue(JackFixtureBlock.RIGID,connected):
                    state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face),connected);
        }
        var domain=CableRoutes.rigidDomain(next);
        return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face),domain!=null
                && CableRoutes.endpoint(state,domain) && allows(state,face,domain));
    }
    public static BlockState place(BlockState state,BlockPlaceContext context){
        for(var side:Direction.values()){
            var p=context.getClickedPos().relative(side);
            if(context.getLevel().hasChunkAt(p))state=arm(state,side,context.getLevel().getBlockState(p));
        }
        return state;
    }
}
