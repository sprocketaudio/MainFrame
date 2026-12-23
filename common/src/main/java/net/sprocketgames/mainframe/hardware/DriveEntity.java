package net.sprocketgames.mainframe.hardware;

import java.util.UUID;
import net.sprocketgames.mainframe.core.SignaturePlatter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** A platter carries its archive through block placement and removal. */
public abstract class DriveEntity extends BlockEntity {
    record Archive(UUID drive, UUID owner, UUID imported, byte[] contents) {}
    private UUID drive=UUID.randomUUID(),owner,imported;
    private boolean initialized,ejected,readable=true;
    private HistoryLog data=new HistoryLog();
    private byte[] encoded=new byte[0];
    private long encodedRevision;
    private SignaturePlatter signatures;
    private UUID legacyResearchOwner;
    private boolean signatureDirty;
    public boolean mining(){return signatures!=null && !signatures.biological();}
    public boolean biological(){return signatures!=null && signatures.biological();}
    public net.sprocketgames.mainframe.core.StorageUsage.Assignment assignment() {
        if(biological())return net.sprocketgames.mainframe.core.StorageUsage.Assignment.BIOLOGICAL;
        return mining() ? net.sprocketgames.mainframe.core.StorageUsage.Assignment.MINING
                : net.sprocketgames.mainframe.core.StorageUsage.Assignment.REPORTING;
    }
    private final net.sprocketgames.mainframe.software.SoftwareLibrary software=new net.sprocketgames.mainframe.software.SoftwareLibrary();
    public net.sprocketgames.mainframe.software.SoftwareLibrary software(){return software;}
    public int usedMb(){return software.size()+partitionUsedMb();}
    public int partitionUsedMb(){return signatures!=null?signatures.used():data.count();}
    public boolean canInstall(int mb){
        return readable && !ejected && mb>0 && usedMb()+mb<SignaturePlatter.CAPACITY && (signatures==null || !signatures.reserved());
    }
    public void softwareChanged(){
        if(signatures!=null)signatures.reserveSoftware(software.size());
        else data.reserveSoftware(software.size());
        DriveMounts.changed(this);
        setChanged();
    }
    SignaturePlatter signatures(){return signatures;}
    void signaturesChanged(){signatureDirty=true;setChanged();}
    @Override public void onLoad(){
        super.onLoad();
        if(getLevel() instanceof net.minecraft.server.level.ServerLevel && signatures!=null)
            MiningCatalogue.upgradeWhenReady(this);
    }
    void upgradeSignatures(){
        if(!(getLevel() instanceof net.minecraft.server.level.ServerLevel world) || signatures==null
                || !SignaturePlatter.legacyEncoding(encoded))return;
        var ids=signatures.items();
        MiningCatalogue.retainLegacyStock(world,ids);
        MaterialWorldState.at(world).credit(legacyResearchOwner,ids);
        signaturesChanged();
    }
    @Override public void setRemoved() {
        super.setRemoved();
        DriveMounts.changed(this);
    }
    boolean partition(boolean mining,boolean clear){
        return partition(mining,false,clear);
    }
    boolean partition(boolean mining,boolean biological,boolean clear){
        if(!readable || ejected || signatures!=null && signatures.reserved() || !clear && partitionUsedMb()!=0)return false;
        signatures=mining || biological?new SignaturePlatter(biological):null;
        data=new HistoryLog();data.onChanged(this::setChanged);
        encoded=new byte[0];encodedRevision=data.revision();
        softwareChanged();signaturesChanged();DriveMounts.changed(this);return true;
    }
    protected DriveEntity(BlockEntityType<?> type,BlockPos pos,BlockState state){
        super(type,pos,state); data.onChanged(this::setChanged);
    }
    public UUID identity(){return drive;}
    public String displayName(CpuEntity cpu){
        String label=net.minecraft.network.chat.Component.translatable("mainframe.hardware.ui.assembly.platter").getString();
        return AssemblyIdentity.deviceName(cpu,"platter",drive,label);
    }
    UUID owner(){return owner;}
    UUID imported(){return imported;}
    boolean initialized(){return initialized;}
    boolean ejected(){return ejected;}
    public boolean allows(UUID actor){return !isRemoved() && readable && !ejected && AccessPolicy.canUse(owner,actor);}
    boolean blank(){return readable && software.empty() && signatures==null && data.empty() && imported==null;}
    boolean unownedMaterial(){return !isRemoved() && !ejected && readable && owner==null && signatures!=null;}
    HistoryLog history(){return data;}
    void place(UUID actor,Archive archive) {
        var inherited=collectComponents();
        var custom=inherited.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if(custom!=null){
            var tag=custom.copyTag();
            if(tag.contains(DriveBlock.TICKET)){
                tag.remove(DriveBlock.TICKET);
                tag.remove("platterSummary");
                var clean=net.minecraft.core.component.DataComponentMap.builder().addAll(inherited)
                        .set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE,null)
                        .set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                                tag.isEmpty()?null:net.minecraft.world.item.component.CustomData.of(tag));
                setComponents(clean.build());
            }
        }
        restore(archive==null?new Archive(UUID.randomUUID(),actor,null,new byte[0]):archive,true,false);
        if(signatures!=null)MiningCatalogue.upgradeWhenReady(this);
        setChanged();
    }
    void adopt(UUID cpuOwner) {
        if(cpuOwner!=null && (!initialized && blank() || unownedMaterial())){
            owner=cpuOwner;initialized=true;setChanged();
        }
    }
    Archive snapshot() {
        if(readable && signatures!=null && signatureDirty){encoded=signatures.bytes();signatureDirty=false;}
        if(readable && signatures==null && encodedRevision!=data.revision()){encoded=data.bytes();encodedRevision=data.revision();}
        return new Archive(drive,owner,imported,readable?software.write(encoded):encoded);
    }
    Archive eject(){
        if(ejected || owner==null)return null;
        var archive=snapshot(); ejected=true; DriveMounts.changed(this);setChanged();return archive;
    }
    void restore(Archive archive,boolean placed,boolean removed){
        drive=archive.drive==null?UUID.randomUUID():archive.drive; owner=archive.owner;imported=archive.imported;
        initialized=placed; ejected=removed; encoded=archive.contents;
        signatures=null;signatureDirty=false;legacyResearchOwner=owner;DriveMounts.changed(this);
        try {
            encoded=software.read(encoded);
            if(SignaturePlatter.encoded(encoded)){signatures=SignaturePlatter.read(encoded);data=new HistoryLog();}
            else data=HistoryLog.decode(encoded);
            if(signatures!=null)signatures.reserveSoftware(software.size());
            else data.reserveSoftware(software.size());
            readable=true;
        }
        catch(IllegalArgumentException error){encoded=archive.contents;data=HistoryLog.unavailable();readable=false;}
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
