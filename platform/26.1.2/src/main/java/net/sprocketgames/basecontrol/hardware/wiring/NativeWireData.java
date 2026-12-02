package net.sprocketgames.basecontrol.hardware.wiring;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import com.mojang.serialization.Codec;
import java.nio.ByteBuffer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedDataType;

final class NativeWireData extends SavedData {
    private WireMap wires=new WireMap(this::setDirty);
    private NativeWireData() {}
    static WireMap at(ServerLevel level) { return level.getDataStorage().computeIfAbsent(TYPE).wires; }
    private NativeWireData(byte[] bytes) {
        wires=WireMap.load(bytes,this::setDirty);
        setDirty(false);
    }
    private byte[] bytes(){return wires.bytes();}
    private static final Codec<NativeWireData> CODEC=Codec.BYTE_BUFFER.xmap(buffer->{
        var bytes=new byte[buffer.remaining()];buffer.slice().get(bytes);return new NativeWireData(bytes);
    },data->ByteBuffer.wrap(data.bytes()));
    private static final SavedDataType<NativeWireData> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("basecontrol","wiring"),NativeWireData::new,CODEC);
}
