package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class CpuControlBlock extends Block implements EntityBlock {
    CpuControlBlock(Properties properties) { super(properties); }
    static final class Control extends CpuControlBlock {
        Control(Properties props) {
            super(props.noOcclusion());
            registerDefaultState(defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT,false));
        }
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT);
        }
    }
    static class Advanced extends Terminal {
        Advanced(Properties properties){super(properties);}
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block,BlockState> builder){
            super.createBlockStateDefinition(builder);
            builder.add(ComputerDisplay.ACTIVITY);
        }
        @Override public <T extends net.minecraft.world.level.block.entity.BlockEntity>
        net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(net.minecraft.world.level.Level world,
                BlockState state,net.minecraft.world.level.block.entity.BlockEntityType<T> type){
            return world instanceof net.minecraft.server.level.ServerLevel?ComputerDisplay::sample:null;
        }
    }
    static class Terminal extends CpuControlBlock {
        Terminal(Properties properties) {
            super(properties.noOcclusion());
            registerDefaultState(net.sprocketgames.mainframe.hardware.wiring.PortGeometry.defaults(defaultBlockState().setValue(
                    net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,net.minecraft.core.Direction.NORTH)));
        }

        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
            net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p->builder.add(p));
        }

        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
            return net.sprocketgames.mainframe.hardware.wiring.PortGeometry.place(defaultBlockState().setValue(
                    net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,context.getHorizontalDirection().getOpposite()),context);
        }
        @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,net.minecraft.world.level.BlockGetter level,
                BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context) {
            return ModelShapes.outline(state);
        }
        @Override protected net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(BlockState state,net.minecraft.world.level.BlockGetter level,
                BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context) {
            return ModelShapes.of(state);
        }
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return CpuPlatform.create(pos, state); }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack item) {
        super.setPlacedBy(level, pos, state, placer, item);
        if (level instanceof net.minecraft.server.level.ServerLevel && level.getBlockEntity(pos) instanceof CpuEntity cpu) {
            cpu.placed(placer instanceof Player ? placer.getUUID() : null);
            if (this instanceof Control && placer != null) cpu.restoreGuide(BoardLayout.COMPACT.ordinal(), placer.getDirection().ordinal());
        }
    }
}
