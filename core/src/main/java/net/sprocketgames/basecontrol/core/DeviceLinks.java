package net.sprocketgames.basecontrol.core;

import java.io.*;
import java.util.*;

/** Both ends must still name one another before an installed link can carry control. */
public final class DeviceLinks {
    public enum Kind { RADIO, ROUTER, BRIDGE }
    public record Peer(String dimension,long pos,UUID device,Kind kind) {
        public Peer {
            if (dimension.isBlank() || dimension.length()>160 || dimension.indexOf('|')>=0) throw new IllegalArgumentException("Invalid dimension");
            Objects.requireNonNull(device);Objects.requireNonNull(kind);
        }
    }
    private final Map<UUID,Peer> peers=new LinkedHashMap<>();
    private boolean master;
    public Collection<Peer> all() {return List.copyOf(peers.values());}
    public boolean contains(UUID id) {return peers.containsKey(id);}
    public boolean pairedRadio() {return peers.values().stream().anyMatch(p->p.kind()==Kind.RADIO);}
    public int size(){return peers.size();}
    public boolean master(){return master;}
    public void master(boolean value){master=value;}
    public boolean put(Peer p,int limit) {
        if (!peers.containsKey(p.device()) && peers.size()>=Math.min(16,limit)) return false;
        peers.put(p.device(),p);return true;
    }
    public void remove(UUID id){peers.remove(id);}
    public void clear(){peers.clear();master=false;}
    public byte[] bytes(){
        try {
            var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){
                out.writeByte(1);out.writeBoolean(master);out.writeByte(peers.size());
                for(var p:peers.values()){out.writeUTF(p.dimension());out.writeLong(p.pos());out.writeLong(p.device().getMostSignificantBits());
                    out.writeLong(p.device().getLeastSignificantBits());out.writeUTF(p.kind().name());}
            }return bytes.toByteArray();
        }catch(IOException impossible){throw new IllegalStateException(impossible);}
    }
    public void restore(byte[] bytes){
        clear(); if(bytes.length==0 || bytes.length>8192)return;
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readUnsignedByte()!=1)return;
            boolean priority=in.readBoolean();int count=in.readUnsignedByte();if(count>16)return;
            Map<UUID,Peer> found=new LinkedHashMap<>();
            for(int i=0;i<count;i++){var p=new Peer(in.readUTF(),in.readLong(),new UUID(in.readLong(),in.readLong()),Kind.valueOf(in.readUTF()));
                if(found.put(p.device(),p)!=null)return;}
            if(in.read()!=-1)return;peers.putAll(found);master=priority;
        }catch(IOException|IllegalArgumentException ignored){clear();}
    }
}
