package net.sprocketgames.basecontrol.runtime;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class NativeCableMemory extends SavedData {
    private PassiveCableCache cache = new PassiveCableCache(this::setDirty);
    private static final Factory<NativeCableMemory> FACTORY = new Factory<>(NativeCableMemory::new,
            (tag, registries) -> new NativeCableMemory(tag.getByteArray("routes")), null);
    private NativeCableMemory() {}
    private NativeCableMemory(byte[] bytes) { cache = PassiveCableCache.decode(bytes,this::setDirty); }
    static PassiveCableCache at(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY,"basecontrol_rigid_routes").cache;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putByteArray("routes",cache.encode());
        return tag;
    }
}
