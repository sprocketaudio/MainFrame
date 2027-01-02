package net.sprocketgames.mainframe.platform;

import net.sprocketgames.mainframe.hardware.InstrumentTargets;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.StarterController;
import net.sprocketgames.mainframe.runtime.ControlEndpoint;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

public final class DeviceEntity extends BlockEntity implements ControlEndpoint, MenuProvider,
        net.sprocketgames.mainframe.runtime.ConfiguredPort, net.sprocketgames.mainframe.runtime.PoweredStarter,
        net.sprocketgames.mainframe.runtime.PeripheralSettings.Proximity {
    private final net.sprocketgames.mainframe.core.PlayerDetectionRange detection =
            new net.sprocketgames.mainframe.core.PlayerDetectionRange();
    @Override public net.sprocketgames.mainframe.core.PlayerDetectionRange playerDetectionRange(){return detection;}
    @Override public boolean supportsPlayerDetection(){return getBlockState().is(Mainframe.SENSOR.get());}
    static final String POWER_KEY="mainframe_starter_fe";
    private final net.sprocketgames.mainframe.core.StarterPower starterPower=new net.sprocketgames.mainframe.core.StarterPower();
    private boolean migratePower;
    private StarterEnergy inputEnergy;
    @Override public net.sprocketgames.mainframe.core.StarterPower starterPower() { return starterPower; }
    StarterEnergy inputEnergy() {
        if (inputEnergy==null) inputEnergy=new StarterEnergy(this);
        return inputEnergy;
    }
    private UUID identity = UUID.randomUUID();
    private UUID owner;
    private final net.sprocketgames.mainframe.core.DeviceLinks peers = new net.sprocketgames.mainframe.core.DeviceLinks();
    public net.sprocketgames.mainframe.core.DeviceLinks links() { return peers; }
    private final net.sprocketgames.mainframe.core.AddressBook addresses = new net.sprocketgames.mainframe.core.AddressBook();
    final StarterController controller = new StarterController();
    boolean supportedFormat = true;
    boolean controlled;
    final net.sprocketgames.mainframe.core.PortLimits limits = new net.sprocketgames.mainframe.core.PortLimits();
    boolean forwarding;
    final InterfacePorts.Flow items = new InterfacePorts.Flow();
    final InterfacePorts.Flow fluids = new InterfacePorts.Flow();
    final InterfacePorts.Flow energy = new InterfacePorts.Flow();
    private UUID commandSource;
    private UUID commandActor;
    private BlockPos commandActuator;
    private long expires;
    private boolean powered;
    private boolean unloading;
    ControlEndpoint previousOutput;
    boolean routedOutput;
    DeviceEntity previousGate;
    net.sprocketgames.mainframe.runtime.StarterNetwork network;
    long networkRevision = -1;
    long lastEdit = Long.MIN_VALUE;

    DeviceEntity(BlockPos pos, BlockState state) { super(Mainframe.DEVICE.get(), pos, state); }
    private StarterRule.Input monitored;
    @Override public StarterRule.Input monitoredInput(){return monitored;}
    @Override public void monitoredInput(StarterRule.Input input){
        if(monitored!=input){monitored=input;setChanged();}
    }
    private void restoreMonitoring(String saved){
        monitored=null;
        if(!saved.isEmpty())try{monitored=StarterRule.Input.valueOf(saved);}catch(IllegalArgumentException ignored){}
    }
    private final net.sprocketgames.mainframe.runtime.DeviceName peripheralName=new net.sprocketgames.mainframe.runtime.DeviceName();

    @Override public net.sprocketgames.mainframe.runtime.DeviceName peripheralName(){
        return getBlockState().is(Mainframe.SENSOR.get()) || getBlockState().is(Mainframe.ACTUATOR.get())?peripheralName:null;
    }

    private void numberPeripheral(ServerLevel world){
        if(peripheralName()!=null)
            peripheralName.ensureNumber(world,getBlockState().is(Mainframe.SENSOR.get())?"sensor":"actuator",this::setChanged);
    }

    @Override public UUID deviceId() { return identity; }
    @Override public UUID ownerId() { return owner; }
    @Override public java.util.Set<StarterRule.Input> measurements(UUID actor) {
        if(!getBlockState().is(Mainframe.SENSOR.get()) || !permits(actor) || !(level instanceof ServerLevel world))return java.util.Set.of();
        var face=getBlockState().getValue(PeripheralBlock.FACING);
        return inspectFace(world,worldPosition.relative(face.getOpposite()),face,actor);
    }
    static java.util.Set<StarterRule.Input> inspectFace(ServerLevel world,BlockPos target,net.minecraft.core.Direction face,UUID actor) {
        if(!AccessPolicy.allowed(world,target,actor) || world.isEmptyBlock(target))return java.util.Set.of();
        if(world.getBlockEntity(target) instanceof net.sprocketgames.mainframe.runtime.WiredDevice owned &&
                !AccessPolicy.canUse(owned.ownerId(),actor))return java.util.Set.of();
        var state=world.getBlockState(target);
        if(InstrumentTargets.managed(state))return java.util.Set.of();
        if(state.is(Mainframe.INTERFACE.get()))return net.sprocketgames.mainframe.runtime.PortProbe.measurements(world,target,actor);
        var inputs = java.util.EnumSet.of(StarterRule.Input.PLAYER_NEARBY,StarterRule.Input.REDSTONE_INPUT);
        net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.discover(world,target,actor,inputs);
        net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.discover(world,target,actor,inputs);
        if (world.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK,target,face)!=null)inputs.add(StarterRule.Input.ITEM_COUNT);
        if (world.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Energy.BLOCK,target,face)!=null)inputs.addAll(java.util.EnumSet.of(StarterRule.Input.STORED_FE,StarterRule.Input.FE_CAPACITY,StarterRule.Input.FE_PERCENT));
        if (world.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK,target,face)!=null)inputs.addAll(java.util.EnumSet.of(StarterRule.Input.STORED_FLUID,StarterRule.Input.FLUID_CAPACITY,StarterRule.Input.FLUID_PERCENT));
        if (net.sprocketgames.mainframe.runtime.AeStock.supports(world,target,face,actor)) inputs.add(StarterRule.Input.AE2_MONITOR_ITEMS);
        return inputs;
    }
    @Override public boolean inspectionVisible(UUID actor){
        if(!(level instanceof ServerLevel world) || !permits(actor))return false;
        var state=getBlockState();
        var prop=net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
        if(!state.hasProperty(prop))return false;
        var pos=worldPosition.relative(state.getValue(prop).getOpposite());
        return world.hasChunkAt(pos) && AccessPolicy.allowed(world,pos,actor) &&
                (!(world.getBlockEntity(pos) instanceof net.sprocketgames.mainframe.runtime.WiredDevice target) ||
                        AccessPolicy.canUse(target.ownerId(),actor));
    }
    private int signalStrength;
    @Override public int inspectionSignal(){return liveOutput()?signalStrength:0;}
    @Override public boolean inspectionOpen(){return gateOpen();}
    final net.sprocketgames.mainframe.runtime.InventorySample inventorySample=new net.sprocketgames.mainframe.runtime.InventorySample();
    @Override public StarterRule.Reading readMeasurement(UUID actor, StarterRule.Input input) {
        return readMeasurement(actor,input,"");
    }
    @Override public StarterRule.Reading readMeasurement(UUID actor,StarterRule.Input input,String resource) {
        if (!getBlockState().is(Mainframe.SENSOR.get()) || !permits(actor) || !(level instanceof ServerLevel world)) return StarterRule.Reading.missing();
        var face = getBlockState().getValue(PeripheralBlock.FACING);
        var target = worldPosition.relative(face.getOpposite());
        if (!AccessPolicy.allowed(world,target,actor)) return StarterRule.Reading.missing();
        return net.sprocketgames.mainframe.runtime.PeripheralIndicator.sampled(this,actor,input,
                ComputerService.sample(world,target,face,worldPosition,input,actor,world.getGameTime(),resource,inventorySample,detection.blocks()));
    }
    @Override public boolean canAct(UUID actor) {
        if (!getBlockState().is(Mainframe.ACTUATOR.get()) || !permits(actor) || !(level instanceof ServerLevel world)) return false;
        var target=worldPosition.relative(getBlockState().getValue(PeripheralBlock.FACING).getOpposite());
        return world.hasChunkAt(target) && AccessPolicy.allowed(world,target,actor) && !world.isEmptyBlock(target)
                && !InstrumentTargets.managed(world.getBlockState(target))
                && net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.controlTarget(world,target,actor)!=null
                && (!(world.getBlockEntity(target) instanceof DeviceEntity other) || AccessPolicy.canUse(other.ownerId(),actor))
                && (!world.getBlockState(target).is(Mainframe.INTERFACE.get()) || net.sprocketgames.mainframe.runtime.PortProbe.at(world,target,actor)!=null);
    }
    @Override public int profileSupport(UUID actor) {
        if(!canAct(actor)) return 0;
        var world=(ServerLevel)level;
        var target=worldPosition.relative(getBlockState().getValue(PeripheralBlock.FACING).getOpposite());
        if(net.sprocketgames.mainframe.runtime.PortProbe.at(world,target,actor)==null) return 0;
        var side=world.getBlockState(target).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
        var destination=target.relative(side.getOpposite());
        return world.hasChunkAt(destination) && world.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK,destination,side)!=null?2:1;
    }
    @Override public boolean controlOutput(UUID actor, UUID computer, boolean active) {
        return controlSignal(actor,computer,active?15:0);
    }
    @Override public boolean controlSignal(UUID actor,UUID computer,int strength){
        return applyOutput(actor,computer,strength,null,false);
    }
    @Override public boolean manualOutput(UUID actor,UUID computer,boolean active){
        return applyOutput(actor,computer,active?15:0,null,true);
    }
    @Override public boolean controlProfile(UUID actor,UUID computer,boolean active,net.sprocketgames.mainframe.core.TransferProfile profile) {
        return applyOutput(actor,computer,active?15:0,profile,false);
    }
    private boolean applyOutput(UUID actor,UUID computer,int strength,net.sprocketgames.mainframe.core.TransferProfile profile,boolean manual){
        boolean active=strength>0;
        if (!canAct(actor) || !(level instanceof ServerLevel world)) {
            releaseOutput(computer);
            return false;
        }
        var target = worldPosition.relative(getBlockState().getValue(PeripheralBlock.FACING).getOpposite());
        var gate = world.getBlockEntity(target) instanceof DeviceEntity device && device.getBlockState().is(Mainframe.INTERFACE.get()) ? device : null;
        if(manual && gate!=null){
            var current=gate.limits.command();
            profile=new net.sprocketgames.mainframe.core.TransferProfile(active,current.mode(),current.items());
        }
        if (profile!=null && (gate==null || profile.mode()!=net.sprocketgames.mainframe.core.TransferProfile.Mode.ANY && profileSupport(actor)<2)) { releaseOutput(computer); return false; }
        if (previousGate != null && previousGate != gate && !previousGate.isRemoved()) previousGate.release(computer);
        previousGate = gate;
        var previousProfile = gate == null ? null : gate.limits.command();
        if (gate != null && !gate.command(computer,profile==null ? active : profile.open())) { releaseOutput(computer); return false; }
        if (gate!=null) { gate.commandActor=manual?owner:actor; gate.commandActuator=worldPosition; gate.limits.command(profile); }
        int previousSignal = inspectionSignal();
        if (!command(computer,strength)) {
            if (gate!=null) gate.release(computer);
            return false;
        }
        var appliedProfile = gate == null ? null : gate.limits.command();
        net.sprocketgames.mainframe.hardware.ProductionTracking.control((ServerLevel) level, deviceId(),
                "actuator", strength + "/" + (appliedProfile == null ? "" : appliedProfile.open() + "/"
                        + appliedProfile.mode() + "/" + new java.util.TreeSet<>(appliedProfile.items())),
                previousSignal != inspectionSignal() || !java.util.Objects.equals(previousProfile, appliedProfile),
                manual, actor, ownerId());
        return true;
    }
    @Override public void releaseOutput(UUID computer) {
        if (previousGate != null && !previousGate.isRemoved()) previousGate.release(computer);
        release(computer);
    }
    @Override public net.sprocketgames.mainframe.core.AddressBook addressBook() { return addresses; }

    void place(UUID placer) {
        ComputerService.remove(this);
        if (getBlockState().is(Mainframe.COMPUTER.get())) net.sprocketgames.mainframe.runtime.AdvancedNetwork.forgetStarter(this);
        identity = UUID.randomUUID();
        owner = placer;
        if(level instanceof ServerLevel world){
            if(isResourcePort())portName.ensureNumber(world,this::setChanged);
            numberPeripheral(world);
        }
        controller.sensor = null;
        controller.actuator = null;
        controller.enabled = false;
        controller.fault(0);
        commandSource = null;
        commandActor = null;
        expires = 0;
        powered = false;
        network = null;
        addresses.restore("");
        starterPower.restore(0);
        migratePower=false;
        peers.clear();
        if (level instanceof ServerLevel && getBlockState().is(Mainframe.COMPUTER.get()))
            net.sprocketgames.mainframe.runtime.AdvancedNetwork.watchStarter(this);
        setChanged();
    }
    boolean permits(UUID actor) {
        return !unloading && supportedFormat && level instanceof ServerLevel server && LoadedWorld.active(server) && AccessPolicy.canUse(owner, actor)
                && AccessPolicy.allowed(server, worldPosition, actor);
    }
    boolean liveOutput() {
        return !unloading && !isRemoved() && powered && level != null && level.getGameTime() < expires;
    }
    boolean gateOpen() {
        if(!controlled)return true;
        if(!liveOutput())return false;
        try(var access=AccessPolicy.automation()){
            return level instanceof ServerLevel server
                    && net.sprocketgames.mainframe.runtime.PortProbe.at(server,worldPosition,commandActor)!=null
                    && commandActuator!=null && AccessPolicy.allowed(server,commandActuator,commandActor)
                    && server.getBlockEntity(commandActuator) instanceof DeviceEntity actuator
                    && actuator.previousGate==this && AccessPolicy.teammate(actuator.owner,commandActor);
        }
    }
    @Override public net.sprocketgames.mainframe.core.PortLimits limits() { return limits; }
    @Override public boolean isResourcePort() { return getBlockState().is(Mainframe.INTERFACE.get()); }
    private final net.sprocketgames.mainframe.runtime.ResourcePortName portName = new net.sprocketgames.mainframe.runtime.ResourcePortName();
    @Override public net.sprocketgames.mainframe.runtime.ResourcePortName portName() { return portName; }
    @Override public void takeControl() { controlled=true; setChanged(); }
    @Override public void clearControl() {
        if (!getBlockState().is(Mainframe.INTERFACE.get())) return;
        limits.command(null);
        controlled = false;
        powered = false;
        commandSource = null;
        expires = 0;
        setChanged();
    }
    private boolean command(UUID source, boolean on) {
        return command(source,on?15:0);
    }

    private boolean command(UUID source, int strength) {
        boolean on=strength>0;
        if (!(level instanceof ServerLevel server) || !supportedFormat || !isResident(server)) return false;
        if (commandSource != null && source.compareTo(commandSource)>0 && server.getGameTime() < expires) return false;
        if (getBlockState().is(Mainframe.INTERFACE.get()) && !controlled) {
            controlled = true;
            setChanged();
        }
        int previousSignal=inspectionSignal();
        signalStrength=strength;
        commandSource = source;
        expires = server.getGameTime() + 30;
        powered = on;
        if (previousSignal!=strength) notifyOutput(server);
        if (!server.getBlockTicks().hasScheduledTick(worldPosition, getBlockState().getBlock())) {
            server.scheduleTick(worldPosition,getBlockState().getBlock(),30);
        }
        return true;
    }
    void release(UUID source) {
        if (!source.equals(commandSource)) return;
        boolean changed = powered;
        powered = false;
        commandSource = null;
        commandActor = null;
        expires = 0;
        if (changed && level instanceof ServerLevel server) notifyOutput(server);
    }
    void checkLease() {
        if (!(level instanceof ServerLevel server)) return;
        if (!isResident(server)) {
            powered=false;
            commandSource=null;
            commandActor=null;
            expires=0;
            return;
        }
        if (commandSource != null && server.getGameTime() < expires) {
            server.scheduleTick(worldPosition,getBlockState().getBlock(),(int)(expires - server.getGameTime()));
            return;
        }
        powered = false;
        commandSource = null;
        commandActor = null;
        notifyOutput(server);
    }
    private boolean isResident(ServerLevel server) {
        if (unloading || isRemoved() || !LoadedWorld.active(server)) return false;
        var chunk=LoadedWorld.chunk(server,worldPosition);
        return chunk!=null && chunk.getBlockEntities().get(worldPosition)==this;
    }
    private void notifyOutput(ServerLevel server) {
        if (!getBlockState().is(Mainframe.ACTUATOR.get()) || !isResident(server)) return;
        net.sprocketgames.mainframe.runtime.PeripheralIndicator.show(this,liveOutput());
        int x=worldPosition.getX()&15,z=worldPosition.getZ()&15;
        if (x>0 && x<15 && z>0 && z<15) {
            server.updateNeighborsAt(worldPosition, getBlockState().getBlock());
            return;
        }
        var orientation=net.minecraft.world.level.redstone.ExperimentalRedstoneUtils.initialOrientation(server,null,null);
        for (var side:net.minecraft.world.level.redstone.NeighborUpdater.UPDATE_ORDER) {
            var neighbor=worldPosition.relative(side);
            var chunk=LoadedWorld.chunk(server,neighbor);
            if (chunk!=null) server.neighborChanged(chunk.getBlockState(neighbor),neighbor,getBlockState().getBlock(),
                    orientation==null?null:orientation.withFront(side),false);
        }
    }
    private void trackActuator(boolean attached){
        if(level instanceof ServerLevel world && getBlockState().is(Mainframe.ACTUATOR.get()))
            net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.actuator(world,worldPosition,
                    worldPosition.relative(getBlockState().getValue(PeripheralBlock.FACING).getOpposite()),attached);
    }
    @Override public void onLoad() {
        super.onLoad();
        unloading=false;
        if (level instanceof ServerLevel server && LoadedWorld.active(server)) {
            if (isResourcePort()) portName.ensureNumber(server, this::setChanged);
            numberPeripheral(server);
            trackActuator(true);
            if (getBlockState().is(Mainframe.COMPUTER.get())) {
                if (migratePower) { migratePower=false; setChanged(); }
                net.sprocketgames.mainframe.runtime.AdvancedNetwork.watchStarter(this);
                if (controller.enabled) ComputerService.schedule(this);
            }
            ComputerService.invalidate(server);
            if (getBlockState().is(Mainframe.ACTUATOR.get())) server.scheduleTick(worldPosition,getBlockState().getBlock(),1);
            if(getBlockState().is(Mainframe.SENSOR.get()) && getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT))
                server.scheduleTick(worldPosition,getBlockState().getBlock(),1);
        }
    }
    @Override public void setRemoved() {
        trackActuator(false);
        unloading=true;
        if (commandSource != null) releaseOutput(commandSource);
        if (level instanceof ServerLevel server) ComputerService.invalidate(server);
        ComputerService.remove(this);
        net.sprocketgames.mainframe.runtime.AdvancedNetwork.forgetStarter(this);
        super.setRemoved();
    }
    @Override public void onChunkUnloaded() {
        trackActuator(false);
        unloading=true;
        if (commandSource != null) releaseOutput(commandSource);
        if (level instanceof ServerLevel server) ComputerService.invalidate(server);
        ComputerService.remove(this);
        net.sprocketgames.mainframe.runtime.AdvancedNetwork.forgetStarter(this);
        super.onChunkUnloaded();
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        restoreMonitoring(input.getStringOr("monitoredInput",""));
        detection.restore(input.getIntOr(net.sprocketgames.mainframe.core.PlayerDetectionRange.SAVE_KEY,
                net.sprocketgames.mainframe.core.PlayerDetectionRange.DEFAULT));
        if(peripheralName()!=null)peripheralName.restore(input.getIntOr("peripheralNumber",0),
                input.getStringOr("peripheralName",""),input.getBooleanOr("peripheralNamed",false));
        input.read("links", com.mojang.serialization.Codec.BYTE_BUFFER).filter(b -> b.remaining()<=8192).ifPresent(b -> { byte[] bytes=new byte[b.remaining()]; b.get(bytes); links().restore(bytes); });
        supportedFormat = input.getIntOr("format",1) == 1;
        identity = input.read("device", UUIDUtil.CODEC).orElseGet(UUID::randomUUID);
        owner = input.read("owner", UUIDUtil.CODEC).orElse(null);
        if (getBlockState().is(Mainframe.COMPUTER.get())) {
            var charge=input.getInt(POWER_KEY);
            migratePower=supportedFormat && charge.isEmpty();
            starterPower.restore(charge.orElse(migratePower?net.sprocketgames.mainframe.core.StarterPower.CAPACITY:0),
                    input.getIntOr(net.sprocketgames.mainframe.core.StarterPower.WORK_CREDIT_KEY,0));
            String encoded = input.read("addressBook",com.mojang.serialization.Codec.BYTE_BUFFER)
                    .filter(bytes -> bytes.remaining() <= 42 * net.sprocketgames.mainframe.core.AddressBook.MAXIMUM + 1)
                    .map(bytes -> java.nio.charset.StandardCharsets.UTF_8.decode(bytes.asReadOnlyBuffer()).toString())
                    .orElseGet(() -> input.getStringOr("addresses",""));
            addresses.restore(encoded);
        }
        controller.sensor = input.read("sensor", UUIDUtil.CODEC).orElse(null);
        controller.actuator = input.read("actuator", UUIDUtil.CODEC).orElse(null);
        try {
            controller.settings = new StarterRule.Settings(StarterRule.Input.valueOf(input.getStringOr("input","PLAYER_NEARBY")),
                    StarterRule.Comparison.valueOf(input.getStringOr("comparison","AT_LEAST")),
                    input.getIntOr("threshold",1),input.getIntOr("hysteresis",0));
        } catch (IllegalArgumentException malformed) { supportedFormat = false; }
        controller.signalStrength=Math.clamp(input.getIntOr("signalStrength",15),0,15);
        controller.keepState=input.getBooleanOr("keepOutput",false);
        controller.enabled = supportedFormat && input.getBooleanOr("enabled",false);
        controlled = !supportedFormat || input.getBooleanOr("controlled",false);
        if (isResourcePort()) {
            limits.restore(input.getStringOr("portLimits",""));
            portName.restore(input.getIntOr("portNumber",0),input.getStringOr("portName",""));
        }
        powered = false;
        commandSource = null;
        expires = 0;
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if(monitored!=null)output.putString("monitoredInput",monitored.name());
        if(supportsPlayerDetection())output.putInt(net.sprocketgames.mainframe.core.PlayerDetectionRange.SAVE_KEY,detection.blocks());
        if(peripheralName()!=null){
            output.putInt("peripheralNumber",peripheralName.number());
            output.putString("peripheralName",peripheralName.custom());
            output.putBoolean("peripheralNamed",peripheralName.customised());
        }
        output.store("links", com.mojang.serialization.Codec.BYTE_BUFFER, java.nio.ByteBuffer.wrap(links().bytes()));
        output.putInt("format",supportedFormat ? 1 : -1);
        output.store("device",UUIDUtil.CODEC,identity);
        output.storeNullable("owner",UUIDUtil.CODEC,owner);
        if (getBlockState().is(Mainframe.COMPUTER.get())) {
            output.putInt(POWER_KEY,starterPower.stored());
            output.putInt(net.sprocketgames.mainframe.core.StarterPower.WORK_CREDIT_KEY,starterPower.workCredit());
            output.store("addressBook",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.charset.StandardCharsets.UTF_8.encode(addresses.encode()));
        }
        output.storeNullable("sensor",UUIDUtil.CODEC,controller.sensor);
        output.storeNullable("actuator",UUIDUtil.CODEC,controller.actuator);
        output.putString("input",controller.settings.input().name());
        output.putString("comparison",controller.settings.comparison().name());
        output.putInt("signalStrength",controller.signalStrength);
        output.putBoolean("keepOutput",controller.keepState);
        output.putInt("threshold",controller.settings.threshold());
        output.putInt("hysteresis",controller.settings.hysteresis());
        output.putBoolean("enabled",controller.enabled);
        output.putBoolean("controlled",controlled);
        if (isResourcePort()) {
            output.putString("portLimits",limits.encode());
            output.putInt("portNumber",portName.number());
            output.putString("portName",portName.custom());
        }
    }
    @Override public Component getDisplayName() { return Component.translatable("block.mainframe.basic_computer"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        if (!permits(player.getUUID())) return null;
        var route=ComputerService.route(this);
        if (route.status()==net.sprocketgames.mainframe.runtime.WiredNetwork.Status.READY && !route.valid(player.getUUID())) return null;
        return new ComputerMenu(id,inv,this,route);
    }
}
