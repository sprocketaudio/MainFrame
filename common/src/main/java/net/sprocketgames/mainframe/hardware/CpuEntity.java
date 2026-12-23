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

public abstract class CpuEntity extends BlockEntity implements net.sprocketgames.mainframe.runtime.ControlEndpoint, net.sprocketgames.mainframe.runtime.WiredDevice {
    private net.sprocketgames.mainframe.terminal.PairingSlots pairing;
    public final net.sprocketgames.mainframe.terminal.PairingSlots pairing(){
        if(pairing==null)pairing=new net.sprocketgames.mainframe.terminal.PairingSlots(this);
        return pairing;
    }
    private net.sprocketgames.mainframe.software.SoftwareBay bay;
    public final int moduleMask(){return bay==null?0:net.sprocketgames.mainframe.software.SoftwareBay.mask(this);}
    public final net.sprocketgames.mainframe.software.SoftwareBay softwareBay(){
        if(bay==null)bay=new net.sprocketgames.mainframe.software.SoftwareBay(this);
        return bay;
    }
    public final net.sprocketgames.mainframe.manufacturing.Orders orders=new net.sprocketgames.mainframe.manufacturing.Orders();
    public final ControlRoomLibrary controlRoom=new ControlRoomLibrary();
    private UUID id = UUID.randomUUID();
    private UUID owner;
    private int bridgeFrequency, bridgeNumber;
    private String bridgeLabel="";
    public final int bridgeFrequency(){return bridgeFrequency;}
    public final String bridgeLabel(){return bridgeLabel;}
    public final int bridgeNumber(){return bridgeNumber;}
    public final void bridgeSettings(String label,int frequency){bridgeLabel=label;bridgeFrequency=frequency;setChanged();}
    protected final void restoreBridge(String label,int frequency,int number){
        bridgeLabel=label;bridgeFrequency=Math.max(0,frequency);bridgeNumber=Math.max(0,number);
    }
    private void loadBridge(){
        if(level instanceof ServerLevel world && owner!=null && net.sprocketgames.mainframe.runtime.WirelessBridges.isBridge(this)){
            if(bridgeNumber==0){
                bridgeNumber=net.sprocketgames.mainframe.runtime.NativeDeviceNumbers.next(world,"wireless_bridge");
                setChanged();
            }
            net.sprocketgames.mainframe.runtime.WirelessBridges.loaded(this);
        }
    }
    int guideLayout = BoardLayout.COMPACT.ordinal();
    int guideOrientation = net.minecraft.core.Direction.SOUTH.ordinal();

    void restoreGuide(int layout, int orientation) {
        guideLayout = layout>=0 && layout<BoardLayout.values().length && BoardLayout.values()[layout].wholeComputer()
                ? layout : BoardLayout.COMPACT.ordinal();
        guideOrientation = orientation >= 2 && orientation <= 5 ? orientation : net.minecraft.core.Direction.SOUTH.ordinal();
    }

    private HardwareSurvey.Result formation;
    private final AdvancedComputer advanced;
    public final AdvancedComputer advanced(){return advanced;}
    final net.minecraft.nbt.CompoundTag hardwareNumbers = new net.minecraft.nbt.CompoundTag();
    abstract int hardwareNumber(String key);
    private final AddressBook addresses = new AddressBook();
    private final DeviceLinks links=new DeviceLinks();
    private ProgramBook programs = new ProgramBook();
    private byte[] unrecognized;
    private static final HistoryLog NO_DRIVE=HistoryLog.unavailable();
    private static final com.google.gson.Gson MONITORING=new com.google.gson.Gson();
    public final net.sprocketgames.mainframe.core.FaultTracker faults=new net.sprocketgames.mainframe.core.FaultTracker(this::setChanged);
    protected final byte[] faultBytes(){
        return MONITORING.toJson(faults.save()).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    protected final void restoreFaults(byte[] data){
        if(data.length==0)return;
        try{
            faults.restore(MONITORING.fromJson(new String(data,java.nio.charset.StandardCharsets.UTF_8),
                    net.sprocketgames.mainframe.core.FaultTracker.Saved.class));
        }catch(RuntimeException bad){
            faults.restore(null);
            com.mojang.logging.LogUtils.getLogger().warn("Invalid computer monitoring data",bad);
        }
    }
    MiningService mining=new MiningService();
    protected final byte[] miningBytes(){return mining.save();}
    protected final void restoreMining(byte[] bytes){mining.load(bytes);}
    final DriveMounts mounts=new DriveMounts(this);

    protected CpuEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); advanced=HardwareBlocks.advanced(state.getBlock())?new AdvancedComputer(this):null; }
    // Virtual endpoint keys must also resolve after restoring onto another CPU, even while unplugged.
    final java.util.Set<String> bindingPaths=new java.util.LinkedHashSet<>();
    public final UUID bindingId(String path) {
        if(bindingPaths.add(path))setChanged();
        return ComputerConfiguration.bindingId(id,path);
    }
    protected final byte[] bindingPathsData(){
        return String.join("\n",bindingPaths).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    protected final void loadBindingPaths(byte[] bytes){
        String data=new String(bytes,java.nio.charset.StandardCharsets.UTF_8);
        bindingPaths.clear();
        if(!data.isEmpty())java.util.Collections.addAll(bindingPaths,data.split("\n"));
    }
    void installConfiguration(ProgramBook book,ControlRoomLibrary library,HistoryLog schedule,MiningService settings,
                              int layout,int orientation,java.util.Set<String> paths) {
        settings.retainWorldState(mining);
        programs=book;unrecognized=null;controlRoom.replaceWith(library);mining=settings;
        mounts.installSchedule(schedule);restoreGuide(layout,orientation);
        bindingPaths.addAll(paths);
        setChanged();
    }
    public final UUID computerId() { return id; }
    public final int upgradeIssueCount(){return mining.upgradeNotes().size();}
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
    public final boolean storageAccessible(UUID actor){return mounts.online(actor);}
    public final java.util.List<DriveEntity> mountedPlatters(UUID actor){return mounts.mounted(actor);}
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

    public final void placed(UUID placer) {
        faults.restore(null);
        if(level instanceof ServerLevel)CpuLifecycle.remove(this);
        id = UUID.randomUUID();
        net.sprocketgames.mainframe.runtime.WirelessBridges.unloaded(this);
        owner = placer;
        restoreBridge("",0,0);
        loadBridge();
        programs=new ProgramBook(); unrecognized=null; addressBook().restore(""); links.clear(); restoreDrives(new byte[0]);restoreSchedule(new byte[0]);
        getPersistentData().remove("temperature");
        getPersistentData().remove("thermalCells");
        setChanged();
        if (level instanceof ServerLevel && HardwareBlocks.isControl(getBlockState().getBlock())) CpuLifecycle.queue(this);
    }

    final void setFormation(HardwareSurvey.Result result) { formation = result; mounts.formation(result); AssemblyIdentity.discover(this,result); }
    @Override public void onLoad() {
        super.onLoad();
        if(getLevel() instanceof net.minecraft.server.level.ServerLevel)MiningCatalogue.upgradeWhenReady(this);
        loadBridge();
        if(level instanceof ServerLevel && (NetworkHardware.kind(getBlockState().getBlock())==net.sprocketgames.mainframe.runtime.WiredNetwork.Node.ROUTER
                || NetworkHardware.kind(getBlockState().getBlock())==net.sprocketgames.mainframe.runtime.WiredNetwork.Node.BRIDGE))
            net.sprocketgames.mainframe.runtime.AdvancedNetwork.seenRadio();
        if (level instanceof ServerLevel && owner != null && HardwareBlocks.isControl(getBlockState().getBlock())) CpuLifecycle.queue(this);
    }
    @Override public void setRemoved() {
        net.sprocketgames.mainframe.runtime.HubMembers.unload(this);
        if (level instanceof ServerLevel) CpuLifecycle.remove(this);
        net.sprocketgames.mainframe.runtime.WirelessBridges.unloaded(this);
        super.setRemoved();
    }
    @Override public void onChunkUnloaded() {
        net.sprocketgames.mainframe.runtime.HubMembers.unload(this);
        if (level instanceof ServerLevel) CpuLifecycle.remove(this);
        net.sprocketgames.mainframe.runtime.WirelessBridges.unloaded(this);
        super.onChunkUnloaded();
    }
}
