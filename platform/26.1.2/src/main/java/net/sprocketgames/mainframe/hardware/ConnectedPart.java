package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public abstract class ConnectedPart extends Block {
    protected ConnectedPart(Properties properties) { super(properties.noOcclusion()); }

    protected abstract BlockState connect(BlockState state, Direction side, BlockState neighbor, net.minecraft.world.level.BlockGetter level, BlockPos adjacent);

    protected BlockState initial(BlockPlaceContext context) { return defaultBlockState(); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = initial(context);
        for (Direction side : Direction.values()) {
            var adjacent = context.getClickedPos().relative(side);
            state = connect(state, side, context.getLevel().getBlockState(adjacent), context.getLevel(), adjacent);
        }
        return state;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos adjacent, BlockState neighbor, net.minecraft.util.RandomSource random) {
        return connect(state, side, neighbor, level, adjacent);
    }
}
