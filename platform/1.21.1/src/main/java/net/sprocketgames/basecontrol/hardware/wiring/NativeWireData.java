package net.sprocketgames.basecontrol.hardware.wiring;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

final class NativeWireData extends SavedData {
    private WireMap wires=new WireMap(this::setDirty);
    private NativeWireData() {}
    static WireMap at(ServerLevel level) { return level.getDataStorage().computeIfAbsent(FACTORY,"basecontrol_wiring").wires; }
    private NativeWireData(byte[] bytes) {
        wires=WireMap.load(bytes,this::setDirty);
        setDirty(false);
    }
    private byte[] bytes(){return wires.bytes();}
    private static final SavedData.Factory<NativeWireData> FACTORY = new SavedData.Factory<>(NativeWireData::new,
            (tag,registries)->new NativeWireData(tag.getByteArray("wires")),null);
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries) {
        tag.putByteArray("wires",bytes());return tag;
    }
}
