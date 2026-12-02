package net.sprocketgames.basecontrol.hardware.wiring;

import net.sprocketgames.basecontrol.runtime.LoadedWorld;
import java.io.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.sprocketgames.basecontrol.runtime.WiredNetwork;

/** A certificate records the installed lane and all six opportunities for a tap at each host. */
final class ConcealedProofs {
    private static final int LIMIT=256;
    private record Key(WireMap.Port port,CableRoutes.Domain domain,int color) {}
    private static final class Proof {
        final Key first,last;
        final List<BlockPos> path;
        final Set<BlockPos> footprint,hosts;
        final Map<BlockPos,String> states;
        Proof(Key first,Key last,List<BlockPos> path,Map<BlockPos,String> states) {
            this.first=first;this.last=last;this.path=List.copyOf(path);this.states=states;
            hosts=Set.copyOf(path);
            var all=new HashSet<>(hosts);
            for(var pos:path)for(var face:Direction.values())all.add(pos.relative(face));
            footprint=Set.copyOf(all);
        }
        String witness(BlockPos p,BlockState state) {
            return hosts.contains(p)||CableRoutes.socket(state,first.domain)||CableRoutes.distributor(state,first.domain)
                    ?state.toString():"";
        }
        CableRoutes.Link link(Key source,long revision) {
            boolean forward=source.equals(first);
            var dest=forward?last:first;
            return new CableRoutes.Link(dest.port.pos(),dest.port.index(),8*path.size(),WiredNetwork.Status.READY,
                    forward?path:path.reversed(),first.domain,first.color,revision,source.port.pos(),source.port.index());
        }
    }
    private final Runnable dirty;
    private final Set<Proof> entries=new LinkedHashSet<>();
    private final Map<Key,Proof> ports=new HashMap<>();
    private final Map<BlockPos,Set<Proof>> positions=new HashMap<>();
    private final Map<Long,Set<BlockPos>> inChunk=new HashMap<>();
    ConcealedProofs(Runnable dirty){this.dirty=dirty;}
    private static long chunk(BlockPos p){return ((long)(p.getZ()>>4)<<32)|Integer.toUnsignedLong(p.getX()>>4);}
    private static Key key(CableRoutes.Link link){return new Key(new WireMap.Port(link.start(),link.departurePort()),link.domain(),link.color());}
    CableRoutes.Link lookup(WireMap.Port p,CableRoutes.Domain domain,int color,long revision) {
        var k=new Key(p,domain,color);var proof=ports.get(k);
        return proof==null?null:proof.link(k,revision);
    }
    boolean covers(CableRoutes.Link link) {
        var k=key(link);var p=ports.get(k);
        if(p==null)return false;
        var end=k.equals(p.first)?p.last:p.first;
        return end.port.pos().equals(link.destination()) && end.port.index()==link.arrivalPort()
                && (k.equals(p.first)?p.path:p.path.reversed()).equals(link.path());
    }
    void remember(ServerLevel level,CableRoutes.Link link) {
        var first=key(link);var last=new Key(new WireMap.Port(link.destination(),link.arrivalPort()),link.domain(),link.color());
        var proof=new Proof(first,last,link.path(),new HashMap<>());
        for(var p:proof.footprint) {
            if(!LoadedWorld.loaded(level,p))return;
            var state=proof.witness(p,level.getBlockState(p));
            if(!state.isEmpty())proof.states.put(p,state);
        }
        put(proof);dirty.run();
    }
    private void put(Proof p) {
        if(ports.containsKey(p.first))remove(ports.get(p.first));
        if(ports.containsKey(p.last))remove(ports.get(p.last));
        if(entries.size()>=LIMIT)remove(entries.iterator().next());
        entries.add(p);ports.put(p.first,p);ports.put(p.last,p);
        for(var pos:p.footprint) {
            positions.computeIfAbsent(pos,k->new HashSet<>()).add(p);
            inChunk.computeIfAbsent(chunk(pos),k->new HashSet<>()).add(pos);
        }
    }
    private void remove(Proof proof) {
        if(!entries.remove(proof))return;
        ports.remove(proof.first);ports.remove(proof.last);
        for(var p:proof.footprint) {
            var list=positions.get(p);list.remove(proof);
            if(list.isEmpty()) {
                positions.remove(p);
                var group=inChunk.get(chunk(p));group.remove(p);
                if(group.isEmpty())inChunk.remove(chunk(p));
            }
        }
        dirty.run();
    }
    void edited(BlockPos position) {
        var watched=positions.get(position);
        if(watched!=null)for(var p:List.copyOf(watched))remove(p);
    }
    void stateChanged(BlockPos position,BlockState state) {
        var watched=positions.get(position);
        if(watched==null)return;
        for(var p:List.copyOf(watched))
            if(!p.states.getOrDefault(position,"").equals(p.witness(position,state)))remove(p);
    }
    void loaded(ChunkAccess chunk) {
        var cp=chunk.getPos();long id=((long)(cp.getMinBlockZ()>>4)<<32)|Integer.toUnsignedLong(cp.getMinBlockX()>>4);
        var positions=inChunk.get(id);
        if(positions!=null)for(var p:List.copyOf(positions))stateChanged(p,chunk.getBlockState(p));
    }
    void write(DataOutputStream out)throws IOException {
        out.writeInt(entries.size());
        for(var p:entries) {
            WireMap.port(out,p.first.port);WireMap.port(out,p.last.port);
            out.writeByte(p.first.domain.ordinal());out.writeByte(p.first.color);out.writeByte(p.path.size());
            for(var pos:p.path)out.writeLong(pos.asLong());
            out.writeShort(p.states.size());
            for(var e:p.states.entrySet()){out.writeLong(e.getKey().asLong());out.writeUTF(e.getValue());}
        }
    }
    void read(DataInputStream in,WireMap installed,Map<WireMap.Port,WireMap.Port> legacyPorts)throws IOException {
        int count=in.readInt();
        if(count<0||count>LIMIT)throw new IOException("Invalid proof count");
        for(int i=0;i<count;i++) {
            var start=WireMap.port(in);var end=WireMap.port(in);var domain=WireMap.domain(in);
            int color=in.readUnsignedByte(),size=in.readUnsignedByte();
            if(color>15||size<1||size>128||start.equals(end))throw new IOException("Invalid cable proof");
            var path=new ArrayList<BlockPos>();var prior=start.pos();
            for(int n=0;n<size;n++){
                var pos=BlockPos.of(in.readLong());
                if(prior.distManhattan(pos)!=1 || path.contains(pos) || installed.cell(pos,domain,color)==null)throw new IOException("Invalid certified route");
                path.add(pos);prior=pos;
            }
            if(prior.distManhattan(end.pos())!=1)throw new IOException("Invalid certified endpoint");
            var proof=new Proof(new Key(start,domain,color),new Key(end,domain,color),path,new HashMap<>());
            int states=in.readUnsignedShort();
            if(states>proof.footprint.size())throw new IOException("Invalid cable witnesses");
            for(int n=0;n<states;n++){
                var pos=BlockPos.of(in.readLong());var name=in.readUTF();
                if(!proof.footprint.contains(pos)||name.isEmpty()||name.length()>2048||proof.states.put(pos,name)!=null)
                    throw new IOException("Invalid cable support");
            }
            if(!proof.states.keySet().containsAll(path) || !proof.states.containsKey(start.pos()) || !proof.states.containsKey(end.pos()))
                throw new IOException("Incomplete cable witnesses");
            var first=legacyPorts.getOrDefault(start,start);var last=legacyPorts.getOrDefault(end,end);
            if(first!=null && last!=null)put(new Proof(new Key(first,domain,color),new Key(last,domain,color),path,proof.states));
        }
    }
}
