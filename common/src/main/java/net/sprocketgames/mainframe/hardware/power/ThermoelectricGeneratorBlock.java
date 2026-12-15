package net.sprocketgames.mainframe.hardware.power;

import net.sprocketgames.mainframe.hardware.ModelShapes;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

final class ThermoelectricGeneratorBlock extends Block implements net.minecraft.world.level.block.EntityBlock,
        net.sprocketgames.mainframe.hardware.MachineMenu {
    ThermoelectricGeneratorBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH)
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT,false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING,net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    static Direction[] coolingFaces(Direction front){
        return new Direction[]{Direction.UP,front.getClockWise(),front.getCounterClockWise()};
    }

    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,
            net.minecraft.world.level.BlockGetter level,net.minecraft.core.BlockPos pos,
            net.minecraft.world.phys.shapes.CollisionContext context){
        return ModelShapes.of(state);
    }

    @Override public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(net.minecraft.core.BlockPos pos,BlockState state){
        return new NativeGenerator(pos,state);
    }

    @Override public void openMachineMenu(BlockState state,net.minecraft.server.level.ServerLevel level,
            net.minecraft.core.BlockPos pos,net.minecraft.server.level.ServerPlayer player){
        if(level.getBlockEntity(pos) instanceof GeneratorNode node)GeneratorWindow.open(level,player,node);
    }
}
