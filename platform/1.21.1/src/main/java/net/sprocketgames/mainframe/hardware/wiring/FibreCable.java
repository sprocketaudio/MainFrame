package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

final class FibreCable extends Block {
    private static final Direction[] SIDES=Direction.values();
    private static final VoxelShape[] SHAPES=connectedShapes();
    FibreCable(Properties p) {
        super(p.noOcclusion());
        var state = defaultBlockState();
        for (var side : Direction.values()) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), false);
        registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(property -> builder.add(property));
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = defaultBlockState();
        for (var side : Direction.values()) {
            var pos = context.getClickedPos().relative(side);
            boolean connected = context.getLevel().hasChunkAt(pos)
                    && connects(context.getLevel().getBlockState(pos)) && net.sprocketgames.mainframe.hardware.wiring.PortGeometry.allows(context.getLevel().getBlockState(pos),side.getOpposite(),net.sprocketgames.mainframe.hardware.wiring.CableRoutes.Domain.NETWORK);
            state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), connected);
        }
        return state;
    }
    private boolean connects(BlockState state) {
        return CableRoutes.networkCable(state) || CableRoutes.endpoint(state,CableRoutes.Domain.NETWORK)
                || CableRoutes.id(state).equals("mainframe:network_cable");
    }
    @Override protected BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level,
                                               BlockPos pos, BlockPos neighbor) {
        var property=PipeBlock.PROPERTY_BY_DIRECTION.get(side);
        boolean connected=connects(other) && net.sprocketgames.mainframe.hardware.wiring.PortGeometry.allows(other,side.getOpposite(),net.sprocketgames.mainframe.hardware.wiring.CableRoutes.Domain.NETWORK);
        return state.setValue(property,connected);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask=0;
        for (var side : SIDES) if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) mask |= 1<<side.ordinal();
        return SHAPES[mask];
    }
    private static VoxelShape[] connectedShapes() {
        var shapes=new VoxelShape[64];
        for (int mask=0;mask<shapes.length;mask++) {
            var shape=Block.box(6,6,6,10,10,10);
            for (var direction : SIDES) {
                if ((mask & 1<<direction.ordinal())==0) continue;
                int x = direction.getStepX(), y = direction.getStepY(), z = direction.getStepZ();
                shape = Shapes.or(shape, Block.box(6+Math.min(0,x)*6,6+Math.min(0,y)*6,6+Math.min(0,z)*6,
                        10+Math.max(0,x)*6,10+Math.max(0,y)*6,10+Math.max(0,z)*6));
            }
            shapes[mask]=shape;
        }
        return shapes;
    }
}
