package net.sprocketgames.basecontrol.hardware;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.basecontrol.core.HistoryLog;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;

/** A platter carries its archive through block placement and removal. */
public abstract class DriveEntity extends BlockEntity {
    record Archive(UUID drive, UUID owner, UUID imported, byte[] contents) {}
    private UUID drive=UUID.randomUUID(),owner,imported;
    private boolean initialized,ejected,readable=true;
    private HistoryLog data=new HistoryLog();
    private byte[] encoded=new byte[0];
    private long encodedRevision;
    protected DriveEntity(BlockEntityType<?> type,BlockPos pos,BlockState state){
        super(type,pos,state); data.onChanged(this::setChanged);
    }
    public UUID identity(){return drive;}
    UUID owner(){return owner;}
    UUID imported(){return imported;}
    boolean initialized(){return initialized;}
    boolean ejected(){return ejected;}
    boolean allows(UUID actor){return !isRemoved() && readable && !ejected && AccessPolicy.teammate(owner,actor);}
    boolean blank(){return readable && data.empty() && imported==null;}
    HistoryLog history(){return data;}
    void place(UUID actor,Archive archive) {
        var inherited=collectComponents();
        var custom=inherited.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if(custom!=null){
            var tag=custom.copyTag();
            if(tag.contains(DriveBlock.TICKET)){
                tag.remove(DriveBlock.TICKET);
                var clean=net.minecraft.core.component.DataComponentMap.builder().addAll(inherited)
                        .set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE,null)
                        .set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                                tag.isEmpty()?null:net.minecraft.world.item.component.CustomData.of(tag));
                setComponents(clean.build());
            }
        }
        restore(archive==null?new Archive(UUID.randomUUID(),actor,null,new byte[0]):archive,true,false);
        setChanged();
    }
    void adopt(UUID cpuOwner) {if(!initialized && blank() && cpuOwner!=null){owner=cpuOwner;initialized=true;setChanged();}}
    Archive snapshot() {
        if(readable && encodedRevision!=data.revision()){encoded=data.bytes();encodedRevision=data.revision();}
        return new Archive(drive,owner,imported,encoded);
    }
    Archive eject(){
        if(ejected || owner==null)return null;
        var archive=snapshot(); ejected=true; setChanged();return archive;
    }
    void restore(Archive archive,boolean placed,boolean removed){
        drive=archive.drive==null?UUID.randomUUID():archive.drive; owner=archive.owner;imported=archive.imported;
        initialized=placed; ejected=removed; encoded=archive.contents;
        try { data=HistoryLog.decode(encoded); readable=true; }
        catch(IllegalArgumentException error){data=HistoryLog.unavailable();readable=false;}
        encodedRevision=data.revision();data.onChanged(this::setChanged);
    }
    boolean importFrom(UUID computer,byte[] bytes) {
        if(computer.equals(imported))return true;
        if(!blank())return false;
        HistoryLog archive;
        try{archive=HistoryLog.decode(bytes);}catch(IllegalArgumentException bad){return false;}
        data=archive;encoded=bytes;encodedRevision=archive.revision();imported=computer;
        data.onChanged(this::setChanged);setChanged();return true;
    }
}
