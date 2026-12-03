package net.sprocketgames.mainframe.hardware;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.sprocketgames.mainframe.terminal.StationPlatform;

record CpuInspectionPacket(BlockPos control, Action action, List<Row> rows) implements CustomPacketPayload {
    enum Action { OPEN, UPDATE, CLOSE }
    enum Tone { SECTION, VALUE, READY, ABSENT, WARNING, ERROR, DETAIL }
    record Row(boolean system, Tone tone, String label, Component value) {}
    static final Type<CpuInspectionPacket> TYPE = StationPlatform.type("cpu_inspection");
    static final StreamCodec<RegistryFriendlyByteBuf,CpuInspectionPacket> CODEC = StreamCodec.of((b,p) -> {
        b.writeBlockPos(p.control);
        b.writeEnum(p.action);
        b.writeVarInt(p.rows.size());
        for (var row : p.rows) {
            b.writeBoolean(row.system);
            b.writeEnum(row.tone);
            b.writeUtf(row.label, 64);
            ComponentSerialization.STREAM_CODEC.encode(b, row.value);
        }
    }, b -> {
        var pos = b.readBlockPos();
        var action = b.readEnum(Action.class);
        int count = b.readVarInt();
        if (count < 0 || count > 64) throw new IllegalArgumentException("Invalid CPU inspection row count");
        var rows = new ArrayList<Row>(count);
        for (int i = 0; i < count; i++) rows.add(new Row(b.readBoolean(), b.readEnum(Tone.class),
                b.readUtf(64), ComponentSerialization.STREAM_CODEC.decode(b)));
        return new CpuInspectionPacket(pos, action, List.copyOf(rows));
    });
    public Type<CpuInspectionPacket> type() { return TYPE; }

    record Close(BlockPos control) implements CustomPacketPayload {
        static final Type<Close> TYPE = StationPlatform.type("close_cpu_inspection");
        static final StreamCodec<RegistryFriendlyByteBuf,Close> CODEC = StreamCodec.of(
                (b,p) -> b.writeBlockPos(p.control), b -> new Close(b.readBlockPos()));
        public Type<Close> type() { return TYPE; }
    }
}
