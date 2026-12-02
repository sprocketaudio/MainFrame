package net.sprocketgames.basecontrol.hardware.display;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class DisplayPanelBlock extends DisplayBusBlock implements EntityBlock {
    private static final VoxelShape[] SHAPES = slabs(3);
    DisplayPanelBlock(Properties properties) { super(properties); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new NativePanel(pos,state); }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level,pos,state,by,stack);
        if (level instanceof net.minecraft.server.level.ServerLevel && level.getBlockEntity(pos) instanceof PanelEntity panel) {
            panel.owner=by instanceof ServerPlayer player?player.getUUID():null;
            panel.setChanged();
        }
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter world, BlockPos p, CollisionContext c) {
        return SHAPES[s.getValue(BlockStateProperties.FACING).ordinal()];
    }
    static Direction horizontal(Direction face) {
        return switch (face) { case NORTH -> Direction.WEST; case EAST -> Direction.NORTH;
            case WEST -> Direction.SOUTH; default -> Direction.EAST; };
    }
    static Direction vertical(Direction face) {
        return switch (face) { case UP -> Direction.NORTH; case DOWN -> Direction.SOUTH; default -> Direction.UP; };
    }
}
