package net.sprocketgames.mainframe.hardware.wiring;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The local jack coordinates also drive the block model generator. */
public abstract class JackFixtureBlock extends WallFixture {
    public static final BooleanProperty REVERSED = BooleanProperty.create("reversed");
    static final BooleanProperty RIGID = BooleanProperty.create("rigid");
    static final double JACK_RADIUS = 1.25 / 16;
    private static final Map<String,Layout> LAYOUTS = layouts();

    private record Layout(int depth,int width,int height,double[][] normal,double[][] reverse,boolean freestanding) {}
    private final Layout layout;
    final CableRoutes.Domain domain;
    private final VoxelShape[] shapes = new VoxelShape[Direction.values().length];

    private static Map<String,Layout> layouts() {
        try(var input=JackFixtureBlock.class.getResourceAsStream("/assets/mainframe/construction/switch_ports.json");
            var reader=new InputStreamReader(input,StandardCharsets.UTF_8)){
            return new Gson().fromJson(reader,new TypeToken<Map<String,Layout>>(){}.getType());
        }catch(IOException error){throw new ExceptionInInitializerError(error);}
    }

    protected JackFixtureBlock(Properties properties,String id,CableRoutes.Domain domain) {
        super(properties.noOcclusion());
        layout=java.util.Objects.requireNonNull(LAYOUTS.get(id),id);
        this.domain=domain;
        var state=defaultBlockState().setValue(BlockStateProperties.FACING,Direction.NORTH)
                .setValue(REVERSED,false).setValue(RIGID,false);
        registerDefaultState(domain==CableRoutes.Domain.DISPLAY?PortGeometry.defaults(state):state);
        for(var facing:Direction.values()){
            var shape=PortGeometry.plate(layout.depth,layout.width,layout.height,facing);
            if(layout.freestanding){
                var offset=PortGeometry.normal(facing).scale((16-layout.depth)/32d).add(up(facing).scale((layout.height-16)/32d));
                shape=shape.move(offset.x,offset.y,offset.z);
            }
            shapes[facing.ordinal()]=shape;
        }
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(BlockStateProperties.FACING,REVERSED,RIGID);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var front=freestanding()?context.getHorizontalDirection().getOpposite():context.getClickedFace();
        var state=defaultBlockState().setValue(BlockStateProperties.FACING,front);
        return PortGeometry.place(state,context);
    }
    boolean freestanding(){return layout.freestanding;}
    @Override protected boolean canSurvive(BlockState state,net.minecraft.world.level.LevelReader level,BlockPos pos){
        return freestanding() || super.canSurvive(state,level,pos);
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return shapes[front(state).ordinal()];
    }

    static Direction front(BlockState state){return state.getValue(BlockStateProperties.FACING);}
    static Vec3 right(Direction front){
        return PortGeometry.normal(front.getAxis().isHorizontal()?front.getClockWise():Direction.EAST);
    }
    static Vec3 up(Direction front){
        return PortGeometry.normal(switch(front){case UP->Direction.SOUTH;case DOWN->Direction.NORTH;default->Direction.UP;});
    }
    int rearCount(BlockState state){return !freestanding() && state.getValue(REVERSED)?layout.normal.length:1;}
    private double[][] jacks(BlockState state){return !freestanding() && state.getValue(REVERSED)?layout.reverse:layout.normal;}
    int frontCount(BlockState state){return jacks(state).length;}
    boolean hasJack(BlockState state,int jack){return jack>=0 && jack<frontCount(state);}
    private Vec3 center(BlockState state,int jack) {
        var front=front(state);
        double[] uv=jacks(state)[jack];
        double offset=freestanding()?layout.depth/32d:(layout.depth-8)/16d;
        return new Vec3(.5,.5,.5).add(PortGeometry.normal(front).scale(offset))
                .add(right(front).scale((uv[0]-8)/16)).add(up(front).scale((uv[1]-8)/16));
    }
    Vec3 rearCenter(BlockState state){
        var front=front(state);
        return new Vec3(.5,.5,.5).add(PortGeometry.normal(front).scale(-layout.depth/32d))
                .add(up(front).scale((layout.height-16)/32d));
    }
    boolean rearTarget(BlockState state,BlockHitResult hit){
        if(!freestanding() || hit.getDirection()!=front(state).getOpposite())return false;
        var delta=hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos())).subtract(rearCenter(state));
        return Math.abs(delta.dot(right(hit.getDirection())))<=JACK_RADIUS && Math.abs(delta.dot(up(hit.getDirection())))<=JACK_RADIUS;
    }
    int target(BlockState state,BlockHitResult hit) {
        var front=front(state);
        if(hit.getDirection()!=front)return -1;
        var local=hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos()));
        if(Math.abs(local.subtract(center(state,0)).dot(PortGeometry.normal(front)))>.035)return -1;
        for(int j=0;j<jacks(state).length;j++){
            var delta=local.subtract(center(state,j));
            if(Math.abs(delta.dot(right(front)))<=JACK_RADIUS && Math.abs(delta.dot(up(front)))<=JACK_RADIUS)return j;
        }
        return -1;
    }
    int anchor(BlockState state,int jack){
        var point=center(state,jack);
        return PortGeometry.pack(point,front(state));
    }
    Vec3 corner(BlockState state,BlockPos pos,int jack,int x,int y) {
        var face=jack<0?front(state).getOpposite():front(state);
        return Vec3.atLowerCornerOf(pos).add(jack<0?rearCenter(state):center(state,jack)).add(PortGeometry.normal(face).scale(.008))
                .add(right(face).scale(x*JACK_RADIUS)).add(up(face).scale(y*JACK_RADIUS));
    }
}
