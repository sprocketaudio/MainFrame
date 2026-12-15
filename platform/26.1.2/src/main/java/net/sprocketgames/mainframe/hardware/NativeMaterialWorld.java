package net.sprocketgames.mainframe.hardware;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.nio.ByteBuffer;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedDataType;

final class NativeMaterialWorld extends SavedData {
    private final MaterialWorldState state=new MaterialWorldState(this::setDirty);
    private NativeMaterialWorld(){}
    private NativeMaterialWorld(byte[] bytes){state.load(bytes);}
    static MaterialWorldState at(ServerLevel world){return world.getServer().overworld().getDataStorage().computeIfAbsent(TYPE).state;}
    private static final Codec<NativeMaterialWorld> CODEC=Codec.BYTE_BUFFER.xmap(buffer->{
        var bytes=new byte[buffer.remaining()];buffer.slice().get(bytes);return new NativeMaterialWorld(bytes);
    },store->ByteBuffer.wrap(store.state.bytes()));
    private static final SavedDataType<NativeMaterialWorld> TYPE=new SavedDataType<>(Identifier.fromNamespaceAndPath("mainframe","material_evolution"),NativeMaterialWorld::new,CODEC);
}
