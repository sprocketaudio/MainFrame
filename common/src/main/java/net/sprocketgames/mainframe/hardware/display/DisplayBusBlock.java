package net.sprocketgames.mainframe.hardware.display;

import net.sprocketgames.mainframe.hardware.ModelShapes;
import net.sprocketgames.mainframe.hardware.FloorPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

class DisplayBusBlock extends net.sprocketgames.mainframe.hardware.wiring.WallFixture {
    DisplayBusBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(net.sprocketgames.mainframe.hardware.wiring.PortGeometry.defaults(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH)));
    }
    static VoxelShape[] slabs(int depth) {
        int back = 16 - depth;
        return new VoxelShape[]{box(0,back,0,16,16,16),box(0,0,0,16,depth,16),
                box(0,0,back,16,16,16),box(0,0,0,16,16,depth),box(back,0,0,16,16,16),box(0,0,0,depth,16,16)};
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(BlockStateProperties.FACING);
            net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p->b.add(p)); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return net.sprocketgames.mainframe.hardware.wiring.PortGeometry.place(defaultBlockState().setValue(BlockStateProperties.FACING,FloorPlacement.mounted(ctx)),ctx);
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter world, BlockPos p, CollisionContext c) {
        return ModelShapes.of(s);
    }
}
