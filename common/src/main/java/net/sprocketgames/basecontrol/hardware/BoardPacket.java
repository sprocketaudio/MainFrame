package net.sprocketgames.basecontrol.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.sprocketgames.basecontrol.terminal.StationPlatform;

public record BoardPacket(Action action, BlockPos anchor, BlockPos end, int layout, int stage,int orientation) implements CustomPacketPayload {
    public BoardPacket(Action action,BlockPos anchor,BlockPos end,int layout,int stage){this(action,anchor,end,layout,stage,0);}
    public enum Action { OPEN, GUIDE, FOOTPRINT, APPLY, PREVIEW, CONFIRM, HIDE }
    static final Type<BoardPacket> TYPE=StationPlatform.type("construction");
    static final StreamCodec<RegistryFriendlyByteBuf,BoardPacket> CODEC=StreamCodec.of((b,p)->{
        b.writeEnum(p.action); b.writeBlockPos(p.anchor); b.writeBlockPos(p.end);
        b.writeByte(p.layout); b.writeByte(p.stage);b.writeByte(p.orientation);
    },b->new BoardPacket(b.readEnum(Action.class),b.readBlockPos(),b.readBlockPos(),b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte()));
    public Type<BoardPacket> type(){return TYPE;}
}
