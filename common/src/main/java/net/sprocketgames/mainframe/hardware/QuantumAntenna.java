package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

class QuantumAntenna extends AntennaElement implements EntityBlock {
    QuantumAntenna(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT,false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.LIT);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Crystal(pos,state); }

    static final class Crystal extends BlockEntity {
        Crystal(BlockPos pos, BlockState state) { super(CpuPlatform.CRYSTALS.get(),pos,state); }
    }
}
