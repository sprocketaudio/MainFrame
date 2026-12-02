package net.sprocketgames.basecontrol;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;

final class BasicComputerBlock extends DeviceBlock {
    BasicComputerBlock(Properties properties) {
        super(properties, Role.COMPUTER);
    }

    @Override protected EnumProperty<Direction> facingProperty() {
        return BlockStateProperties.HORIZONTAL_FACING;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(facingProperty(), context.getHorizontalDirection().getOpposite());
    }
}
