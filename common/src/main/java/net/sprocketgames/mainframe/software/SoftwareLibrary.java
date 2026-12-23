package net.sprocketgames.mainframe.software;

import java.io.*;
import java.util.*;

/** Visor backups share the platter with its data partition. */
public final class SoftwareLibrary {
    private static final int MAGIC=0x4d464c31;
    private final Map<String,Integer> entries=new LinkedHashMap<>();
    static final int BACKUP_MB=64;
    private static String backup(UUID player){return "@"+player;}
    boolean backedUp(UUID player){return entries.containsKey(backup(player));}
    void backupSpace(UUID player){entries.put(backup(player),BACKUP_MB);}
    public int size(){return entries.values().stream().mapToInt(Integer::intValue).sum();}
    public boolean empty(){return entries.isEmpty();}

    public byte[] write(byte[] data){
        if(empty())return data;
        try{
            var bytes=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(bytes)){
                out.writeInt(MAGIC);
                out.writeInt(entries.size());
                for(var e:entries.entrySet()){out.writeUTF(e.getKey());out.writeInt(e.getValue());}
                out.writeUTF("");
                out.write(data);
            }
            return bytes.toByteArray();
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    public byte[] read(byte[] data){
        entries.clear();
        if(data.length<4 || java.nio.ByteBuffer.wrap(data).getInt()!=MAGIC)return data;
        try(var in=new DataInputStream(new ByteArrayInputStream(data))){
            in.readInt();
            int count=in.readInt();
            if(count<0 || count>128)throw new IOException();
            for(int i=0;i<count;i++){
                String id=in.readUTF();int mb=in.readInt();
                if(id.length()>64 || mb<=0 || mb>1024 || entries.put(id,mb)!=null)throw new IOException();
            }
            // Skip the retired job header so the following partition stays byte-for-byte intact.
            if(!in.readUTF().isEmpty()){
                in.readUTF();
                in.readLong();
                in.readInt();
            }
            entries.keySet().removeIf(id->!id.startsWith("@"));
            return in.readAllBytes();
        }catch(IOException e){throw new IllegalArgumentException(e);}
    }
}
