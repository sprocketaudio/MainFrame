package net.sprocketgames.basecontrol.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class PeripheralBlock extends DeviceBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;

    PeripheralBlock(Properties properties) {
        super(properties);
        registerDefaultState(net.sprocketgames.basecontrol.hardware.wiring.PortGeometry.defaults(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(BlockStateProperties.LIT,false)));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(FACING,BlockStateProperties.LIT);
            net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p->builder.add(p)); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return net.sprocketgames.basecontrol.hardware.wiring.PortGeometry.place(defaultBlockState().setValue(FACING, ctx.getClickedFace()),ctx);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.is(BaseControl.INTERFACE.get())) return super.getShape(state, level, pos, context);
        return net.sprocketgames.basecontrol.hardware.wiring.PortGeometry.plate(state);
    }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return state.is(BaseControl.INTERFACE.get()) || !level.isEmptyBlock(pos.relative(state.getValue(FACING).getOpposite()));
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction side, BlockPos neighbor, BlockState neighborState, RandomSource random) {
        return side == state.getValue(FACING).getOpposite() && !canSurvive(state,level,pos)
            ? Blocks.AIR.defaultBlockState() : net.sprocketgames.basecontrol.hardware.wiring.PortGeometry.arm(state,side,neighborState);
    }
    @Override protected boolean isSignalSource(BlockState state) { return state.is(BaseControl.ACTUATOR.get()); }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (!state.is(BaseControl.ACTUATOR.get()) || direction != state.getValue(FACING)) return 0;
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            if (!net.sprocketgames.basecontrol.runtime.LoadedWorld.active(server)) return 0;
            var chunk=net.sprocketgames.basecontrol.runtime.LoadedWorld.chunk(server,pos);
            return chunk!=null && chunk.getBlockEntities().get(pos) instanceof DeviceEntity device && device.liveOutput()?15:0;
        }
        return level.getBlockEntity(pos) instanceof DeviceEntity device && device.liveOutput() ? 15 : 0;
    }
    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state,level,pos,direction);
    }
}
