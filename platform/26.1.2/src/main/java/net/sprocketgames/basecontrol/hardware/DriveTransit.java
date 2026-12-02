package net.sprocketgames.basecontrol.hardware;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.nio.ByteBuffer;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedDataType;

final class DriveTransit extends SavedData {
    private final DriveTransfers transfers=new DriveTransfers(this::setDirty);
    private DriveTransit(){}
    private DriveTransit(byte[] bytes){transfers.load(bytes);}
    static DriveTransfers at(ServerLevel world){return world.getServer().overworld().getDataStorage().computeIfAbsent(TYPE).transfers;}
    private static final Codec<DriveTransit> CODEC=Codec.BYTE_BUFFER.xmap(buffer->{
        var bytes=new byte[buffer.remaining()];buffer.slice().get(bytes);return new DriveTransit(bytes);
    },store->ByteBuffer.wrap(store.transfers.bytes()));
    private static final SavedDataType<DriveTransit> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("basecontrol","drive_transfers"),DriveTransit::new,CODEC);
}
