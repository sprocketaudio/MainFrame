package net.sprocketgames.basecontrol.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public abstract class WallFixture extends Block {
    protected WallFixture(Properties properties) {super(properties);}
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos) {
        var support=pos.relative(state.getValue(BlockStateProperties.FACING).getOpposite());
        if(!level.hasChunkAt(support))return true;
        return !level.getBlockState(support).getCollisionShape(level,support).isEmpty();
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,net.minecraft.world.level.ScheduledTickAccess ticks,BlockPos pos,
            Direction side,BlockPos neighbour,BlockState other,net.minecraft.util.RandomSource random) {
        if(side==state.getValue(BlockStateProperties.FACING).getOpposite() && !canSurvive(state,level,pos))return Blocks.AIR.defaultBlockState();
        return net.sprocketgames.basecontrol.hardware.wiring.PortGeometry.arm(state,side,other);
    }
}
