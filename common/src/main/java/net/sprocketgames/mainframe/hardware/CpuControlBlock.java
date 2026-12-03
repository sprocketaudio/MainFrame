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
    static final class Terminal extends CpuControlBlock {
        Terminal(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,
                    net.minecraft.core.Direction.NORTH));
        }

        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
        }

        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
            return defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,
                    context.getHorizontalDirection().getOpposite());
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
