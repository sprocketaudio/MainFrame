package net.sprocketgames.mainframe.hardware;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.AddressBook;
import net.sprocketgames.mainframe.core.ProgramBook;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.core.DeviceLinks;
import net.sprocketgames.mainframe.runtime.WiredDevice;

public abstract class CpuEntity extends BlockEntity implements net.sprocketgames.mainframe.runtime.ControlEndpoint {
    public final ControlRoomLibrary controlRoom=new ControlRoomLibrary();
    private UUID id = UUID.randomUUID();
    private UUID owner;
    int guideLayout = BoardLayout.COMPACT.ordinal();
    int guideOrientation = net.minecraft.core.Direction.SOUTH.ordinal();

    void restoreGuide(int layout, int orientation) {
        guideLayout = Math.clamp(layout, 0, BoardLayout.values().length - 1);
        guideOrientation = orientation >= 2 && orientation <= 5 ? orientation : net.minecraft.core.Direction.SOUTH.ordinal();
    }

    private HardwareSurvey.Result formation;
    private final AddressBook addresses = new AddressBook();
    private final DeviceLinks links=new DeviceLinks();
    private ProgramBook programs = new ProgramBook();
    private byte[] unrecognized;
    private static final HistoryLog NO_DRIVE=HistoryLog.unavailable();
    private final DriveMounts mounts=new DriveMounts(this);

    protected CpuEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    public final UUID computerId() { return id; }
    @Override public final UUID deviceId() { return id; }
    @Override public final AddressBook addressBook() { return addresses; }
    @Override public final DeviceLinks links() {return links;}
    @Override public final java.util.Set<net.sprocketgames.mainframe.core.StarterRule.Input> measurements(UUID actor) {
        return net.sprocketgames.mainframe.runtime.HubMembers.inputs(this,actor);
    }
    @Override public final net.sprocketgames.mainframe.core.StarterRule.Reading readMeasurement(UUID actor,net.sprocketgames.mainframe.core.StarterRule.Input input,String resource) {
        return net.sprocketgames.mainframe.runtime.HubMembers.sample(this,actor,input,resource);
    }
    @Override public final net.sprocketgames.mainframe.core.StarterRule.Reading readMeasurement(UUID actor,net.sprocketgames.mainframe.core.StarterRule.Input input) {
        return net.sprocketgames.mainframe.runtime.HubMembers.sample(this,actor,input);
    }
    @Override public final boolean controlOutput(UUID actor,UUID source,boolean on) {
        return net.sprocketgames.mainframe.runtime.HubMembers.command(this,actor,source,on);
    }
    @Override public final boolean manualOutput(UUID actor,UUID source,boolean active){
        return net.sprocketgames.mainframe.runtime.HubMembers.command(this,actor,source,active,null,true);
    }
    @Override public final boolean canAct(UUID actor) { return net.sprocketgames.mainframe.runtime.HubMembers.canAct(this,actor); }
    @Override public final int profileSupport(UUID actor) { return net.sprocketgames.mainframe.runtime.HubMembers.profileSupport(this,actor); }
    @Override public final boolean controlProfile(UUID actor,UUID source,boolean on,net.sprocketgames.mainframe.core.TransferProfile profile) {
        return net.sprocketgames.mainframe.runtime.HubMembers.command(this,actor,source,on,profile);
    }
    @Override public final void releaseOutput(UUID source) {net.sprocketgames.mainframe.runtime.HubMembers.release(this,source);}
    public final long scheduleVersion(){return mounts.schedule().revision();}
    public final HistoryLog loggingSettings(){return mounts.schedule();}
    public final java.util.List<HistoryLog.Channel> recordingChannels(){return mounts.schedule().channels();}
    public final ProgramBook programs() { return programs; }
    public final net.sprocketgames.mainframe.core.RecordingPool recordingPool(UUID actor){return mounts.pool(actor);}
    public final net.sprocketgames.mainframe.core.RecordingStore history(){return history(owner);}
    public final net.sprocketgames.mainframe.core.RecordingStore history(UUID actor){var pool=mounts.pool(actor);return pool==null?NO_DRIVE:pool;}
    public final int storageCapacity(){return storageCapacity(owner);}
    public final int storageCapacity(UUID actor){var pool=mounts.pool(actor);return pool==null?0:pool.capacity();}
    protected final byte[] recordingSchedule(){return mounts.scheduleBytes();}
    protected final void restoreSchedule(byte[] bytes){mounts.loadSchedule(bytes);}
    protected final byte[] legacyHistory(){return mounts.pending();}
    protected final void restoreDrives(byte[] legacy){mounts.restore(legacy);}
    public final boolean readable() { return unrecognized == null; }
    protected final byte[] configurationBytes() { return readable() ? programs.bytes(false) : unrecognized; }
    protected final void restoreConfiguration(byte[] bytes) {
        programs = new ProgramBook();
        unrecognized = null;
        if (bytes.length == 0) return;
        try { programs = ProgramBook.decode(bytes,false); }
        catch (IllegalArgumentException e) { unrecognized = bytes; }
    }
    public final UUID ownerId() { return owner; }
    public final HardwareSurvey.Result formation() { return formation; }

    protected final void restoreIdentity(UUID savedId, UUID savedOwner) {
        id = savedId == null ? UUID.randomUUID() : savedId;
        owner = savedOwner;
    }

    final void placed(UUID placer) {
        if(level instanceof ServerLevel)CpuLifecycle.remove(this);
        id = UUID.randomUUID();
        owner = placer;
        programs=new ProgramBook(); unrecognized=null; addressBook().restore(""); links.clear(); restoreDrives(new byte[0]);restoreSchedule(new byte[0]);
        getPersistentData().remove("temperature");
        getPersistentData().remove("thermalCells");
        setChanged();
        if (level instanceof ServerLevel && HardwareBlocks.isControl(getBlockState().getBlock())) CpuLifecycle.queue(this);
    }

    final void setFormation(HardwareSurvey.Result result) { formation = result; mounts.formation(result); }
    @Override public void onLoad() {
        super.onLoad();
        if(level instanceof ServerLevel && (NetworkHardware.kind(getBlockState().getBlock())==net.sprocketgames.mainframe.runtime.WiredNetwork.Node.ROUTER
                || NetworkHardware.kind(getBlockState().getBlock())==net.sprocketgames.mainframe.runtime.WiredNetwork.Node.BRIDGE))
            net.sprocketgames.mainframe.runtime.AdvancedNetwork.seenRadio();
        if (level instanceof ServerLevel && owner != null && HardwareBlocks.isControl(getBlockState().getBlock())) CpuLifecycle.queue(this);
    }
    @Override public void setRemoved() {
        net.sprocketgames.mainframe.runtime.HubMembers.unload(this);
        if (level instanceof ServerLevel) CpuLifecycle.remove(this);
        super.setRemoved();
    }
    @Override public void onChunkUnloaded() {
        net.sprocketgames.mainframe.runtime.HubMembers.unload(this);
        if (level instanceof ServerLevel) CpuLifecycle.remove(this);
        super.onChunkUnloaded();
    }
}
