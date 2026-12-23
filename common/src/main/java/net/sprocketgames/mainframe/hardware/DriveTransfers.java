package net.sprocketgames.mainframe.hardware;

import java.io.*;
import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** A dropped controller carries a single-use receipt. Its private contents stay on the server until placement. */
final class DriveTransfers {
    private final Map<UUID,DriveEntity.Archive> inventory=new HashMap<>();
    private final Map<UUID,UUID> migrations=new HashMap<>();
    private final Runnable dirty;
    private byte[] unrecognized;
    DriveTransfers(Runnable dirty){this.dirty=dirty;}
    boolean readable(){return unrecognized==null;}
    DriveEntity.Archive peek(UUID token){return inventory.get(token);}
    DriveEntity.Archive take(UUID token,UUID actor){
        var a=inventory.get(token);
        if(a==null || !AccessPolicy.canUse(a.owner(),actor))return null;
        inventory.remove(token);dirty.run();return a;
    }
    void returnToItem(UUID token,DriveEntity.Archive archive){
        if(inventory.putIfAbsent(token,archive)!=null)throw new IllegalStateException("Duplicate drive receipt");
        dirty.run();
    }
    private UUID stash(DriveEntity.Archive a){
        UUID key=UUID.randomUUID();inventory.put(key,a);dirty.run();return key;
    }
    UUID assignment(UUID cpu){return migrations.get(cpu);}
    void assign(UUID cpu,UUID disk){migrations.putIfAbsent(cpu,disk);dirty.run();}
    static void dropped(BlockDropsEvent e){
        if(e.isCanceled() || !(e.getBlockEntity() instanceof DriveEntity drive)
                || e.getBreaker() instanceof ServerPlayer player && player.getAbilities().instabuild)return;
        if(drive.blank() && HardwareBlocks.part(drive.getBlockState())!=net.sprocketgames.mainframe.core.HardwareSurvey.Part.DRIVE_PLATTER)return;
        var store=DriveTransit.at(e.getLevel());
        if(!store.readable())return;
        for(var dropped:List.copyOf(e.getDrops())){
            var stack=dropped.getItem();
            if(stack.getItem()!=drive.getBlockState().getBlock().asItem() || stack.isEmpty())continue;
            var archive=drive.eject();
            if(archive==null)return;
            UUID token=store.stash(archive);
            boolean extra=stack.getCount()>1;
            ItemStack transfer=extra?stack.split(1):stack;
            transfer.remove(DataComponents.BLOCK_ENTITY_DATA);
            transfer.set(DataComponents.MAX_STACK_SIZE,1);
            CustomData.update(DataComponents.CUSTOM_DATA,transfer,tag->{
                tag.putString(DriveBlock.TICKET,token.toString());
                tag.putString("platterSummary",(drive.biological()?"Biological Data":drive.mining()?"Material Data":"Reporting")+" · "+drive.usedMb()+" / "+net.sprocketgames.mainframe.core.SignaturePlatter.CAPACITY+" MB");
            });
            if(extra)e.getDrops().add(new ItemEntity(e.getLevel(),dropped.getX(),dropped.getY(),dropped.getZ(),transfer));
            else dropped.setItem(transfer);
            return;
        }
    }
    byte[] bytes(){
        if(unrecognized!=null)return unrecognized;
        try{
            var buffer=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(buffer)){
                out.writeInt(1);out.writeInt(migrations.size());
                for(var e:migrations.entrySet()){uuid(out,e.getKey());uuid(out,e.getValue());}
                out.writeInt(inventory.size());
                for(var e:inventory.entrySet()){
                    var a=e.getValue();uuid(out,e.getKey());uuid(out,a.drive());uuid(out,a.owner());
                    out.writeBoolean(a.imported()!=null);if(a.imported()!=null)uuid(out,a.imported());
                    out.writeInt(a.contents().length);out.write(a.contents());
                }
            }
            return buffer.toByteArray();
        }catch(IOException impossible){throw new IllegalStateException(impossible);}
    }
    void load(byte[] bytes){
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=1)throw new IOException("Unsupported drive transfer version");
            int migrations=count(in,bytes.length);
            for(int i=0;i<migrations;i++)this.migrations.put(uuid(in),uuid(in));
            int receipts=count(in,bytes.length);
            for(int i=0;i<receipts;i++){
                var token=uuid(in);var disk=uuid(in);var owner=uuid(in);var imported=in.readBoolean()?uuid(in):null;
                int len=in.readInt();if(len<0 || len>8*1024*1024 || len>in.available())throw new IOException("Invalid archive size");
                if(inventory.putIfAbsent(token,new DriveEntity.Archive(disk,owner,imported,in.readNBytes(len)))!=null)throw new IOException("Duplicate receipt");
            }
            if(in.available()!=0)throw new IOException("Extra transfer data");
        }catch(IOException invalid){inventory.clear();migrations.clear();unrecognized=bytes;com.mojang.logging.LogUtils.getLogger().warn("Cannot read drive transfers",invalid);}
    }
    private static int count(DataInputStream in,int bytes)throws IOException {int n=in.readInt();if(n<0 || n>bytes/32)throw new IOException("Invalid drive count");return n;}
    private static void uuid(DataOutputStream out,UUID id)throws IOException{out.writeLong(id.getMostSignificantBits());out.writeLong(id.getLeastSignificantBits());}
    private static UUID uuid(DataInputStream in)throws IOException{return new UUID(in.readLong(),in.readLong());}
}
