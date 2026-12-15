package net.sprocketgames.mainframe.runtime;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.sprocketgames.mainframe.hardware.wiring.CableRoutes;
import net.sprocketgames.mainframe.hardware.wiring.PhysicalChanges;

/** Records only passive material beside known rigid runs. Devices always require a loaded chunk. */
final class PassiveCableCache {
    static final byte UNKNOWN = 0, EMPTY = 1, COPPER = 2, FIBRE = 3;
    private static final int MAX_CELLS = 262144, MAX_PER_CHUNK = 4096;
    private static final Direction[] SIDES = Direction.values();
    // Save callbacks can still arrive during teardown. SavedData owns the cache, not the level index.
    private static final Map<ServerLevel,PassiveCableCache> ACTIVE = new java.util.WeakHashMap<>();
    private final LinkedHashMap<Long,Map<Long,Byte>> chunks = new LinkedHashMap<>(64,0.75f,true);
    private final Runnable dirty;
    private int cells;

    PassiveCableCache(Runnable dirty) { this.dirty = dirty; }

    static void install() {
        PhysicalChanges.listen((level,pos,state) -> {
            var cache = ACTIVE.get(level);
            if (cache != null) cache.changed(pos,state);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) ACTIVE.remove(level);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> ACTIVE.clear());
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level && level.getServer().isSameThread())
                at(level).capture(event.getChunk());
        });
        NeoForge.EVENT_BUS.addListener((ChunkDataEvent.Save event) -> {
            if (event.getLevel() instanceof ServerLevel level && level.getServer().isSameThread())
                at(level).capture(event.getChunk());
        });
    }
    static PassiveCableCache at(ServerLevel level) {
        return ACTIVE.computeIfAbsent(level,NativeCableMemory::at);
    }

    private static long chunkKey(int x, int z) { return (long) z << 32 | Integer.toUnsignedLong(x); }
    private static long chunkKey(BlockPos p) { return chunkKey(p.getX() >> 4,p.getZ() >> 4); }

    static byte material(BlockState state) {
        if (CableRoutes.fibre(state)) return FIBRE;
        var block = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (block.getPath().equals("network_cable") && block.getNamespace().equals("mainframe")) return COPPER;
        return AdvancedNetwork.classify(state) == WiredNetwork.Node.EMPTY ? EMPTY : UNKNOWN;
    }

    synchronized void rememberWire(BlockPos wire) {
        track(wire, UNKNOWN);
        for (var side : SIDES) track(wire.relative(side), UNKNOWN);
    }

    private void track(BlockPos pos, byte value) {
        long chunk = chunkKey(pos);
        var entries = chunks.computeIfAbsent(chunk, ignored -> new HashMap<>());
        if (entries.size() >= MAX_PER_CHUNK || entries.putIfAbsent(pos.asLong(), value) != null) return;
        cells++;
        if (cells > MAX_CELLS) {
            cells -= chunks.pollFirstEntry().getValue().size();
            dirty.run();
        }
    }

    synchronized byte known(BlockPos pos) {
        var entries = chunks.get(chunkKey(pos));
        return entries == null ? UNKNOWN : entries.getOrDefault(pos.asLong(), UNKNOWN);
    }

    private synchronized void changed(BlockPos pos,BlockState state) {
        var entries = chunks.get(chunkKey(pos));
        if (entries == null) return;
        var old = entries.get(pos.asLong());
        if (old == null) return;
        byte current = material(state);
        if (old != current) {
            entries.put(pos.asLong(),current);
            dirty.run();
        }
    }

    private synchronized void capture(ChunkAccess chunk) {
        var origin = chunk.getPos();
        var entries = chunks.get(chunkKey(origin.getMinBlockX() >> 4,origin.getMinBlockZ() >> 4));
        if (entries == null) return;
        boolean changed = false;
        for (var entry : entries.entrySet()) {
            byte actual = material(chunk.getBlockState(BlockPos.of(entry.getKey())));
            if (entry.getValue() != actual) { entry.setValue(actual); changed = true; }
        }
        if (changed) dirty.run();
    }

    synchronized byte[] encode() {
        var data = ByteBuffer.allocate(4 + 9 * cells).putInt(1);
        for (var entries : chunks.values()) for (var entry : entries.entrySet())
            data.putLong(entry.getKey()).put(entry.getValue());
        return data.array();
    }

    static PassiveCableCache decode(byte[] bytes, Runnable dirty) {
        var cache = new PassiveCableCache(dirty);
        if (bytes.length < 4 || (bytes.length-4)%9 != 0 || (bytes.length-4)/9 > MAX_CELLS) return cache;
        var data = ByteBuffer.wrap(bytes);
        if (data.getInt() != 1) return cache;
        while (data.hasRemaining()) {
            var pos = BlockPos.of(data.getLong());
            byte value = data.get();
            if (value >= UNKNOWN && value <= FIBRE) cache.track(pos,value);
        }
        return cache;
    }
}
