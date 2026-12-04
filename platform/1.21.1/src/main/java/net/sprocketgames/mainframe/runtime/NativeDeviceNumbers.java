package net.sprocketgames.mainframe.runtime;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Persistent placement counters, shared by all dimensions in this world. */
public final class NativeDeviceNumbers extends SavedData {
    private static final Factory<NativeDeviceNumbers> FACTORY = new Factory<>(NativeDeviceNumbers::new,
            (tag, registries) -> new NativeDeviceNumbers(tag.getCompound("counts")), null);
    private final CompoundTag counts;

    private NativeDeviceNumbers() { this(new CompoundTag()); }
    private NativeDeviceNumbers(CompoundTag counts) { this.counts = counts; }

    public static int next(ServerLevel world, String kind) {
        var data = world.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "mainframe_device_numbers");
        int number = Math.incrementExact(data.counts.getInt(kind));
        data.counts.putInt(kind, number);
        data.setDirty();
        return number;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("counts", counts.copy());
        return tag;
    }
}
