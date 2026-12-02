package net.sprocketgames.basecontrol.hardware;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

final class DriveTransit extends SavedData {
    private final DriveTransfers transfers=new DriveTransfers(this::setDirty);
    private DriveTransit(){}
    private DriveTransit(byte[] bytes){transfers.load(bytes);}
    static DriveTransfers at(ServerLevel world){return world.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY,"basecontrol_drive_transfers").transfers;}
    private static final SavedData.Factory<DriveTransit> FACTORY=new SavedData.Factory<>(DriveTransit::new,
            (tag,lookup)->new DriveTransit(tag.getByteArray("transfers")),null);
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup){tag.putByteArray("transfers",transfers.bytes());return tag;}
}
