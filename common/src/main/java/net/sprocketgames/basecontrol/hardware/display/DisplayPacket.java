package net.sprocketgames.basecontrol.hardware.display;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.sprocketgames.basecontrol.core.HistoryLog;
import java.util.ArrayList;
import java.util.List;

final class DisplayPacket {
    record Watch(BlockPos panel, long token) implements CustomPacketPayload {
        static final Type<Watch> TYPE = DisplayRegistration.type("panel_watch");
        static final StreamCodec<RegistryFriendlyByteBuf,Watch> CODEC = StreamCodec.of(
                (buf,p) -> { buf.writeBlockPos(p.panel); buf.writeLong(p.token); },
                buf -> new Watch(buf.readBlockPos(),buf.readLong()));
        public Type<Watch> type() { return TYPE; }
    }
    record Touch(BlockPos panel,java.util.UUID board,long revision,long profile,boolean fullscreen,double x,double y) implements CustomPacketPayload {
        static final Type<Touch> TYPE=DisplayRegistration.type("panel_touch");
        static final StreamCodec<RegistryFriendlyByteBuf,Touch> CODEC=StreamCodec.of((b,p)->{
            b.writeBlockPos(p.panel);b.writeUUID(p.board);b.writeLong(p.revision);b.writeLong(p.profile);b.writeBoolean(p.fullscreen);b.writeDouble(p.x);b.writeDouble(p.y);
        },b->new Touch(b.readBlockPos(),b.readUUID(),b.readLong(),b.readLong(),b.readBoolean(),b.readDouble(),b.readDouble()));
        public Type<Touch> type(){return TYPE;}
    }
    record Enlarge(BlockPos panel) implements CustomPacketPayload{
        static final Type<Enlarge> TYPE=DisplayRegistration.type("enlarge_panel");
        static final StreamCodec<RegistryFriendlyByteBuf,Enlarge> CODEC=StreamCodec.of((b,p)->b.writeBlockPos(p.panel),b->new Enlarge(b.readBlockPos()));
        public Type<Enlarge> type(){return TYPE;}
    }
    record Reading(BlockPos panel, long token, BlockPos anchor, int width, int height,
                   DisplaySystem.Metric metric, long value, int capacity, boolean available, int input,
                   List<HistoryLog.Point> graph,String dashboard) implements CustomPacketPayload {
        static final Type<Reading> TYPE = DisplayRegistration.type("panel_reading");
        static final StreamCodec<RegistryFriendlyByteBuf,Reading> CODEC = StreamCodec.of((b,p) -> {
            b.writeBlockPos(p.panel); b.writeLong(p.token); b.writeBlockPos(p.anchor); b.writeByte(p.width); b.writeByte(p.height);
            b.writeEnum(p.metric); b.writeLong(p.value); b.writeInt(p.capacity); b.writeBoolean(p.available); b.writeByte(p.input);
            b.writeByte(p.graph.size());
            for (var point : p.graph) { b.writeLong(point.tick()); b.writeLong(point.value()); b.writeBoolean(point.available()); }
            b.writeUtf(p.dashboard,net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.PICTURE_CHARS);
        }, b -> new Reading(b.readBlockPos(),b.readLong(),b.readBlockPos(),b.readUnsignedByte(),b.readUnsignedByte(),
                b.readEnum(DisplaySystem.Metric.class),b.readLong(),b.readInt(),b.readBoolean(),b.readByte(),readGraph(b),b.readUtf(net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.PICTURE_CHARS)));
        private static List<HistoryLog.Point> readGraph(RegistryFriendlyByteBuf buf) {
            int samples = buf.readUnsignedByte();
            if (samples > 32) throw new IllegalArgumentException("Panel sample limit exceeded");
            var points = new ArrayList<HistoryLog.Point>(samples);
            for (int i=0;i<samples;i++) points.add(new HistoryLog.Point(buf.readLong(),buf.readLong(),buf.readBoolean()));
            return List.copyOf(points);
        }
        public Type<Reading> type() { return TYPE; }
    }
}
