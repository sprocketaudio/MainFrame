package net.sprocketgames.mainframe.hardware;

import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

class AntennaElement extends ConnectedPart {
    private static final Direction[] FACES = Direction.values();

    AntennaElement(Properties properties) {
        super(properties);
        BlockState state = defaultBlockState();
        for (BooleanProperty joint : PipeBlock.PROPERTY_BY_DIRECTION.values()) state = state.setValue(joint, false);
        registerDefaultState(state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ModelShapes.outline(state);
    }
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ModelShapes.of(state);
    }
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        for (BooleanProperty joint : PipeBlock.PROPERTY_BY_DIRECTION.values()) builder.add(joint);
    }

    @Override
    protected BlockState connect(BlockState state, Direction face, BlockState neighbor, BlockGetter level, BlockPos adjacent) {
        boolean joined = switch (HardwareBlocks.part(neighbor)) {
            case ANTENNA_ELEMENT, QUANTUM_ANTENNA -> true;
            case COMMUNICATIONS_ARRAY, HARDWARE_CONNECTOR -> this instanceof QuantumAntenna || face != Direction.DOWN;
            default -> false;
        };
        return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face), joined);
    }

    BlockState refresh(BlockState state, LevelReader level, BlockPos pos) {
        for (Direction face : FACES) {
            BlockPos adjacent = pos.relative(face);
            if (level.hasChunkAt(adjacent)) state = connect(state, face, level.getBlockState(adjacent), level, adjacent);
        }
        return state;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }
}
