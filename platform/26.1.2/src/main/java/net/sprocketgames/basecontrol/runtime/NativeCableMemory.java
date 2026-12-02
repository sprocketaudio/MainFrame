package net.sprocketgames.basecontrol.runtime;

import java.nio.ByteBuffer;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

final class NativeCableMemory extends SavedData {
    private PassiveCableCache cache = new PassiveCableCache(this::setDirty);
    private static final Codec<NativeCableMemory> CODEC = Codec.BYTE_BUFFER.xmap(buffer -> {
        var bytes = new byte[buffer.remaining()];
        buffer.slice().get(bytes);
        return new NativeCableMemory(bytes);
    }, data -> ByteBuffer.wrap(data.cache.encode()));
    private static final SavedDataType<NativeCableMemory> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("basecontrol","rigid_routes"),NativeCableMemory::new,CODEC);
    private NativeCableMemory() {}
    private NativeCableMemory(byte[] bytes) { cache = PassiveCableCache.decode(bytes,this::setDirty); }
    static PassiveCableCache at(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE).cache;
    }
}
