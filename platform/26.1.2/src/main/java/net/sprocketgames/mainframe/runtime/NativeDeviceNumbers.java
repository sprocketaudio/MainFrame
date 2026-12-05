package net.sprocketgames.mainframe.runtime;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Persistent placement counters, shared by all dimensions in this world. */
public final class NativeDeviceNumbers extends SavedData {
    private static final Codec<NativeDeviceNumbers> CODEC = Codec.unboundedMap(Codec.STRING, Codec.INT)
            .xmap(NativeDeviceNumbers::new, data -> data.counts);
    private static final SavedDataType<NativeDeviceNumbers> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("mainframe", "device_numbers"), NativeDeviceNumbers::new, CODEC);
    private final Map<String, Integer> counts;

    private NativeDeviceNumbers() { this(Map.of()); }
    private NativeDeviceNumbers(Map<String, Integer> counts) { this.counts = new HashMap<>(counts); }

    public static int next(ServerLevel world, String kind) {
        var data = world.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
        int number = Math.incrementExact(data.counts.getOrDefault(kind, 0));
        data.counts.put(kind, number);
        data.setDirty();
        return number;
    }
}
