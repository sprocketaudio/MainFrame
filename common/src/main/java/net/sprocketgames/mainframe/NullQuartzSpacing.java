package net.sprocketgames.mainframe;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;

final class NullQuartzSpacing extends PlacementFilter {
    static final MapCodec<NullQuartzSpacing> CODEC = MapCodec.unit(NullQuartzSpacing::new);
    private static final int NEIGHBOUR_RADIUS = 12;

    @Override public PlacementModifierType<?> type() {
        return Geology.NULL_QUARTZ_SPACING.get();
    }

    @Override protected boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos origin) {
        return isCandidate(context.getLevel().getSeed(), origin.getX() >> 4, origin.getZ() >> 4);
    }

    static boolean isCandidate(long worldSeed, int chunkX, int chunkZ) {
        long ownPriority = priority(worldSeed, chunkX, chunkZ);
        // The local minimum is independent of chunk generation order and terrain availability.
        for (int dx = -NEIGHBOUR_RADIUS; dx <= NEIGHBOUR_RADIUS; dx++) {
            for (int dz = -NEIGHBOUR_RADIUS; dz <= NEIGHBOUR_RADIUS; dz++) {
                if (priority(worldSeed, chunkX + dx, chunkZ + dz) < ownPriority) return false;
            }
        }
        return true;
    }

    private static long priority(long worldSeed, int chunkX, int chunkZ) {
        long coordinates = ((long) chunkX << 32) | Integer.toUnsignedLong(chunkZ);
        long value = worldSeed ^ coordinates ^ 0x4bb4c74e3d8f43a9L;
        // SplitMix64's finalizer gives unique priorities for distinct chunk coordinates.
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }
}
