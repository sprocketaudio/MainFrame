package net.sprocketgames.basecontrol.terminal;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client edits carry a server-issued session and expected configuration revision. */
public final class StationPacket {
    static final int VIEW_CHARS=300_000;
    public enum Action { REFRESH, SELECT, NEW, SAVE, TOGGLE, RENAME, DEVICES, PROGRAMS, EXPORT, IMPORT, CLOSE,
        HISTORY_SELECT, HISTORY_RECORD, PANEL, POLL, LOCATE, PORT_SELECT, PORT_EDIT, FOLDER, DELETE, SAVE_ENABLE, RESTORE, INSPECT, DIRECTORY, LOG_PAUSE, LOG_RETENTION, ARCHIVE_NEXT, ARCHIVE_SELECT, ARCHIVE_FIRST, BOARD_SELECT, BOARD_SAVE, BOARD_DELETE, DISPLAY_ASSIGN, BOARD_CONTROL, CHART_SELECT, CHART_SAVE, CHART_DELETE, CHART_RANGE, ARCHIVE_CLEAR, PROCESS_GROUP, DISPLAY_SETTINGS, DISPLAY_LOCATE, DISPLAY_SELECT, CHART_DETAILS, LOG_LIST, DISPLAY_PAGE }
    public record Edit(UUID session, long revision, Action action, UUID target, int page, String text, byte[] program, int views)
            implements CustomPacketPayload {
        public static final Type<Edit> ID = StationPlatform.type("station_edit");
        public static final StreamCodec<RegistryFriendlyByteBuf,Edit> CODEC = StreamCodec.of((buf,p) -> {
            buf.writeUUID(p.session); buf.writeLong(p.revision); buf.writeEnum(p.action);
            buf.writeUUID(p.target); buf.writeVarInt(p.page); buf.writeUtf(p.text,128); buf.writeByteArray(p.program); buf.writeVarInt(p.views);
        },buf -> new Edit(buf.readUUID(),buf.readLong(),buf.readEnum(Action.class),buf.readUUID(),
                buf.readVarInt(),buf.readUtf(128),buf.readByteArray(32000),buf.readVarInt()));
        @Override public Type<Edit> type() { return ID; }
    }
    public record Marker(boolean visible,String dimension,long position,int width,int height) implements CustomPacketPayload {
        public static final Type<Marker> ID=StationPlatform.type("device_marker");
        public static final StreamCodec<RegistryFriendlyByteBuf,Marker> CODEC=StreamCodec.of(
                (buf,p)->{buf.writeBoolean(p.visible());buf.writeUtf(p.dimension(),256);buf.writeLong(p.position());buf.writeByte(p.width());buf.writeByte(p.height());},
                buf->new Marker(buf.readBoolean(),buf.readUtf(256),buf.readLong(),buf.readUnsignedByte(),buf.readUnsignedByte()));
        @Override public Type<Marker> type(){return ID;}
    }
    public record View(String json) implements CustomPacketPayload {
        public static final Type<View> ID = StationPlatform.type("station_view");
        public static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC =
                StreamCodec.of((b,p) -> b.writeUtf(p.json,VIEW_CHARS),b -> new View(b.readUtf(VIEW_CHARS)));
        @Override public Type<View> type() { return ID; }
    }
    static final UUID EMPTY = new UUID(0,0);
    private StationPacket() {}
}
