package net.sprocketgames.mainframe.cartography;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.sprocketgames.mainframe.terminal.StationPlatform;

record MapPacket(String op, String target, int x,int y,int z,byte[] bytes) implements CustomPacketPayload {
    static final int MAX_OUTLINES=128;
    static final Type<MapPacket> REQUEST=StationPlatform.type("map_query"),DATA=StationPlatform.type("map_page");
    static final StreamCodec<RegistryFriendlyByteBuf,MapPacket> ASK=codec(0),SEND=codec(524288);
    private static StreamCodec<RegistryFriendlyByteBuf,MapPacket> codec(int max){
        return StreamCodec.of((b,p)->{
            b.writeUtf(p.op,24);b.writeUtf(p.target,256);
            b.writeInt(p.x);b.writeInt(p.y);b.writeInt(p.z);b.writeByteArray(p.bytes);
        },b->new MapPacket(b.readUtf(24),b.readUtf(256),b.readInt(),b.readInt(),b.readInt(),b.readByteArray(max)));
    }
    MapPacket(String op,String target,Atlas.Point p){this(op,target,p.x(),p.y(),p.z(),new byte[0]);}
    Atlas.Point point(){return new Atlas.Point(x,y,z);}
    @Override public Type<MapPacket> type(){return op.startsWith("#")?DATA:REQUEST;}
}
