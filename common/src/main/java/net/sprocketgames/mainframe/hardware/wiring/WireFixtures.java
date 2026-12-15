package net.sprocketgames.mainframe.hardware.wiring;

import net.sprocketgames.mainframe.hardware.ModelShapes;
import net.sprocketgames.mainframe.hardware.FloorPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class WireFixtures {
    private WireFixtures() {}
    static final class Mounted extends WallFixture {
        Mounted(Properties p) {
            super(p.noOcclusion());
            registerDefaultState(PortGeometry.defaults(defaultBlockState().setValue(BlockStateProperties.FACING,Direction.NORTH)));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(BlockStateProperties.FACING);
            net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p->b.add(p)); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return PortGeometry.place(defaultBlockState().setValue(BlockStateProperties.FACING,FloorPlacement.mounted(ctx)),ctx);
        }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter world, BlockPos pos, CollisionContext c) {
            return ModelShapes.of(s);
        }
    }
}
