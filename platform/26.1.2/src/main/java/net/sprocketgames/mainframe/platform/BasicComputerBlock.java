package net.sprocketgames.mainframe.platform;

import net.sprocketgames.mainframe.hardware.ModelShapes;
import net.minecraft.core.Direction;
import net.sprocketgames.mainframe.hardware.ComputerDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class BasicComputerBlock extends DeviceBlock {
    BasicComputerBlock(Properties properties) {
        super(properties);
        registerDefaultState(net.sprocketgames.mainframe.hardware.wiring.PortGeometry.defaults(
                defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING,ComputerDisplay.ACTIVITY);
        net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p->builder.add(p));
    }

    @Override public <T extends net.minecraft.world.level.block.entity.BlockEntity>
    net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(net.minecraft.world.level.Level world,
            BlockState state,net.minecraft.world.level.block.entity.BlockEntityType<T> type){
        return world instanceof net.minecraft.server.level.ServerLevel?ComputerDisplay::sample:null;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return net.sprocketgames.mainframe.hardware.wiring.PortGeometry.place(defaultBlockState().setValue(
                BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite()),context);
    }
    @Override protected BlockState updateShape(BlockState state,net.minecraft.world.level.LevelReader level,
            net.minecraft.world.level.ScheduledTickAccess ticks,net.minecraft.core.BlockPos pos,Direction face,
            net.minecraft.core.BlockPos adjacent,BlockState neighbour,net.minecraft.util.RandomSource random) {
        return net.sprocketgames.mainframe.hardware.wiring.PortGeometry.arm(state,face,neighbour);
    }
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,net.minecraft.world.level.BlockGetter level,
            net.minecraft.core.BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context) {
        return ModelShapes.of(state);
    }
}
