package net.sprocketgames.mainframe;

import net.minecraft.core.Direction;
import net.sprocketgames.mainframe.hardware.ComputerDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;

final class BasicComputerBlock extends DeviceBlock {
    BasicComputerBlock(Properties properties) {
        super(properties.noOcclusion(), Role.COMPUTER);
    }

    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> builder){
        super.createBlockStateDefinition(builder);
        builder.add(ComputerDisplay.ACTIVITY);
    }

    @Override protected EnumProperty<Direction> facingProperty() {
        return BlockStateProperties.HORIZONTAL_FACING;
    }

    @Override public <T extends net.minecraft.world.level.block.entity.BlockEntity>
    net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(net.minecraft.world.level.Level world,
            BlockState state,net.minecraft.world.level.block.entity.BlockEntityType<T> type){
        return world instanceof net.minecraft.server.level.ServerLevel?ComputerDisplay::sample:null;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return net.sprocketgames.mainframe.hardware.wiring.PortGeometry.place(defaultBlockState().setValue(facingProperty(),
                context.getHorizontalDirection().getOpposite()),context);
    }
}
