package net.sprocketgames.mainframe.terminal;

import java.util.UUID;
import net.sprocketgames.mainframe.hardware.AssemblyLocation.Box;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import java.util.ArrayList;
import java.util.List;
import net.sprocketgames.mainframe.manufacturing.MachineInventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/** Client edits carry a server-issued session and expected configuration revision. */
public final class StationPacket {
    static final int VIEW_CHARS=300_000;
    public enum Action { REFRESH, SELECT, NEW, SAVE, TOGGLE, RENAME, DEVICES, PROGRAMS, EXPORT, IMPORT, CLOSE,
        HISTORY_SELECT, HISTORY_RECORD, PANEL, POLL, LOCATE, PORT_SELECT, PORT_EDIT, FOLDER, DELETE, SAVE_ENABLE, RESTORE, INSPECT, DIRECTORY, LOG_PAUSE, LOG_RETENTION, ARCHIVE_NEXT, ARCHIVE_SELECT, ARCHIVE_FIRST, BOARD_SELECT, BOARD_SAVE, BOARD_DELETE, DISPLAY_ASSIGN, BOARD_CONTROL, CHART_SELECT, CHART_SAVE, CHART_DELETE, CHART_RANGE, ARCHIVE_CLEAR, PROCESS_GROUP, DISPLAY_SETTINGS, DISPLAY_LOCATE, DISPLAY_SELECT, CHART_DETAILS, LOG_LIST, DISPLAY_PAGE, PRODUCTION, PRODUCTION_LIVE, ASSEMBLY_LOCATE, ASSEMBLY_RENAME, SAVE_CONFIGURATION, RESTORE_CONFIGURATION, LOG_CREATE, LOGGER_OPEN, BRIDGE_CONFIG, PORT_RENAME, DETECTION_RANGE, CONFIGURE_DEVICE, NOTIFICATIONS_SYNC, NOTIFICATION_READ, NOTIFICATIONS_READ_ALL, MIGRATION_REPORT, NOTIFICATIONS_CLEAR, RECIPE_TARGETS, HARDWARE_ACCESS }
    public record Edit(UUID session, long revision, Action action, UUID target, int page, String text, byte[] program, int views, int windowRequest)
            implements CustomPacketPayload {
        public Edit(UUID session,long revision,Action action,UUID target,int page,String text,byte[] program,int views) {
            this(session,revision,action,target,page,text,program,views,0);
        }
        public static final Type<Edit> ID = StationPlatform.type("station_edit");
        public static final StreamCodec<RegistryFriendlyByteBuf,Edit> CODEC = StreamCodec.of((buf,p) -> {
            buf.writeUUID(p.session); buf.writeLong(p.revision); buf.writeEnum(p.action);
            buf.writeUUID(p.target); buf.writeVarInt(p.page); buf.writeUtf(p.text,128); buf.writeByteArray(p.program); buf.writeVarInt(p.views); buf.writeVarInt(p.windowRequest);
        },buf -> new Edit(buf.readUUID(),buf.readLong(),buf.readEnum(Action.class),buf.readUUID(),
                buf.readVarInt(),buf.readUtf(128),buf.readByteArray(32000),buf.readVarInt(),buf.readVarInt()));
        @Override public Type<Edit> type() { return ID; }
    }
    public record Marker(boolean visible,String dimension,long position,int width,int height,List<Box> boxes) implements CustomPacketPayload {
        public Marker(boolean visible,String dimension,long position,int width,int height){this(visible,dimension,position,width,height,List.of());}
        public static final Type<Marker> ID=StationPlatform.type("device_marker");
        public static final StreamCodec<RegistryFriendlyByteBuf,Marker> CODEC=StreamCodec.of(
                (buf,p)->{buf.writeBoolean(p.visible());buf.writeUtf(p.dimension(),256);buf.writeLong(p.position());buf.writeByte(p.width());buf.writeByte(p.height());
                    buf.writeCollection(p.boxes(),(b,box)->{b.writeLong(box.min());b.writeLong(box.max());});},
                buf->new Marker(buf.readBoolean(),buf.readUtf(256),buf.readLong(),buf.readUnsignedByte(),buf.readUnsignedByte(),
                        buf.readList(b->new Box(b.readLong(),b.readLong()))));
        @Override public Type<Marker> type(){return ID;}
    }
    public record View(String json, int windowRequest) implements CustomPacketPayload {
        public View(String json){this(json,0);}
        public static final Type<View> ID = StationPlatform.type("station_view");
        public static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC =
                StreamCodec.of((b,p) -> {b.writeUtf(p.json,VIEW_CHARS);b.writeVarInt(p.windowRequest);},
                        b -> new View(b.readUtf(VIEW_CHARS),b.readVarInt()));
        @Override public Type<View> type() { return ID; }
    }
    public record Work(String row,long paid,long goal,long completed,boolean working){}
    public record MachineWork(UUID session,UUID machine,List<Work> rows) implements CustomPacketPayload {
        public static final Type<MachineWork> ID=StationPlatform.type("station_machine_work");
        public static final StreamCodec<RegistryFriendlyByteBuf,MachineWork> CODEC=StreamCodec.of(
                (b,p)->{
                    b.writeUUID(p.session);b.writeUUID(p.machine);b.writeVarInt(p.rows.size());
                    for(var row:p.rows){
                        b.writeUtf(row.row,2048);b.writeVarLong(row.paid);b.writeVarLong(row.goal);
                        b.writeVarLong(row.completed);b.writeBoolean(row.working);
                    }
                },
                b->{
                    UUID session=b.readUUID(),machine=b.readUUID();
                    int count=b.readVarInt();
                    if(count<0 || count>16)throw new io.netty.handler.codec.DecoderException("Invalid machine work count");
                    var rows=new java.util.ArrayList<Work>(count);
                    for(int i=0;i<count;i++)rows.add(new Work(b.readUtf(2048),b.readVarLong(),b.readVarLong(),b.readVarLong(),b.readBoolean()));
                    return new MachineWork(session,machine,List.copyOf(rows));
                });
        @Override public Type<MachineWork> type(){return ID;}
    }
    public record Production(UUID session,String json) implements CustomPacketPayload {
        public static final Type<Production> ID=StationPlatform.type("station_production");
        public static final StreamCodec<RegistryFriendlyByteBuf,Production> CODEC=StreamCodec.of(
                (b,p)->{b.writeUUID(p.session);b.writeUtf(p.json,VIEW_CHARS);},
                b->new Production(b.readUUID(),b.readUtf(VIEW_CHARS)));
        @Override public Type<Production> type(){return ID;}
    }
    record Migration(UUID session,long notice,int start,boolean done,String json) implements CustomPacketPayload {
        static final int PAGE=16;
        static final Type<Migration> ID=StationPlatform.type("migration_report");
        static final StreamCodec<RegistryFriendlyByteBuf,Migration> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeLong(p.notice);b.writeVarInt(p.start);b.writeBoolean(p.done);b.writeUtf(p.json,32767);
        },b->new Migration(b.readUUID(),b.readLong(),b.readVarInt(),b.readBoolean(),b.readUtf(32767)));
        @Override public Type<Migration> type(){return ID;}
    }
    static final int FLOPPY_VIEW=1<<18;
    static final int LOGGER_VIEW=1<<19;
    static final int HELP_STORAGE_VIEW=1<<20;
    static final int INBOX_VIEW=1<<22;
    static final int AUTOMATION_VIEW=1<<21;
    record LoggerSource(UUID id,String name,List<Input> inputs) {}
    record LoggerSources(UUID session,boolean reset,boolean done,List<LoggerSource> sources) implements CustomPacketPayload {
        static final int BATCH=64;
        static final Type<LoggerSources> ID=StationPlatform.type("logger_sources");
        static final StreamCodec<RegistryFriendlyByteBuf,LoggerSources> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeBoolean(p.reset);b.writeBoolean(p.done);
            b.writeVarInt(p.sources.size());
            for(var source:p.sources){
                b.writeUUID(source.id);b.writeUtf(source.name,256);
                b.writeCollection(source.inputs,(buf,input)->buf.writeEnum(input));
            }
        },b->{
            var session=b.readUUID();boolean reset=b.readBoolean(),done=b.readBoolean();
            int count=b.readVarInt();
            if(count<0 || count>BATCH)throw new IllegalArgumentException("Too many logger sources");
            var sources=new ArrayList<LoggerSource>(count);
            for(int i=0;i<count;i++){
                UUID id=b.readUUID();String name=b.readUtf(256);
                int size=b.readVarInt();
                if(size<0 || size>Input.values().length)throw new IllegalArgumentException("Invalid logger measurements");
                var inputs=new ArrayList<Input>(size);
                for(int j=0;j<size;j++)inputs.add(b.readEnum(Input.class));
                sources.add(new LoggerSource(id,name,List.copyOf(inputs)));
            }
            return new LoggerSources(session,reset,done,List.copyOf(sources));
        });
        @Override public Type<LoggerSources> type(){return ID;}
    }
    static final String FLOPPY_SLOT="configuration_floppy";
    record FloppySlots(UUID session,UUID token,ItemStack disk,ItemStack carried) implements CustomPacketPayload {
        static final Type<FloppySlots> ID=StationPlatform.type("floppy_inventory");
        static final StreamCodec<RegistryFriendlyByteBuf,FloppySlots> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeUUID(p.token);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(b,p.disk);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(b,p.carried);
        },b->new FloppySlots(b.readUUID(),b.readUUID(),ItemStack.OPTIONAL_STREAM_CODEC.decode(b),ItemStack.OPTIONAL_STREAM_CODEC.decode(b)));
        @Override public Type<FloppySlots> type(){return ID;}
    }
    static final String FURNACE_INTAKE=":furnace_intake";
    static final String OUTSIDE_MACHINE=":outside_machine";
    record StockRecipe(UUID session,UUID machine,net.sprocketgames.mainframe.manufacturing.SupplyTransfer.Request request)
            implements CustomPacketPayload {
        static final Type<StockRecipe> ID=StationPlatform.type("stock_recipe");
        static final StreamCodec<RegistryFriendlyByteBuf,StockRecipe> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeUUID(p.machine);
            var r=p.request;
            b.writeUtf(r.machine(),64);b.writeUtf(r.stage(),32);b.writeUtf(r.output(),256);b.writeUtf(r.recipe(),256);
            b.writeBoolean(r.maximum());b.writeByte(r.inputs().size());
            for(String input:r.inputs())b.writeUtf(input,256);
        },b->{
            var session=b.readUUID();var machine=b.readUUID();
            String type=b.readUtf(64),stage=b.readUtf(32),output=b.readUtf(256),recipe=b.readUtf(256);
            boolean maximum=b.readBoolean();
            int count=b.readUnsignedByte();
            if(count>2)throw new IllegalArgumentException("Invalid recovery variants");
            var inputs=new ArrayList<String>();
            for(int i=0;i<count;i++)inputs.add(b.readUtf(256));
            return new StockRecipe(session,machine,new net.sprocketgames.mainframe.manufacturing.SupplyTransfer.Request(
                    type,stage,output,recipe,inputs,maximum));
        });
        @Override public Type<StockRecipe> type(){return ID;}
    }
    public enum InventoryAction { PICKUP, QUICK_MOVE, DRAG, CLOSE, EJECT }
    public record InventoryClick(UUID session, UUID machine, String job, int buffer, InventoryAction action,
                                 int button, List<Integer> slots) implements CustomPacketPayload {
        static final Type<InventoryClick> ID=StationPlatform.type("machine_inventory_click");
        static final StreamCodec<RegistryFriendlyByteBuf,InventoryClick> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeUUID(p.machine);b.writeUtf(p.job,256);b.writeVarInt(p.buffer);
            b.writeEnum(p.action);b.writeByte(p.button);b.writeByte(p.slots.size());
            for(int slot:p.slots)b.writeByte(slot);
        },b->{
            var session=b.readUUID();var machine=b.readUUID();String job=b.readUtf(256);int buffer=b.readVarInt();
            var action=b.readEnum(InventoryAction.class);int button=b.readUnsignedByte(),n=b.readUnsignedByte();
            if(n>53)throw new IllegalArgumentException("Too many inventory slots");
            var slots=new ArrayList<Integer>(n);
            for(int i=0;i<n;i++)slots.add((int)b.readUnsignedByte());
            return new InventoryClick(session,machine,job,buffer,action,button,List.copyOf(slots));
        });
        @Override public Type<InventoryClick> type(){return ID;}
    }
    record MachineSlots(UUID session,UUID machine,List<MachineInventory.Row> rows,ItemStack carried,boolean reset) implements CustomPacketPayload {
        static final int BATCH=8;
        static final Type<MachineSlots> ID=StationPlatform.type("machine_inventory");
        static final StreamCodec<RegistryFriendlyByteBuf,MachineSlots> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeUUID(p.machine);b.writeBoolean(p.reset);b.writeVarInt(p.rows.size());
            for(var row:p.rows){
                b.writeUtf(row.job(),256);
                writeBuffer(b,row.input());
                writeBuffer(b,row.output());
                b.writeVarInt(row.extraInputs().size());
                for(var input:row.extraInputs())writeBuffer(b,input);
            }
            ItemStack.OPTIONAL_STREAM_CODEC.encode(b,p.carried);
        },b->{
            UUID session=b.readUUID(),machine=b.readUUID();
            boolean reset=b.readBoolean();
            int count=b.readVarInt();
            if(count<0 || count>BATCH)throw new IllegalArgumentException("Too many manufacturing inventory rows");
            var rows=new ArrayList<MachineInventory.Row>(count);
            for(int i=0;i<count;i++){
                String job=b.readUtf(256);
                var input=readBuffer(b);
                var output=readBuffer(b);
                int extra=b.readVarInt();
                if(extra<0 || extra>2)throw new IllegalArgumentException("Too many fabrication inputs");
                var inputs=new ArrayList<MachineInventory.Buffer>(extra);
                for(int j=0;j<extra;j++)inputs.add(readBuffer(b));
                rows.add(new MachineInventory.Row(job,input,output,List.copyOf(inputs)));
            }
            return new MachineSlots(session,machine,List.copyOf(rows),ItemStack.OPTIONAL_STREAM_CODEC.decode(b),reset);
        });
        private static void writeBuffer(RegistryFriendlyByteBuf b,MachineInventory.Buffer buffer){
            b.writeVarInt(buffer.slot());
            ItemStack.OPTIONAL_STREAM_CODEC.encode(b,buffer.stack());
        }
        private static MachineInventory.Buffer readBuffer(RegistryFriendlyByteBuf b){
            return new MachineInventory.Buffer(b.readVarInt(),ItemStack.OPTIONAL_STREAM_CODEC.decode(b));
        }
        static boolean sameRow(MachineInventory.Row row,MachineInventory.Row other){
            if(!same(row.input(),other.input()) || !same(row.output(),other.output())
                    || row.extraInputs().size()!=other.extraInputs().size())return false;
            for(int i=0;i<row.extraInputs().size();i++)
                if(!same(row.extraInputs().get(i),other.extraInputs().get(i)))return false;
            return true;
        }
        private static boolean same(MachineInventory.Buffer a,MachineInventory.Buffer b){
            return a.slot()==b.slot() && ItemStack.matches(a.stack(),b.stack());
        }
        @Override public Type<MachineSlots> type(){return ID;}
    }
    static final UUID EMPTY = new UUID(0,0);
    private StationPacket() {}
}
