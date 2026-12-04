package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Choose the patch tail only where a surface cable meets a manufacturing network socket. */
final class MachineCableModel {
    static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    static boolean applies(BlockState state) {
        return CableRoutes.rigidNetwork(state);
    }

    static int sockets(BlockGetter level, BlockPos pos, BlockState cable) {
        int mask = 0;
        for (int i = 0; i < SIDES.length; i++) {
            var side = SIDES[i];
            if (!cable.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) continue;
            var neighbour = level.getBlockState(pos.relative(side));
            if (CableRoutes.machine(neighbour) && CableRoutes.back(neighbour) == side.getOpposite()) mask |= 1 << i;
        }
        return mask;
    }

    static BlockState ordinaryArms(BlockState state, int sockets) {
        for (int i = 0; i < SIDES.length; i++) {
            if ((sockets & (1 << i)) != 0) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(SIDES[i]), false);
        }
        return state;
    }
}
