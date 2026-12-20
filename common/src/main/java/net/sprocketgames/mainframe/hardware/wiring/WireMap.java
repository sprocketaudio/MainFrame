package net.sprocketgames.mainframe.hardware.wiring;

import java.io.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Persistent physical wire inventory with per-chunk and per-port indexes. */
final class WireMap {
    private static final int FORMAT = 9;
    record Cell(BlockPos pos, CableRoutes.Domain domain, int color, UUID owner, String host,boolean paid) {}
    record Port(BlockPos pos,int index) {
        static final int FACE_COUNT=6, FRONT=FACE_COUNT+16, POWER=FRONT+16, COUNT=POWER+24;
        static Port rear(BlockPos pos,int color){return new Port(pos,FACE_COUNT+color);}
        static Port jack(BlockPos pos,int jack){return new Port(pos,FRONT+jack);}
        Port(BlockPos pos,Direction face){this(pos,face.ordinal());}
        boolean physical(){return index<FACE_COUNT;}
        boolean jack(){return index>=FRONT;}
        boolean power(){return index>=POWER;}
        int jackIndex(){return index-FRONT;}
        Direction face(){return Direction.values()[index];}
    }
    record Binding(Port port,CableRoutes.Domain domain,int color,UUID owner,String host,boolean paid,int slot) {
        Binding(Port port,CableRoutes.Domain domain,int color,UUID owner,String host,boolean paid){
            this(port,domain,color,owner,host,paid,-1);
        }
        Binding inSlot(int index){return new Binding(port,domain,color,owner,host,paid,index);}
    }
    record Lead(Port start, Port end, CableRoutes.Domain domain, UUID owner,boolean paid,int startAnchor,int endAnchor,CablePath path) {
        Lead(Port start,Port end,CableRoutes.Domain domain,UUID owner,boolean paid,int startAnchor,int endAnchor){
            this(start,end,domain,owner,paid,startAnchor,endAnchor,null);
        }
        CableKind kind(){return path!=null?path.kind:domain==CableRoutes.Domain.DISPLAY?CableKind.DISPLAY_PATCH:CableKind.NETWORK_PATCH;}
        List<net.minecraft.world.phys.Vec3> route(){return path==null?List.of():path.points;}
        // The installed route keeps its exact coordinates, so a reload preserves the quantity charged.
        int units(){return kind().itemsFor(path==null?0:path.length);}
        int networkCost(){
            double blocks=kind().patch()?from().distanceTo(to()):path.length;
            return Math.max(1,(int)Math.ceil(blocks))*(kind().fibre()?1:8);
        }
        Direction startFace(){return PortGeometry.face(start,startAnchor);}
        Direction endFace(){return PortGeometry.face(end,endAnchor);}
        net.minecraft.world.phys.Vec3 from(){return PortGeometry.tip(start,startAnchor);}
        net.minecraft.world.phys.Vec3 to(){return PortGeometry.tip(end,endAnchor);}
        Port other(Port p) { return start.equals(p) ? end : start; }
    }
    private record Lane(BlockPos pos,CableRoutes.Domain domain,int color) {}
    private final Map<Lane,Cell> cells = new HashMap<>();
    private final Map<BlockPos,Set<Cell>> hosts=new HashMap<>();
    private final Map<BlockPos,Integer> mappedPorts=new HashMap<>();
    private final Map<Port,Binding> bindings=new HashMap<>();
    private final Map<Lead,Long> installedLeads = new HashMap<>();
    private final Map<BlockPos,Set<Lead>> occupied=new HashMap<>();
    private final Map<BlockPos,List<WireView.Span>> bundles=new HashMap<>();
    private final Map<Port,Lead> ports = new HashMap<>();
    private final Map<Long,Set<Cell>> cellsByChunk = new HashMap<>();
    private final Map<Long,Set<Lead>> leadsByChunk = new HashMap<>();
    private final Map<Long,Long> chunkRevisions=new HashMap<>();
    private final Runnable dirty;
    final ConcealedProofs proofs;
    long revision;
    long networkRevision;
    private byte[] unreadable;
    private String fault;

    String fault() { return fault; }

    WireMap(Runnable dirty) { this.dirty=dirty; proofs=new ConcealedProofs(dirty); }
    private static long chunk(int x,int z) { return ((long)z<<32)|Integer.toUnsignedLong(x); }
    private static long chunk(BlockPos pos) { return chunk(pos.getX()>>4,pos.getZ()>>4); }
    private <T> void index(Map<Long,Set<T>> chunks,long chunk,T value,boolean add) {
        if(add) chunks.computeIfAbsent(chunk,k->new HashSet<>()).add(value);
        else {
            var values=chunks.get(chunk);
            if(values!=null) { values.remove(value); if(values.isEmpty()) chunks.remove(chunk); }
        }
    }
    private void changed(BlockPos pos,CableRoutes.Domain domain) {
        if(domain==CableRoutes.Domain.NETWORK)networkRevision++;
        proofs.edited(pos);
        revision++; dirty.run();
        chunkRevisions.put(chunk(pos),revision);
        for(var dir:Direction.Plane.HORIZONTAL)chunkRevisions.put(chunk(pos.relative(dir)),revision);
    }
    boolean changedSince(BlockPos p,long seen) { return chunkRevisions.getOrDefault(chunk(p),0L)>seen; }
    boolean watches(BlockPos p){return hosts.containsKey(p)||mappedPorts.containsKey(p)||occupied.containsKey(p);}
    Set<Cell> atHost(BlockPos p){return hosts.getOrDefault(p,Set.of());}
    Cell cell(BlockPos p,CableRoutes.Domain d,int color) { return cells.get(new Lane(p,d,color)); }
    Binding binding(Port port){return bindings.get(port);}
    List<Binding> bindingsAt(BlockPos pos){
        if(!mappedPorts.containsKey(pos))return List.of();
        var found=new ArrayList<Binding>();
        for(int i=0;i<Port.FRONT;i++){
            var b=binding(new Port(pos,i));if(b!=null)found.add(b);
        }
        return found;
    }
    Binding rearBinding(BlockPos pos,int slot){
        for(var binding:bindingsAt(pos))if(binding.slot()==slot)return binding;
        return null;
    }
    boolean bind(Binding b) {
        if(b.port.jack() || CableRoutes.distributorHost(b.host)==b.port.physical()
                || !b.port.physical() && !b.port.equals(Port.rear(b.port.pos(),b.color)))return false;
        if(b.slot() < -1 || b.slot() >= RearSocketLayout.MAX_SLOTS
                || b.slot() >= 0 && (b.port.physical() || rearBinding(b.port.pos(),b.slot())!=null))return false;
        if(b.color<0 || b.color>15 || bindings.containsKey(b.port) || ports.containsKey(b.port))return false;
        bindings.put(b.port,b); mappedPorts.merge(b.port.pos,1,Integer::sum); changed(b.port.pos,b.domain()); return true;
    }
    boolean unbind(Binding b) {
        if(!bindings.remove(b.port,b)) return false;
        mappedPorts.computeIfPresent(b.port.pos,(pos,count)->count==1?null:count-1);
        changed(b.port.pos,b.domain()); return true;
    }
    List<WireView.Span> bundle(BlockPos pos){
        return bundles.computeIfAbsent(pos,p->TrayBundle.build(p,leadsAt(p)));
    }
    Set<Lead> leadsAt(BlockPos pos) {return occupied.getOrDefault(pos,Set.of());}
    Lead at(Port p) { return ports.get(p); }
    Lead attachedLead(BlockPos pos,CableRoutes.Domain domain) {
        for(var face:Direction.values()){
            var existing=at(new Port(pos,face));
            if(existing!=null && existing.domain()==domain)return existing;
        }
        return null;
    }
    long installedAt(Lead lead) { return installedLeads.get(lead); }
    Set<Cell> cellsIn(int cx,int cz) { return cellsByChunk.getOrDefault(chunk(cx,cz),Set.of()); }
    Set<Lead> leadsIn(int cx,int cz) { return leadsByChunk.getOrDefault(chunk(cx,cz),Set.of()); }
    boolean add(Cell c) {
        if(c.color<0 || c.color>15 || c.pos==null || c.owner==null || cells.putIfAbsent(new Lane(c.pos,c.domain,c.color),c)!=null) return false;
        hosts.computeIfAbsent(c.pos,p->new HashSet<>()).add(c);
        index(cellsByChunk,chunk(c.pos),c,true); changed(c.pos,c.domain()); return true;
    }
    boolean remove(Cell c) {
        if(!cells.remove(new Lane(c.pos,c.domain,c.color),c)) return false;
        var set=hosts.get(c.pos);set.remove(c);if(set.isEmpty())hosts.remove(c.pos);
        index(cellsByChunk,chunk(c.pos),c,false); changed(c.pos,c.domain()); return true;
    }
    boolean add(Lead l) {
        if(l.path!=null && (bindings.containsKey(l.start) || bindings.containsKey(l.end)))return false;
        if(l.start.pos.equals(l.end.pos) || ports.containsKey(l.start) || ports.containsKey(l.end))return false;
        installedLeads.put(l,revision+1);
        ports.put(l.start,l); ports.put(l.end,l);
        indexLead(l,true); changed(l.start.pos,l.domain()); changed(l.end.pos,l.domain()); return true;
    }
    boolean replaceRoute(Lead existing,Lead replacement) {
        if(!existing.start.equals(replacement.start) || !existing.end.equals(replacement.end)
                || at(existing.start)!=existing || at(existing.end)!=existing
                || binding(existing.start)!=null || binding(existing.end)!=null)return false;
        if(!remove(existing))return false;
        if(add(replacement))return true;
        add(existing);
        return false;
    }
    boolean remove(Lead l) {
        if(installedLeads.remove(l)==null)return false;
        ports.remove(l.start,l); ports.remove(l.end,l);
        indexLead(l,false); changed(l.start.pos,l.domain()); changed(l.end.pos,l.domain()); return true;
    }
    private void indexLead(Lead l,boolean add) {
        if(l.path!=null)l.path.openings.keySet().forEach(bundles::remove);
        var chunks=new HashSet<Long>();
        for(var pos:PatchShape.cells(l)) {
            if(chunks.add(chunk(pos)))index(leadsByChunk,chunk(pos),l,add);
            if(add) occupied.computeIfAbsent(pos,k->new HashSet<>()).add(l);
            else {
                var at=occupied.get(pos);
                if(at!=null){at.remove(l);if(at.isEmpty())occupied.remove(pos);}
            }
        }
    }
    byte[] bytes() {
        if(unreadable!=null)return unreadable;
        try {
            var stream=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(stream)) {
                out.writeInt(FORMAT); out.writeInt(cells.size());
                for(var c:cells.values()) { out.writeLong(c.pos.asLong()); out.writeByte(c.domain.ordinal()); out.writeByte(c.color); uuid(out,c.owner); out.writeUTF(c.host); out.writeBoolean(c.paid); }
                out.writeInt(bindings.size());
                for(var b:bindings.values()){
                    port(out,b.port);out.writeByte(b.domain.ordinal());out.writeByte(b.color);
                    uuid(out,b.owner);out.writeUTF(b.host);out.writeBoolean(b.paid);out.writeByte(b.slot);
                }
                out.writeInt(installedLeads.size());
                for(var l:installedLeads.keySet()) {
                    port(out,l.start);port(out,l.end);out.writeByte(l.domain.ordinal());uuid(out,l.owner);out.writeBoolean(l.paid);
                    out.writeInt(PortGeometry.switchAnchorDepth(l.domain,l.start,l.startAnchor));
                    out.writeInt(PortGeometry.switchAnchorDepth(l.domain,l.end,l.endAnchor));
                    out.writeByte(l.path==null?0:l.kind().ordinal()+1);
                    if(l.path!=null){
                        out.writeShort(l.route().size());
                        for(var point:l.route())CableDraft.writePoint(out,point);
                        out.writeShort(l.path.guides.size());
                        for(var entry:l.path.guides.entrySet()){
                            out.writeLong(entry.getKey().asLong());out.writeInt(entry.getValue());
                        }
                    }
                }
                proofs.write(out);
            }
            return stream.toByteArray();
        } catch(IOException e) {throw new IllegalStateException(e);}
    }
    static WireMap load(byte[] raw,Runnable dirty) {
        var map=new WireMap(dirty);
        try(var in=new DataInputStream(new ByteArrayInputStream(raw))) {
            int version=in.readInt();
            if(version < 1)throw new IOException("Invalid wiring format " + version);
            if(version < 3 || version > FORMAT){
                com.mojang.logging.LogUtils.getLogger().warn("Mainframe wiring format {} is unsupported by this build (format {})",version,FORMAT);
                return unavailable(raw,dirty,version < FORMAT ? "save_older" : "save_newer");
            }
            for(int i=count(in,raw.length);i>0;i--) {
                if(!map.add(new Cell(BlockPos.of(in.readLong()),domain(in),in.readUnsignedByte(),uuid(in),in.readUTF(),in.readBoolean()))) throw new IOException("Invalid hidden wire");
            }
            var legacyPorts=new HashMap<Port,Port>();
            var converted=new HashMap<Port,Binding>();
            var ambiguous=new HashSet<Port>();
            for(int i=count(in,raw.length);i>0;i--) {
                var port=port(in);var domain=domain(in);int color=in.readUnsignedByte();
                var owner=uuid(in);var host=in.readUTF();boolean paid=version>=4 && in.readBoolean();
                int slot=version>=7?in.readByte():-1;
                if(color>15)throw new IOException("Invalid binding colour");
                if(version==3 && CableRoutes.distributorHost(host)){
                    var rear=Port.rear(port.pos(),color);
                    legacyPorts.put(port,rear);
                    if(converted.putIfAbsent(rear,new Binding(rear,domain,color,owner,host,false))!=null)ambiguous.add(rear);
                }else if(!map.bind(new Binding(port,domain,color,owner,host,paid,slot)))throw new IOException("Invalid bus mapping");
            }
            for(var binding:converted.values())if(!ambiguous.contains(binding.port()) && !map.bind(binding))
                throw new IOException("Invalid converted bus mapping");
            if(version<7){
                for(var position:map.mappedPorts.keySet()){
                    int slot=0;
                    for(var binding:map.bindingsAt(position))if(!binding.port().physical())
                        map.bindings.put(binding.port(),binding.inSlot(slot++));
                }
            }
            legacyPorts.replaceAll((port,rear)->ambiguous.contains(rear)?null:rear);
            for(int i=count(in,raw.length);i>0;i--) {
                var a=port(in);var b=port(in);
                var saved=new Lead(a,b,domain(in),uuid(in),in.readBoolean(),in.readInt(),in.readInt());
                if(!PortGeometry.validAnchor(a,saved.startAnchor) || !PortGeometry.validAnchor(b,saved.endAnchor))
                    throw new IOException("Invalid patch lead");
                var lead=new Lead(a,b,saved.domain,saved.owner,saved.paid,
                        PortGeometry.switchAnchorDepth(saved.domain,a,saved.startAnchor),PortGeometry.switchAnchorDepth(saved.domain,b,saved.endAnchor));
                int encoded=version>=6?in.readUnsignedByte():0;
                if(encoded!=0){
                    if(encoded>CableKind.values().length)throw new IOException("Unknown cable");
                    var kind=CableKind.values()[encoded-1];int count=in.readUnsignedShort();
                    if(kind.domain!=lead.domain || count<2 || count>CableGeometry.MAX_POINTS)throw new IOException("Invalid routed cable");
                    var points=new ArrayList<net.minecraft.world.phys.Vec3>(count);
                    for(int j=0;j<count;j++)points.add(CableDraft.readPoint(in));
                    // The two plugs can project beyond the eight-block socket reach of a hanging lead.
                    if(CableGeometry.length(points)>kind.range+(kind.patch()?3:.000001)
                            || points.getFirst().distanceToSqr(a.pos().getCenter())>2
                            || points.getLast().distanceToSqr(b.pos().getCenter())>2)throw new IOException("Invalid cable length or endpoints");
                    var guides=new HashMap<BlockPos,Integer>();
                    int mounts=version>=8?in.readUnsignedShort():0;
                    if(mounts>count || kind.patch() && mounts!=0)throw new IOException("Invalid cable fittings");
                    for(int j=0;j<mounts;j++){
                        var pos=BlockPos.of(in.readLong());int code=version>=9?in.readInt():in.readUnsignedByte();
                        if(code<1 || code>6 && (version<9 || code>>>ClipGrid.SITES<1 || code>>>ClipGrid.SITES>6
                                || (code&ClipGrid.MASK)==0 || Integer.bitCount(code&ClipGrid.MASK)>ClipGrid.MAX) || guides.put(pos,code)!=null)throw new IOException("Invalid cable fitting");
                    }
                    var path=new CablePath(kind,points,a.pos(),b.pos(),guides);
                    if(!path.cells.containsAll(guides.keySet()))throw new IOException("Fitting outside route");
                    lead=new Lead(a,b,lead.domain,lead.owner,lead.paid,lead.startAnchor,lead.endAnchor,path);
                }else if(!PatchShape.inRange(saved) && !PatchShape.inRange(lead))throw new IOException("Invalid patch lead reach");
                if(!map.add(lead))throw new IOException("Duplicate cable connection");
            }
            map.proofs.read(in,map,legacyPorts);
            if(in.available()!=0)throw new IOException("Trailing wire data");
            return map;
        } catch(IOException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not read Mainframe wiring data",ex);
            return unavailable(raw,dirty,"save_unreadable");
        }
    }
    private static WireMap unavailable(byte[] raw,Runnable dirty,String fault){
        var map=new WireMap(dirty);
        map.unreadable=raw;
        map.fault=fault;
        return map;
    }
    private static int count(DataInputStream in,int size)throws IOException {
        int n=in.readInt(); if(n<0 || n>size/20)throw new IOException("Invalid entry count"); return n;
    }
    static CableRoutes.Domain domain(DataInputStream in)throws IOException {
        int id=in.readUnsignedByte();if(id>=CableRoutes.Domain.values().length)throw new IOException("Invalid wire domain");
        return CableRoutes.Domain.values()[id];
    }
    static void port(DataOutputStream out,Port p)throws IOException { out.writeLong(p.pos.asLong());out.writeByte(p.index()); }
    static Port port(DataInputStream in)throws IOException {
        var pos=BlockPos.of(in.readLong());int index=in.readUnsignedByte();if(index>=Port.COUNT)throw new IOException("Invalid port");
        return new Port(pos,index);
    }
    private static void uuid(DataOutputStream out,UUID id)throws IOException {out.writeLong(id.getMostSignificantBits());out.writeLong(id.getLeastSignificantBits());}
    private static UUID uuid(DataInputStream in)throws IOException {return new UUID(in.readLong(),in.readLong());}
}
