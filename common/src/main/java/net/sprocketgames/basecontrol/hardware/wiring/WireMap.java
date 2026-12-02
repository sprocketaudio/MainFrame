package net.sprocketgames.basecontrol.hardware.wiring;

import java.io.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Persistent physical wire inventory with per-chunk and per-port indexes. */
final class WireMap {
    private static final int FORMAT = 5;
    record Cell(BlockPos pos, CableRoutes.Domain domain, int color, UUID owner, String host,boolean paid) {}
    record Port(BlockPos pos,int index) {
        static final int FACE_COUNT=6, FRONT=FACE_COUNT+16, COUNT=FRONT+16;
        static Port rear(BlockPos pos,int color){return new Port(pos,FACE_COUNT+color);}
        static Port jack(BlockPos pos,int jack){return new Port(pos,FRONT+jack);}
        Port(BlockPos pos,Direction face){this(pos,face.ordinal());}
        boolean physical(){return index<FACE_COUNT;}
        boolean jack(){return index>=FRONT;}
        int jackIndex(){return index-FRONT;}
        Direction face(){return Direction.values()[index];}
    }
    record Binding(Port port,CableRoutes.Domain domain,int color,UUID owner,String host,boolean paid) {}
    record Lead(Port start, Port end, CableRoutes.Domain domain, UUID owner,boolean paid,int startAnchor,int endAnchor) {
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
    private final Set<Lead> leads = new HashSet<>();
    private final Map<BlockPos,Set<Lead>> occupied=new HashMap<>();
    private final Map<Port,Lead> ports = new HashMap<>();
    private final Map<Long,Set<Cell>> cellsByChunk = new HashMap<>();
    private final Map<Long,Set<Lead>> leadsByChunk = new HashMap<>();
    private final Map<Long,Long> chunkRevisions=new HashMap<>();
    private final Runnable dirty;
    final ConcealedProofs proofs;
    long revision;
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
    private void changed(BlockPos pos) {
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
    boolean bind(Binding b) {
        if(b.port.jack() || CableRoutes.distributorHost(b.host)==b.port.physical()
                || !b.port.physical() && !b.port.equals(Port.rear(b.port.pos(),b.color)))return false;
        if(b.color<0 || b.color>15 || bindings.containsKey(b.port) || ports.containsKey(b.port))return false;
        bindings.put(b.port,b); mappedPorts.merge(b.port.pos,1,Integer::sum); changed(b.port.pos); return true;
    }
    boolean unbind(Binding b) {
        if(!bindings.remove(b.port,b)) return false;
        mappedPorts.computeIfPresent(b.port.pos,(pos,count)->count==1?null:count-1);
        changed(b.port.pos); return true;
    }
    Set<Lead> leadsAt(BlockPos pos) {return occupied.getOrDefault(pos,Set.of());}
    Lead at(Port p) { return ports.get(p); }
    Set<Cell> cellsIn(int cx,int cz) { return cellsByChunk.getOrDefault(chunk(cx,cz),Set.of()); }
    Set<Lead> leadsIn(int cx,int cz) { return leadsByChunk.getOrDefault(chunk(cx,cz),Set.of()); }
    boolean add(Cell c) {
        if(c.color<0 || c.color>15 || c.pos==null || c.owner==null || cells.putIfAbsent(new Lane(c.pos,c.domain,c.color),c)!=null) return false;
        hosts.computeIfAbsent(c.pos,p->new HashSet<>()).add(c);
        index(cellsByChunk,chunk(c.pos),c,true); changed(c.pos); return true;
    }
    boolean remove(Cell c) {
        if(!cells.remove(new Lane(c.pos,c.domain,c.color),c)) return false;
        var set=hosts.get(c.pos);set.remove(c);if(set.isEmpty())hosts.remove(c.pos);
        index(cellsByChunk,chunk(c.pos),c,false); changed(c.pos); return true;
    }
    boolean add(Lead l) {
        if(l.start.pos.equals(l.end.pos) || ports.containsKey(l.start) || ports.containsKey(l.end) || !leads.add(l)) return false;
        ports.put(l.start,l); ports.put(l.end,l);
        indexLead(l,true); changed(l.start.pos); changed(l.end.pos); return true;
    }
    boolean remove(Lead l) {
        if(!leads.remove(l)) return false;
        ports.remove(l.start,l); ports.remove(l.end,l);
        indexLead(l,false); changed(l.start.pos); changed(l.end.pos); return true;
    }
    private void indexLead(Lead l,boolean add) {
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
                for(var b:bindings.values()){port(out,b.port);out.writeByte(b.domain.ordinal());out.writeByte(b.color);uuid(out,b.owner);out.writeUTF(b.host);out.writeBoolean(b.paid);}
                out.writeInt(leads.size());
                for(var l:leads) {
                    port(out,l.start);port(out,l.end);out.writeByte(l.domain.ordinal());uuid(out,l.owner);out.writeBoolean(l.paid);
                    out.writeInt(PortGeometry.switchAnchorDepth(l.domain,l.start,l.startAnchor));
                    out.writeInt(PortGeometry.switchAnchorDepth(l.domain,l.end,l.endAnchor));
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
            if(version != 3 && version != 4 && version != FORMAT){
                com.mojang.logging.LogUtils.getLogger().warn("Base Control wiring format {} is unsupported by this build (format {})",version,FORMAT);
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
                if(color>15)throw new IOException("Invalid binding colour");
                if(version==3 && CableRoutes.distributorHost(host)){
                    var rear=Port.rear(port.pos(),color);
                    legacyPorts.put(port,rear);
                    if(converted.putIfAbsent(rear,new Binding(rear,domain,color,owner,host,false))!=null)ambiguous.add(rear);
                }else if(!map.bind(new Binding(port,domain,color,owner,host,paid)))throw new IOException("Invalid bus mapping");
            }
            for(var binding:converted.values())if(!ambiguous.contains(binding.port()) && !map.bind(binding))
                throw new IOException("Invalid converted bus mapping");
            legacyPorts.replaceAll((port,rear)->ambiguous.contains(rear)?null:rear);
            for(int i=count(in,raw.length);i>0;i--) {
                var a=port(in);var b=port(in);
                var saved=new Lead(a,b,domain(in),uuid(in),in.readBoolean(),in.readInt(),in.readInt());
                if(!PortGeometry.validAnchor(a,saved.startAnchor) || !PortGeometry.validAnchor(b,saved.endAnchor))
                    throw new IOException("Invalid patch lead");
                var lead=new Lead(a,b,saved.domain,saved.owner,saved.paid,
                        PortGeometry.switchAnchorDepth(saved.domain,a,saved.startAnchor),PortGeometry.switchAnchorDepth(saved.domain,b,saved.endAnchor));
                if((!PatchShape.inRange(saved) && !PatchShape.inRange(lead)) || !map.add(lead))
                    throw new IOException("Invalid patch lead");
            }
            map.proofs.read(in,map,legacyPorts);
            if(in.available()!=0)throw new IOException("Trailing wire data");
            return map;
        } catch(IOException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not read Base Control wiring data",ex);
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
