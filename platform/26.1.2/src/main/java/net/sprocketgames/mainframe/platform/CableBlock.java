package net.sprocketgames.mainframe.platform;

import net.sprocketgames.mainframe.hardware.ModelShapes;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

final class CableBlock extends PipeBlock {
    static final MapCodec<CableBlock> CODEC = simpleCodec(CableBlock::new);
    CableBlock(Properties properties) { super(4, properties); }
    @Override public MapCodec<CableBlock> codec() { return CODEC; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ModelShapes.of(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(DOWN, UP, NORTH, SOUTH, WEST, EAST);
    }
    private static boolean connects(BlockState state) {
        return net.sprocketgames.mainframe.manufacturing.MachineAttachment.part(state)
                || ComputerService.classify(state) != net.sprocketgames.mainframe.runtime.WiredNetwork.Node.EMPTY;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        var state = defaultBlockState();
        for (var side : Direction.values()) {
            var pos = ctx.getClickedPos().relative(side);
            state = state.setValue(PROPERTY_BY_DIRECTION.get(side), ctx.getLevel().hasChunkAt(pos) && connects(ctx.getLevel().getBlockState(pos)) && net.sprocketgames.mainframe.hardware.wiring.PortGeometry.allows(ctx.getLevel().getBlockState(pos),side.getOpposite(),net.sprocketgames.mainframe.hardware.wiring.CableRoutes.Domain.NETWORK));
        }
        return state;
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction side, BlockPos neighbor, BlockState neighborState, RandomSource random) {
        boolean connected = connects(neighborState) && net.sprocketgames.mainframe.hardware.wiring.PortGeometry.allows(neighborState,side.getOpposite(),net.sprocketgames.mainframe.hardware.wiring.CableRoutes.Domain.NETWORK);
        if (level instanceof net.minecraft.server.level.ServerLevel server && state.getValue(PROPERTY_BY_DIRECTION.get(side)) != connected) {
            ComputerService.invalidate(server);
        }
        return state.setValue(PROPERTY_BY_DIRECTION.get(side), connected);
    }
}
