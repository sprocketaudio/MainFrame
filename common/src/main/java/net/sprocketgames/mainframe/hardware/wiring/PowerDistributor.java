package net.sprocketgames.mainframe.hardware.wiring;

import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;

public final class PowerDistributor extends Block {
    // Retain the old property for saved block states. Cable topology determines direction.
    static final BooleanProperty COMBINING=BooleanProperty.create("combining");
    private static final VoxelShape LENGTH_Z=box(5,0,1,11,3,15);
    private static final VoxelShape LENGTH_X=box(1,0,5,15,3,11);
    static PowerDistributor block;
    static Plate compact, standard;

    static final class Plate extends JackFixtureBlock {
        Plate(Properties properties,String id){super(properties,id,CableRoutes.Domain.POWER);}
    }

    static boolean junction(BlockState state){
        return state.getBlock() instanceof PowerDistributor || state.getBlock() instanceof Plate;
    }

    private PowerDistributor(Properties properties){
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH)
                .setValue(COMBINING,false));
    }

    public static void register(IEventBus bus,BiConsumer<String,Function<Properties,Block>> registrar){
        registrar.accept("power_distributor",properties->block=new PowerDistributor(properties));
        registrar.accept("compact_power_socket",properties->compact=new Plate(properties,"compact_power_socket"));
        registrar.accept("power_socket",properties->standard=new Plate(properties,"power_socket"));
        bus.addListener(NativeDistributor::capabilities);
    }

    static Direction end(BlockState state){return state.getValue(BlockStateProperties.HORIZONTAL_FACING);}
    static boolean socketFace(BlockState state,Direction side){
        if(state.getBlock() instanceof Plate)return side==JackFixtureBlock.front(state);
        return side==Direction.UP || side==end(state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        builder.add(BlockStateProperties.HORIZONTAL_FACING,COMBINING);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context){
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,context.getHorizontalDirection().getOpposite());
    }
    @Override public BlockState rotate(BlockState state,Rotation rotation){
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING,rotation.rotate(end(state)));
    }
    @Override public BlockState mirror(BlockState state,Mirror mirror){
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING,mirror.mirror(end(state)));
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        return end(state).getAxis()==Direction.Axis.X?LENGTH_X:LENGTH_Z;
    }
}
