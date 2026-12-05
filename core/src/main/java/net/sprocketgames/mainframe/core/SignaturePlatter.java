package net.sprocketgames.mainframe.core;

import java.io.*;
import java.util.*;

/** Lots with the same item and original size share a counter on this physical platter. */
public final class SignaturePlatter {
    private static final int MAGIC = 0x4d465331;
    public static final int CAPACITY = RecordingPool.PER_PLATTER * ComputingResources.RECORD_MB;
    private final Map<String,TreeMap<Integer,Integer>> lots = new TreeMap<>();
    private int used;

    public int used() { return used; }
    public int free() { return CAPACITY-used; }
    public int count(String item) {
        var sizes=lots.get(item);
        return sizes==null?0:sizes.values().stream().mapToInt(Integer::intValue).sum();
    }
    public Set<String> items() { return Collections.unmodifiableSet(lots.keySet()); }
    public boolean add(String item,int size) {
        if (size<1 || size>free()) return false;
        lots.computeIfAbsent(item,k->new TreeMap<>()).merge(size,1,Integer::sum);
        used+=size;
        return true;
    }
    public boolean take(String item) {
        var sizes=lots.get(item);
        if(sizes==null)return false;
        var lot=sizes.firstEntry();
        used-=lot.getKey();
        if(lot.getValue()==1)sizes.remove(lot.getKey());
        else sizes.put(lot.getKey(),lot.getValue()-1);
        if(sizes.isEmpty())lots.remove(item);
        return true;
    }
    public static boolean encoded(byte[] bytes) {
        return bytes.length>=4 && java.nio.ByteBuffer.wrap(bytes).getInt()==MAGIC;
    }
    public byte[] bytes() {
        try {
            var buffer=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(buffer)){
                out.writeInt(MAGIC);out.writeInt(lots.size());
                for(var entry:lots.entrySet()){
                    out.writeUTF(entry.getKey());out.writeInt(entry.getValue().size());
                    for(var lot:entry.getValue().entrySet()){out.writeInt(lot.getKey());out.writeInt(lot.getValue());}
                }
            }
            return buffer.toByteArray();
        } catch(IOException e){throw new IllegalStateException(e);}
    }
    public static SignaturePlatter read(byte[] bytes) {
        var disk=new SignaturePlatter();
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=MAGIC)throw new IOException();
            int kinds=in.readInt();
            if(kinds<0 || kinds>CAPACITY)throw new IOException();
            for(int i=0;i<kinds;i++){
                String item=in.readUTF();
                int n=in.readInt();
                if(item.isEmpty() || item.length()>256 || disk.lots.containsKey(item) || n<1 || n>CAPACITY)throw new IOException();
                var sizes=new TreeMap<Integer,Integer>();
                for(int j=0;j<n;j++){
                    int size=in.readInt(),count=in.readInt();
                    long cost=(long)size*count;
                    if(size<1 || count<1 || cost>disk.free() || sizes.put(size,count)!=null)throw new IOException();
                    disk.used+=(int)cost;
                }
                disk.lots.put(item,sizes);
            }
            if(in.available()!=0)throw new IOException();
            return disk;
        }catch(IOException bad){throw new IllegalArgumentException("Invalid signature platter",bad);}
    }
}
