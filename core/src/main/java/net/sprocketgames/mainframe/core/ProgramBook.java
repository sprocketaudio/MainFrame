package net.sprocketgames.mainframe.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Versioned local configuration and portable, unbound disk copies. */
public final class ProgramBook {
    public static final int MAX_PROGRAMS = 128;
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_TOTAL_NODES = 4096;
    private static final int MAX_AUTOMATION_BYTES = 30000;
    public enum EditResult {
        APPLIED, AUTOMATION_LIMIT, NODE_LIMIT, RAM_LIMIT, AUTOMATION_SIZE_LIMIT, LIBRARY_SIZE_LIMIT,
        DEVICE_NAME_LIMIT, POLL_SETTING_LIMIT, INVALID_DEVICE_NAME, INVALID_POLL_INTERVAL;

        public String noticeKey() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    private static final int VERSION = 5;
    private static final Comparator<LogicProgram> PRIORITY = Comparator.comparingInt(LogicProgram::priority)
            .reversed().thenComparing(LogicProgram::id);
    private final Map<UUID,LogicProgram> programs = new LinkedHashMap<>();
    private final Map<UUID,String> names = new LinkedHashMap<>();
    private final Map<UUID,Integer> polling = new LinkedHashMap<>();
    private long revision;

    public long revision() { return revision; }
    public Collection<LogicProgram> programs() { return List.copyOf(programs.values()); }
    public LogicProgram get(UUID id) { return programs.get(id); }
    public String name(UUID device) { return names.getOrDefault(device,""); }
    public static final java.util.List<Integer> POLL_INTERVALS=java.util.List.of(4,20,100,400);
    public static int maximumPollAge() { return POLL_INTERVALS.getLast(); }
    public int pollTicks(UUID device) { return polling.getOrDefault(device,4); }
    public boolean pollTicks(UUID device,int interval) {
        return setPollInterval(device,interval) == EditResult.APPLIED;
    }
    public EditResult setPollInterval(UUID device,int interval) {
        if (!POLL_INTERVALS.contains(interval)) return EditResult.INVALID_POLL_INTERVAL;
        if (interval == 4) polling.remove(device);
        else {
            if (!polling.containsKey(device) && polling.size() >= AddressBook.MAXIMUM) return EditResult.POLL_SETTING_LIMIT;
            polling.put(device,interval);
        }
        revision++;
        return EditResult.APPLIED;
    }
    public int enabledCount() { return (int) programs.values().stream().filter(LogicProgram::enabled).count(); }
    public List<LogicProgram> active(int capacity) {
        return programs.values().stream().filter(LogicProgram::enabled).sorted(PRIORITY).limit(Math.max(0,capacity)).toList();
    }

    public boolean save(LogicProgram program, int capacity) {
        return saveResult(program,capacity) == EditResult.APPLIED;
    }
    public EditResult saveResult(LogicProgram program, int capacity) {
        LogicProgram old = programs.get(program.id());
        if (old == null && programs.size() == MAX_PROGRAMS) return EditResult.AUTOMATION_LIMIT;
        if (program.nodes().size() - (old == null ? 0 : old.nodes().size())
                + programs.values().stream().mapToInt(p -> p.nodes().size()).sum() > MAX_TOTAL_NODES) return EditResult.NODE_LIMIT;
        if (program.enabled() && (old == null || !old.enabled()) && programs.values().stream().filter(LogicProgram::enabled)
                .mapToInt(p -> ComputingResources.automationMb(p.nodes().size())).sum()
                + ComputingResources.automationMb(program.nodes().size()) > Math.max(0,capacity - ComputingResources.OS_MB)) return EditResult.RAM_LIMIT;
        int graphBytes=encodedSize(program);
        if(graphBytes>MAX_AUTOMATION_BYTES) return EditResult.AUTOMATION_SIZE_LIMIT;
        int storedBytes = serialize(false).size();
        if (storedBytes > MAX_BYTES || storedBytes + graphBytes - (old == null ? 0 : encodedSize(old)) > MAX_BYTES)
            return EditResult.LIBRARY_SIZE_LIMIT;
        programs.put(program.id(),program);
        revision++;
        return EditResult.APPLIED;
    }
    private int encodedSize(LogicProgram program) {
        try {
            var data=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(data)) { writeProgram(out,program,false); }
            return data.size();
        } catch(IOException impossible) { throw new IllegalStateException(impossible); }
    }
    public void remove(UUID program) { if (programs.remove(program) != null) revision++; }
    public boolean rename(UUID device, String label) {
        return renameResult(device,label) == EditResult.APPLIED;
    }
    public static boolean validDeviceName(String value) {
        return value.length() <= 48 && value.chars().noneMatch(Character::isISOControl);
    }
    public EditResult renameResult(UUID device, String label) {
        String value = label.strip();
        if (!validDeviceName(value)) return EditResult.INVALID_DEVICE_NAME;
        if (!value.isEmpty() && !names.containsKey(device) && names.size() >= AddressBook.MAXIMUM) return EditResult.DEVICE_NAME_LIMIT;
        if (value.isEmpty()) names.remove(device); else names.put(device,value);
        revision++;
        return EditResult.APPLIED;
    }

    public String encode(boolean portable) {
        return Base64.getEncoder().encodeToString(bytes(portable));
    }

    public byte[] bytes(boolean portable) {
        var data = serialize(portable);
        if (data.size() > MAX_BYTES) throw new IllegalArgumentException("Configuration exceeds capacity");
        return data.toByteArray();
    }

    private ByteArrayOutputStream serialize(boolean portable) {
        try {
            var bytes = new ByteArrayOutputStream();
            try (var out = new DataOutputStream(bytes)) {
                out.writeByte(VERSION);
                out.writeBoolean(portable);
                out.writeInt(programs.size());
                for (LogicProgram p : programs.values()) writeProgram(out,p,portable);
                out.writeInt(portable ? 0 : names.size());
                if (!portable) for (var e : names.entrySet()) { uuid(out,e.getKey()); out.writeUTF(e.getValue()); }
                out.writeInt(portable ? 0 : polling.size());
                if (!portable) for (var e : polling.entrySet()) { uuid(out,e.getKey()); out.writeInt(e.getValue()); }
            }
            return bytes;
        } catch (IOException impossible) { throw new IllegalStateException(impossible); }
    }

    public static ProgramBook decode(String encoded, boolean portable) {
        if (encoded.length() > (MAX_BYTES + 2) / 3 * 4) throw new IllegalArgumentException("Configuration too large");
        return decode(Base64.getDecoder().decode(encoded),portable);
    }

    public static ProgramBook decode(byte[] bytes, boolean portable) {
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Configuration too large");
        ProgramBook book = new ProgramBook();
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            int version = in.readUnsignedByte();
            if (version < 1 || version > VERSION || in.readBoolean() != portable) throw new IOException("Unsupported format");
            int graphs = count(in, MAX_PROGRAMS);
            int totalNodes = 0;
            for (int i = 0; i < graphs; i++) {
                LogicProgram program = readProgram(in,portable,version);
                totalNodes += program.nodes().size();
                if (totalNodes > MAX_TOTAL_NODES || book.programs.put(program.id(),program) != null) throw new IOException("Invalid graph collection");
            }
            int labels = count(in,portable ? 0 : AddressBook.MAXIMUM);
            for (int i = 0; i < labels; i++) {
                UUID id = uuid(in);
                if (book.names.containsKey(id) || !book.rename(id,in.readUTF())) throw new IOException("Invalid device name");
            }
            if (version >= 2) {
                int intervals=count(in,portable ? 0 : AddressBook.MAXIMUM);
                for (int i=0;i<intervals;i++) {
                    UUID device=uuid(in);
                    if (book.polling.containsKey(device) || !book.pollTicks(device,in.readInt())) throw new IOException("Invalid polling interval");
                }
            }
            if (in.read() != -1) throw new IOException("Trailing configuration");
            book.revision = 0;
            return book;
        } catch (IOException | IndexOutOfBoundsException e) { throw new IllegalArgumentException("Invalid configuration",e); }
    }

    public java.util.Set<UUID> configuredDevices(){
        var ids=new java.util.HashSet<>(names.keySet());
        ids.addAll(polling.keySet());
        for(var program:programs.values())for(var node:program.nodes())if(node.device()!=null)ids.add(node.device());
        return ids;
    }

    /** Prepare imported bindings and invalidate outstanding edits before publishing this book. */
    public ProgramBook rebound(java.util.function.UnaryOperator<UUID> binding,long nextRevision) {
        var result=new ProgramBook();
        names.forEach((key,name)->result.names.put(binding.apply(key),name));
        polling.forEach((key,interval)->result.polling.put(binding.apply(key),interval));
        for(var graph:programs.values()){
            var nodes=graph.nodes().stream().map(n->n.device()==null?n:new LogicProgram.Node(
                    n.id(),n.kind(),n.x(),n.y(),n.sources(),binding.apply(n.device()),n.input(),n.comparison(),
                    n.value(),n.band(),n.bindingName(),n.resource(),n.delayOff(),n.onProfile(),n.offProfile())).toList();
            result.programs.put(graph.id(),new LogicProgram(graph.id(),graph.name(),graph.folder(),graph.priority(),graph.enabled(),nodes));
        }
        result.revision=nextRevision;
        return result;
    }

    public boolean importPrograms(ProgramBook disk) {
        return importResult(disk) == EditResult.APPLIED;
    }
    public EditResult importResult(ProgramBook disk) {
        if (programs.size() + disk.programs.size() > MAX_PROGRAMS) return EditResult.AUTOMATION_LIMIT;
        int nodes = programs.values().stream().mapToInt(p -> p.nodes().size()).sum()
                + disk.programs.values().stream().mapToInt(p -> p.nodes().size()).sum();
        if (nodes > MAX_TOTAL_NODES) return EditResult.NODE_LIMIT;
        for (LogicProgram p : disk.programs.values()) {
            var imported = new LogicProgram(UUID.randomUUID(),p.name(),p.folder(),p.priority(),false,
                    p.nodes().stream().map(n -> n.bind(null)).toList());
            programs.put(imported.id(),imported);
        }
        revision++;
        return EditResult.APPLIED;
    }

    private void writeProgram(DataOutputStream out, LogicProgram p, boolean portable) throws IOException {
        uuid(out,p.id()); out.writeUTF(p.name()); out.writeUTF(p.folder());
        out.writeByte(p.priority()); out.writeBoolean(!portable && p.enabled()); out.writeInt(p.nodes().size());
        for (var n : p.nodes()) {
            out.writeInt(n.id()); out.writeUTF(n.kind().name()); out.writeShort(n.x()); out.writeShort(n.y());
            out.writeByte(n.sources().size());
            for (int source : n.sources()) out.writeInt(source);
            out.writeBoolean(!portable && n.device() != null);
            if (!portable && n.device() != null) uuid(out,n.device());
            out.writeUTF(n.input().name()); out.writeUTF(n.comparison().name());
            out.writeLong(n.value()); out.writeLong(n.band());
            out.writeUTF(n.device()==null?n.bindingName():names.getOrDefault(n.device(),n.bindingName()));
            out.writeUTF(n.resource()); out.writeBoolean(n.delayOff()); out.writeBoolean(n.profiles());
            if (n.profiles()) { writeProfile(out,n.onProfile()); writeProfile(out,n.offProfile()); }
            if(n.notification()!=null){
                var alert=n.notification();
                uuid(out,alert.id());out.writeUTF(alert.title());out.writeUTF(alert.message());out.writeUTF(alert.severity().name());
            }
        }
    }
    private static void writeProfile(DataOutputStream out,TransferProfile profile) throws IOException {
        out.writeBoolean(profile.open()); out.writeUTF(profile.mode().name()); out.writeInt(profile.items().size());
        for (String item : new java.util.TreeSet<>(profile.items())) out.writeUTF(item);
    }
    private static TransferProfile readProfile(DataInputStream in) throws IOException {
        boolean open=in.readBoolean();
        var mode=TransferProfile.Mode.valueOf(in.readUTF());
        var items=new java.util.HashSet<String>();
        int size=count(in,TransferProfile.MAX_ITEMS);
        for(int i=0;i<size;i++) items.add(in.readUTF());
        return new TransferProfile(open,mode,items);
    }
    private static LogicProgram readProgram(DataInputStream in, boolean portable,int version) throws IOException {
        UUID id = uuid(in);
        String name = in.readUTF(), folder = in.readUTF();
        int priority = in.readUnsignedByte();
        boolean enabled = in.readBoolean();
        if (portable && enabled) throw new IOException("Active program on portable media");
        int count = count(in,LogicProgram.MAX_NODES);
        var nodes = new ArrayList<LogicProgram.Node>(count);
        for (int i = 0; i < count; i++) {
            int n = in.readInt();
            var kind = LogicProgram.Kind.valueOf(in.readUTF());
            int x = in.readShort(), y = in.readShort(), edges = in.readUnsignedByte();
            if (edges > 2) throw new IOException("Too many connections");
            var sources = new ArrayList<Integer>(edges);
            for (int j = 0; j < edges; j++) sources.add(in.readInt());
            UUID target = in.readBoolean() ? uuid(in) : null;
            if (portable && target != null) throw new IOException("Foreign device binding");
            var node=new LogicProgram.Node(n,kind,x,y,sources,target,StarterRule.Input.valueOf(in.readUTF()),
                    StarterRule.Comparison.valueOf(in.readUTF()),version>=4?in.readLong():in.readInt(),version>=4?in.readLong():in.readInt(),version>=3?in.readUTF():"");
            if(version>=4) {
                String resource=in.readUTF(); boolean off=in.readBoolean(), profiles=in.readBoolean();
                node=node.options(resource,off,profiles?readProfile(in):null,profiles?readProfile(in):null);
            }
            if(kind==LogicProgram.Kind.NOTIFICATION){
                if(version<5)throw new IOException("Unsupported notification format");
                node=node.notifyWith(new LogicProgram.Notification(uuid(in),in.readUTF(),in.readUTF(),LogicProgram.Severity.valueOf(in.readUTF())));
            }
            nodes.add(node);
        }
        return new LogicProgram(id,name,folder,priority,enabled,nodes);
    }
    private static int count(DataInputStream in, int maximum) throws IOException {
        int value = in.readInt();
        if (value < 0 || value > maximum) throw new IOException("Invalid count");
        return value;
    }
    private static void uuid(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits()); out.writeLong(id.getLeastSignificantBits());
    }
    private static UUID uuid(DataInputStream in) throws IOException { return new UUID(in.readLong(),in.readLong()); }
}
