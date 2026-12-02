package net.sprocketgames.basecontrol.runtime;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/** Looks up only materialized chunks on the active server thread. */
public final class LoadedWorld {
    private LoadedWorld() {}

    public static boolean active(ServerLevel level) {
        return level.getServer().isSameThread() && level.getServer().isRunning();
    }

    public static LevelChunk chunk(ServerLevel level, BlockPos pos) {
        if (!active(level) || !level.hasChunkAt(pos)) return null;
        return level.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4);
    }

    public static BlockEntity blockEntity(ServerLevel level, BlockPos pos) {
        var chunk = chunk(level,pos);
        return chunk == null ? null : chunk.getBlockEntity(pos);
    }
    public static boolean loaded(ServerLevel level, BlockPos pos) { return chunk(level,pos) != null; }
}
