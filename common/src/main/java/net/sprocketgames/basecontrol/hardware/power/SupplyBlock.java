package net.sprocketgames.basecontrol.hardware.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Part;
import net.sprocketgames.basecontrol.hardware.HardwareBlocks;

public class SupplyBlock extends Block implements EntityBlock {
    final Part role;

    SupplyBlock(Properties properties, Part role) {
        super(properties);
        this.role = role;
        HardwareBlocks.identify(this, role);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NativePowerNode(pos, state);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof net.minecraft.server.level.ServerLevel && level.getBlockEntity(pos) instanceof PowerNode node)
            node.place(placer instanceof ServerPlayer player ? player.getUUID() : null);
    }

    static final class Cooler extends SupplyBlock {
        Cooler(Properties properties) {
            super(properties.noOcclusion(), Part.WATER_COOLER);
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(BlockStateProperties.FACING);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(BlockStateProperties.FACING, context.getClickedFace());
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
            return CoolingFin.shape(state);
        }
    }

    static final class CoolingFin extends Block {
        private static final VoxelShape[] SHAPES = {box(0, 10, 0, 16, 16, 16), box(0, 0, 0, 16, 6, 16),
                box(0, 0, 10, 16, 16, 16), box(0, 0, 0, 16, 16, 6), box(10, 0, 0, 16, 16, 16), box(0, 0, 0, 6, 16, 16)};
        CoolingFin(Properties properties) {
            super(properties.noOcclusion());
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
            HardwareBlocks.identify(this, Part.COOLING_FIN);
        }
        static VoxelShape shape(BlockState state) { return SHAPES[state.getValue(BlockStateProperties.FACING).ordinal()]; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(BlockStateProperties.FACING);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(BlockStateProperties.FACING, context.getClickedFace());
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
            return shape(state);
        }
    }
}
