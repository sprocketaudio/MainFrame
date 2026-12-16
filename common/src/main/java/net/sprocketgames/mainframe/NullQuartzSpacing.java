package net.sprocketgames.mainframe;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;

final class NullQuartzSpacing extends PlacementFilter {
    static final MapCodec<NullQuartzSpacing> CODEC = MapCodec.unit(NullQuartzSpacing::new);
    private static final int REGION_SIZE = 4;
    private static final int MARGIN = 1;
    private static final int SPAN = REGION_SIZE - 2 * MARGIN;

    @Override public PlacementModifierType<?> type() {
        return Geology.NULL_QUARTZ_SPACING.get();
    }

    @Override protected boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos origin) {
        return isCandidate(context.getLevel().getSeed(), origin.getX() >> 4, origin.getZ() >> 4);
    }

    static boolean isCandidate(long worldSeed, int chunkX, int chunkZ) {
        // Choose one chunk per region, leaving a gap between neighbouring regions' candidates.
        int regionX = Math.floorDiv(chunkX, REGION_SIZE);
        int regionZ = Math.floorDiv(chunkZ, REGION_SIZE);
        int slot = Math.floorMod(regionHash(worldSeed, regionX, regionZ), SPAN * SPAN);
        return Math.floorMod(chunkX, REGION_SIZE) == MARGIN + slot % SPAN
                && Math.floorMod(chunkZ, REGION_SIZE) == MARGIN + slot / SPAN;
    }

    private static long regionHash(long worldSeed, int regionX, int regionZ) {
        long coordinates = ((long) regionX << 32) | Integer.toUnsignedLong(regionZ);
        long value = worldSeed ^ coordinates ^ 0x4bb4c74e3d8f43a9L;
        // SplitMix64 finalizer
        value = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        value = (value ^ (value >>> 27)) * 0x94d049bb133111ebL;
        return value ^ (value >>> 31);
    }
}
