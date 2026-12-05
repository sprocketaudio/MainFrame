package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

record DisconnectCable(BlockPos block,int socket) implements CustomPacketPayload {
    static final int REAR=WireMap.Port.COUNT;
    static final Type<DisconnectCable> TYPE=WireRegistration.type("disconnect_cable");
    static final StreamCodec<RegistryFriendlyByteBuf,DisconnectCable> CODEC=StreamCodec.of(
            (buf,packet)->{buf.writeBlockPos(packet.block());buf.writeByte(packet.socket());},
            buf->new DisconnectCable(buf.readBlockPos(),buf.readUnsignedByte()));

    @Override public Type<DisconnectCable> type(){return TYPE;}
}
