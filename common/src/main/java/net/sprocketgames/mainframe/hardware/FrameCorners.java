package net.sprocketgames.mainframe.hardware;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.hardware.power.SupplyBlock;

/** Inside turns in the two-pixel perimeter rails, evaluated when a section mesh is built. */
public final class FrameCorners {
    private record Turn(int corner, Direction first, Direction second) {}
    private static final List<List<Turn>> TURNS = turnsByMask();

    private FrameCorners() {}

    private static List<List<Turn>> turnsByMask() {
        var masks = new ArrayList<List<Turn>>(64);
        for (int mask = 0; mask < 64; mask++) {
            var turns = new ArrayList<Turn>();
            for (int corner = 0; corner < 8; corner++) {
                Direction x = (corner & 1) == 0 ? Direction.WEST : Direction.EAST;
                Direction y = (corner & 2) == 0 ? Direction.DOWN : Direction.UP;
                Direction z = (corner & 4) == 0 ? Direction.NORTH : Direction.SOUTH;
                int edges = mask & (bit(x) | bit(y) | bit(z));
                if (Integer.bitCount(edges) == 2)
                    turns.add(new Turn(corner, (edges & bit(x)) != 0 ? x : y, (edges & bit(z)) != 0 ? z : y));
            }
            masks.add(List.copyOf(turns));
        }
        return List.copyOf(masks);
    }

    private static int bit(Direction side) { return 1 << side.ordinal(); }

    private static int joins(BlockState state) {
        if (state.hasProperty(HardwarePanels.JOINS)) return Math.max(0, state.getValue(HardwarePanels.JOINS) - 1);
        return state.getBlock() instanceof SupplyBlock.Input ? SupplyBlock.Input.joinedSides(state) : 0;
    }

    public static boolean possible(BlockState state) { return !TURNS.get(joins(state)).isEmpty(); }

    public static int visible(BlockGetter world, BlockPos pos, BlockState state) {
        int corners = 0;
        for (Turn turn : TURNS.get(joins(state))) {
            // Both arms must terminate here. On a full panel the arms join across the diagonal.
            if ((joins(world.getBlockState(pos.relative(turn.first))) & bit(turn.second)) == 0
                    && (joins(world.getBlockState(pos.relative(turn.second))) & bit(turn.first)) == 0)
                corners |= 1 << turn.corner;
        }
        return corners;
    }
}
