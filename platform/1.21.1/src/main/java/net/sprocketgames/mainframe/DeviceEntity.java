package net.sprocketgames.mainframe;

import net.sprocketgames.mainframe.watch.Abilities;
import net.sprocketgames.mainframe.hardware.InstrumentTargets;
import java.util.*;
import javax.annotation.Nullable;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.runtime.*;

public final class DeviceEntity extends BlockEntity implements ControlEndpoint, ConfiguredPort, PoweredStarter,
        net.sprocketgames.mainframe.runtime.PeripheralSettings.Proximity {
    private final net.sprocketgames.mainframe.core.PlayerDetectionRange detection =
            new net.sprocketgames.mainframe.core.PlayerDetectionRange();
    @Override public net.sprocketgames.mainframe.core.PlayerDetectionRange playerDetectionRange(){return detection;}
    @Override public boolean supportsPlayerDetection(){return role()==DeviceBlock.Role.SENSOR;}
    final net.sprocketgames.mainframe.core.StarterPower power=new net.sprocketgames.mainframe.core.StarterPower();
    private boolean writeMigratedCharge;
    @Override public net.sprocketgames.mainframe.core.StarterPower starterPower() { return power; }
    private UUID id = UUID.randomUUID();
    private UUID owner;
    private final net.sprocketgames.mainframe.core.DeviceLinks peers = new net.sprocketgames.mainframe.core.DeviceLinks();
    public net.sprocketgames.mainframe.core.DeviceLinks links() { return peers; }
    final StarterController rule = new StarterController();
    StarterNetwork network;
    StarterNetwork watched;
    long networkEpoch = -1;
    private long rescan;
    private ControlEndpoint lastOutput;
    private UUID controller;
    private UUID commandActor;
    private BlockPos commandActuator;
    private DeviceEntity attachedGate;
    private long leaseUntil;
    private boolean asserted;
    private boolean controlled;
    final net.sprocketgames.mainframe.core.PortLimits limits = new net.sprocketgames.mainframe.core.PortLimits();
    private final long[] lastCommittedTransfers=new long[net.sprocketgames.mainframe.core.PortLimits.Family.values().length];
    @Override public net.sprocketgames.mainframe.core.PortLimits limits() { return limits; }
    @Override public boolean isResourcePort() { return role()==DeviceBlock.Role.INTERFACE; }
    private final net.sprocketgames.mainframe.runtime.ResourcePortName portName = new net.sprocketgames.mainframe.runtime.ResourcePortName();
    @Override public net.sprocketgames.mainframe.runtime.ResourcePortName portName() { return portName; }
    @Override public void takeControl() { controlled = true; setChanged(); }
    @Override public boolean permitsDestination(UUID actor) { return isResourcePort() && permits(actor); }
    @Override public boolean supportsChemicals() {
        return isResourcePort() && level instanceof ServerLevel server && permits(owner)
                && MachineMeasurements.hasChemicals(server,target(),facing());
    }
    @Override public String heldChemical(net.minecraft.world.item.ItemStack stack,UUID actor) {
        return MachineMeasurements.heldChemical(stack,actor);
    }
    @Override public void clearControl() {
        limits.command(null);
        controlled=false; asserted=false; controller=null; commandActor=null; leaseUntil=0; setChanged();
    }
    long nextRun;
    final net.sprocketgames.mainframe.core.AddressBook addresses = new net.sprocketgames.mainframe.core.AddressBook();
    public net.sprocketgames.mainframe.core.AddressBook addressBook() { return addresses; }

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

    @Override public UUID deviceId() { return id; }
    @Override public UUID ownerId() { return owner; }
    private boolean permits(UUID actor) {
        return level instanceof ServerLevel server && !isRemoved() && AccessPolicy.canUse(owner,actor)
                && AccessPolicy.allowed(server,worldPosition,actor) && AccessPolicy.allowed(server,target(),actor)
                && MachineMeasurements.canAccessMachine(server,target(),actor);
    }
    @Override public Set<StarterRule.Input> measurements(UUID actor) {
        if(role()!=DeviceBlock.Role.SENSOR || !permits(actor))return Set.of();
        return inspectFace((ServerLevel)level,target(),facing(),actor);
    }
    static java.util.Set<StarterRule.Input> inspectFace(ServerLevel world,BlockPos target,net.minecraft.core.Direction face,UUID actor) {
        if(!AccessPolicy.allowed(world,target,actor) || world.isEmptyBlock(target) || !MachineMeasurements.canAccessMachine(world,target,actor))return java.util.Set.of();
        if(world.getBlockEntity(target) instanceof net.sprocketgames.mainframe.runtime.WiredDevice owned &&
                !AccessPolicy.canUse(owned.ownerId(),actor))return java.util.Set.of();
        var state=world.getBlockState(target);
        if(InstrumentTargets.managed(state))return java.util.Set.of();
        if(state.is(Mainframe.INTERFACE.get()))return PortProbe.measurements(world,target,actor);
        var inputs = EnumSet.of(StarterRule.Input.PLAYER_NEARBY,StarterRule.Input.REDSTONE_INPUT);
        net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.discover(world,target,actor,inputs);
        net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.discover(world,target,actor,inputs);
        if (world.getCapability(Capabilities.ItemHandler.BLOCK,target,face)!=null) inputs.add(StarterRule.Input.ITEM_COUNT);
        if(world.getCapability(Capabilities.EnergyStorage.BLOCK,target,face)!=null) inputs.addAll(java.util.EnumSet.of(StarterRule.Input.STORED_FE,StarterRule.Input.FE_CAPACITY,StarterRule.Input.FE_PERCENT));
        if(world.getCapability(Capabilities.FluidHandler.BLOCK,target,face)!=null) inputs.addAll(java.util.EnumSet.of(StarterRule.Input.STORED_FLUID,StarterRule.Input.FLUID_CAPACITY,StarterRule.Input.FLUID_PERCENT));
        if (AeStock.supports(world,target,face,actor)) inputs.add(StarterRule.Input.AE2_MONITOR_ITEMS);
        MachineMeasurements.discover(world,target,face,actor,inputs);
        return inputs;
    }
    @Override public boolean inspectionVisible(UUID actor){
        if(!(level instanceof ServerLevel world) || !permits(actor))return false;
        var state=getBlockState();
        var prop=net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
        if(!state.hasProperty(prop))return false;
        var pos=worldPosition.relative(state.getValue(prop).getOpposite());
        return world.hasChunkAt(pos) && AccessPolicy.allowed(world,pos,actor) && MachineMeasurements.canAccessMachine(world,pos,actor) &&
                (!(world.getBlockEntity(pos) instanceof net.sprocketgames.mainframe.runtime.WiredDevice target) ||
                        AccessPolicy.canUse(target.ownerId(),actor));
    }
    private int signalStrength;
    @Override public int inspectionSignal(){return output()?signalStrength:0;}
    @Override public boolean inspectionOpen(){return accepts();}
    final net.sprocketgames.mainframe.runtime.InventorySample inventorySample=new net.sprocketgames.mainframe.runtime.InventorySample();
    @Override public StarterRule.Reading readMeasurement(UUID actor, StarterRule.Input input) {
        return readMeasurement(actor,input,"");
    }
    @Override public StarterRule.Reading readMeasurement(UUID actor,StarterRule.Input input,String resource) {
        return role() == DeviceBlock.Role.SENSOR && permits(actor) ? PeripheralIndicator.sampled(this,actor,input,sample(actor,input,resource)) : StarterRule.Reading.missing();
    }
    @Override public boolean canAct(UUID actor) {
        if (!getBlockState().is(Mainframe.ACTUATOR.get()) || !permits(actor) || !(level instanceof ServerLevel world)) return false;
        var target=target();
        return world.hasChunkAt(target) && AccessPolicy.allowed(world,target,actor) && !world.isEmptyBlock(target)
                && !InstrumentTargets.managed(world.getBlockState(target))
                && net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.controlTarget(world,target,actor)!=null
                && (!(world.getBlockEntity(target) instanceof DeviceEntity other) || AccessPolicy.canUse(other.ownerId(),actor))
                && (!world.getBlockState(target).is(Mainframe.INTERFACE.get()) || net.sprocketgames.mainframe.runtime.PortProbe.at(world,target,actor)!=null);
    }
    @Override public int profileSupport(UUID actor) {
        if(!canAct(actor)) return 0;
        var world=(ServerLevel)level;
        var target=target();
        if(net.sprocketgames.mainframe.runtime.PortProbe.at(world,target,actor)==null) return 0;
        var side=world.getBlockState(target).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
        var destination=target.relative(side.getOpposite());
        return world.hasChunkAt(destination) && world.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,destination,side)!=null?2:1;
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
        if (!canAct(actor)) {
            releaseOutput(computer); return false;
        }
        DeviceEntity gate=null;
        if (level.getBlockEntity(target()) instanceof DeviceEntity targetDevice) {
            if (!AccessPolicy.canUse(targetDevice.owner,actor)) { releaseOutput(computer); return false; }
            if (targetDevice.isResourcePort()) {
                if (!targetDevice.permits(actor)) { releaseOutput(computer); return false; }
                gate=targetDevice;
            }
        }
        if(manual && gate!=null){
            var current=gate.limits.command();
            profile=new net.sprocketgames.mainframe.core.TransferProfile(active,current.mode(),current.items());
        }
        if (profile!=null && (gate==null || profile.mode()!=net.sprocketgames.mainframe.core.TransferProfile.Mode.ANY && profileSupport(actor)<2)) { releaseOutput(computer); return false; }
        if (attachedGate!=null && attachedGate!=gate && !attachedGate.isRemoved()) attachedGate.releaseOutput(computer);
        attachedGate=gate;
        var previousProfile = gate == null ? null : gate.limits.command();
        if (gate!=null) {
            if (!gate.command(computer,profile==null ? active : profile.open())) { releaseOutput(computer); return false; }
            gate.commandActor=manual?owner:actor;
            gate.commandActuator=worldPosition;
            gate.limits.command(profile);
        }
        int previousSignal = inspectionSignal();
        if (!command(computer,strength)) {
            if (gate!=null) gate.releaseOutput(computer);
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
        if (computer.equals(controller)) {
            if (attachedGate!=null && !attachedGate.isRemoved()) attachedGate.releaseOutput(computer);
            attachedGate=null;
            controller = null;
            commandActor=null;
            leaseUntil = 0;
            boolean changed=asserted;
            asserted=false;
            if(changed && role()==DeviceBlock.Role.ACTUATOR) publishActuator(false);
        }
    }
    DeviceBlock.Role role() { return ((DeviceBlock)getBlockState().getBlock()).role; }
    Direction facing() {
        var state=getBlockState();
        return state.getValue(((DeviceBlock)state.getBlock()).facingProperty());
    }
    BlockPos target() { return worldPosition.relative(facing().getOpposite()); }

    void placed(@Nullable UUID placer) {
        id = UUID.randomUUID();
        owner = placer;
        if(level instanceof ServerLevel world){
            if(isResourcePort())portName.ensureNumber(world,this::setChanged);
            numberPeripheral(world);
        }
        rule.enabled=false; rule.fault(0); rule.sensor=null; rule.actuator=null;
        addresses.restore("");
        peers.clear();
        limits.clear(); controlled=false; attachedGate=null;
        asserted=false; leaseUntil=0; controller=null; commandActor=null;
        setChanged();
        NetworkRuntime.dirty(level);
    }

    boolean canUse(ServerPlayer player) {
        return !isRemoved() && level == player.level() && role() == DeviceBlock.Role.COMPUTER
                && Abilities.menuRange(player,getBlockPos())
                && AccessPolicy.canUse(owner, player.getUUID())
                && AccessPolicy.allowed((ServerLevel)level, worldPosition, player.getUUID());
    }

    private void trackActuator(boolean attached){
        if(level instanceof ServerLevel world && role()==DeviceBlock.Role.ACTUATOR)
            net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.actuator(world,worldPosition,
                    target(),attached);
    }
    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            if (isResourcePort()) portName.ensureNumber(server, this::setChanged);
            numberPeripheral(server);
            trackActuator(true);
            if (writeMigratedCharge) { setChanged(); writeMigratedCharge=false; }
            if (role() == DeviceBlock.Role.COMPUTER) { NetworkRuntime.add(this); AdvancedNetwork.watchStarter(this); }
            if (role() == DeviceBlock.Role.ACTUATOR) server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
            if (role()==DeviceBlock.Role.SENSOR && getBlockState().getValue(BlockStateProperties.LIT))
                server.scheduleTick(worldPosition,getBlockState().getBlock(),1);
        }
    }
    @Override public void setRemoved() {
        trackActuator(false);
        if (level instanceof ServerLevel && role() == DeviceBlock.Role.COMPUTER) {
            closeLast();
            NetworkRuntime.remove(this);
            AdvancedNetwork.forgetStarter(this);
        }
        super.setRemoved();
    }
    @Override public void onChunkUnloaded() {
        trackActuator(false);
        if (level instanceof ServerLevel && role() == DeviceBlock.Role.COMPUTER) {
            closeLast();
            NetworkRuntime.remove(this);
            AdvancedNetwork.forgetStarter(this);
        }
        asserted = false;
        controller = null;
        super.onChunkUnloaded();
    }

    boolean refresh() {
        if (!(level instanceof ServerLevel server) || owner == null) return false;
        long epoch = NetworkRuntime.epoch(server);
        if (network == null || networkEpoch != epoch || network.wiringChanged() || server.getGameTime() >= rescan) {
            network = new StarterNetwork(server, worldPosition, owner, NetworkRuntime::classify);
            network.discover();
            networkEpoch = epoch;
            rescan = server.getGameTime() + 100;
        }
        return network.valid();
    }

    ControlEndpoint endpoint(Map<UUID, BlockPos> devices, UUID key) {
        if(key==null || !devices.containsKey(key))return null;
        var candidate=network.endpoint(key,true,owner);
        return candidate!=null?candidate:network.endpoint(key,false,owner);
    }
    static boolean mayUseEndpoint(ServerLevel level,ControlEndpoint endpoint,UUID actor) {
        return endpoint instanceof BlockEntity block && !block.isRemoved() && AccessPolicy.canUse(endpoint.ownerId(),actor)
                && block.getLevel() instanceof ServerLevel actual && AccessPolicy.allowed(actual,block.getBlockPos(),actor)
                && (!(endpoint instanceof DeviceEntity device) || device.permits(actor));
    }

    void runRule() {
        if (!rule.enabled) { NetworkRuntime.unwatch(this); closeLast(); return; }
        long tick=level.getGameTime();
        if(power.availableWork(tick)==0){nextRun=tick+1;return;}
        if (spendStarterWork(1,true)==0) { rule.fault(6); NetworkRuntime.unwatch(this); closeLast(); return; }
        if (!refresh()) { rule.fault(network!=null && network.status()==WiredNetwork.Status.BRANCHED?7:4); closeLast(); return; }
        var sensor = network.endpoint(rule.sensor,true,owner);
        var actuator = network.endpoint(rule.actuator,false,owner);
        if (sensor == null || actuator == null) { rule.fault(3); closeLast(); return; }
        var server = (ServerLevel)level;
        if (!mayUseEndpoint(server,sensor,owner) || !mayUseEndpoint(server,actuator,owner)) {
            rule.fault(5); closeLast(); return;
        }
        if (lastOutput != actuator) closeLast();
        var result = rule.evaluate(sensor.readMeasurement(owner, rule.settings.input()), server.getGameTime());
        if (result == StarterRule.Result.UNAVAILABLE) { closeLast(); return; }
        boolean linked=network.linked();
        if(lastRouted!=linked)closeLast();
        int strength=rule.signal(result,actuator);
        boolean accepted=linked?AdvancedNetwork.starterCommand(this,rule.actuator,owner,strength,rule.keepState && result==StarterRule.Result.OFF):actuator.controlSignal(owner,id,strength);
        if (!accepted) { rule.fault(5); closeLast(); return; }
        if(!linked)net.sprocketgames.mainframe.hardware.MainframeMilestones.award(server,owner,net.sprocketgames.mainframe.hardware.MainframeMilestones.LOOK_NO_HANDS);
        rule.delivered(strength);
        lastRouted=linked;
        lastOutput = actuator;
        NetworkRuntime.watch(this);
    }

    boolean edit(int button, ServerPlayer actor) {
        return edit(button,actor,null);
    }
    boolean edit(int button, ServerPlayer actor, net.sprocketgames.mainframe.runtime.BasicComputerSync.Numbers numbers) {
        return edit(button,actor,numbers,null);
    }
    boolean edit(int button,ServerPlayer actor,net.sprocketgames.mainframe.runtime.BasicComputerSync.Numbers numbers,
                 net.sprocketgames.mainframe.runtime.BasicComputerSync.Selection selection){
        if (!canUse(actor)) return false;
        if (button == 6 && rule.enabled) {
            rule.enabled = false;
            rule.fault(0);
            closeLast();
            setChanged();
            return true;
        }
        if (!refresh()) return false;
        if (!network.valid(actor.getUUID())) return false;
        var sensor = network.endpoint(rule.sensor,true,actor.getUUID());
        var actuator = network.endpoint(rule.actuator,false,actor.getUUID());
        if ((sensor != null && !mayUseEndpoint((ServerLevel)level,sensor,actor.getUUID()))
                || (actuator != null && !mayUseEndpoint((ServerLevel)level,actuator,actor.getUUID()))) return false;
        var inputs=network.choices(actor.getUUID(),true).keySet();
        var outputs=network.choices(actor.getUUID(),false).keySet();
        if(button==6 && (!inputs.contains(rule.sensor) || !outputs.contains(rule.actuator)))return false;
        var supported=sensor==null ? Set.<StarterRule.Input>of() : sensor.measurements(actor.getUUID());
        boolean edited;
        if(selection!=null){
            var target=network.endpoint(selection.target(),selection.sensor(),actor.getUUID());
            edited=net.sprocketgames.mainframe.runtime.BasicComputerSync.selectable(target,actor.getUUID(),selection.sensor())
                    && (selection.sensor()?rule.selectSource(selection.target(),new ArrayList<>(inputs),target.measurements(actor.getUUID())):rule.select(false,selection.target(),new ArrayList<>(outputs)));
        }else edited=numbers==null ? rule.edit(button,new ArrayList<>(inputs),new ArrayList<>(outputs),supported)
                : rule.editNumbers(numbers.threshold(),numbers.margin(),numbers.strength(),numbers.enable(),new ArrayList<>(inputs),new ArrayList<>(outputs),supported);
        if (edited) { if(!rule.enabled || button==6 || numbers!=null && numbers.enable())closeLast(); setChanged(); }
        return edited;
    }

    StarterRule.Reading sample(UUID actor, StarterRule.Input input,String resource) {
        var server = (ServerLevel)level;
        var target = target();
        if (!AccessPolicy.allowed(server, target, actor) || server.getBlockState(target).isAir()
                || !MachineMeasurements.canAccessMachine(server,target,actor)) return StarterRule.Reading.missing();
        long now = server.getGameTime();
        if(InstrumentTargets.managed(server.getBlockState(target)))return StarterRule.Reading.missing();
        if(server.getBlockState(target).is(Mainframe.INTERFACE.get()))return PortProbe.read(server,target,actor,input);
        return switch (input) {
            case STORED_FE, FE_CAPACITY, FE_PERCENT -> {
                var cell=server.getCapability(Capabilities.EnergyStorage.BLOCK,target,facing());
                yield cell==null?StarterRule.Reading.missing():StarterRule.Reading.storage(input,cell.getEnergyStored(),cell.getMaxEnergyStored(),now);
            }
            case STORED_FLUID, FLUID_CAPACITY, FLUID_PERCENT -> {
                var tanks=server.getCapability(Capabilities.FluidHandler.BLOCK,target,facing());
                if(tanks==null || tanks.getTanks()>256) yield StarterRule.Reading.missing();
                var registry=net.minecraft.core.registries.BuiltInRegistries.FLUID;
                var selected=resource.isEmpty()?null:registry.getOptional(net.minecraft.resources.ResourceLocation.parse(resource)).orElse(null);
                if (!resource.isEmpty() && selected==null) yield StarterRule.Reading.missing();
                long total=0,capacity=0;
                for(int i=0;i<tanks.getTanks();i++) {
                    var content=tanks.getFluidInTank(i);
                    if (selected!=null && !content.isEmpty() && content.getFluid()!=selected) continue;
                    var match=selected==null?content:new net.neoforged.neoforge.fluids.FluidStack(selected,1);
                    if (selected!=null && content.isEmpty() && !tanks.isFluidValid(i,match)) continue;
                    long amount=content.getAmount();
                    if(amount<0 || total>Long.MAX_VALUE-amount) yield StarterRule.Reading.missing();
                    total+=amount;
                    if(input!=StarterRule.Input.STORED_FLUID) {
                        long max=tanks.getTankCapacity(i);
                        if(max<0 || capacity>Long.MAX_VALUE-max) yield StarterRule.Reading.missing();
                        capacity+=max;
                    }
                }
                yield StarterRule.Reading.storage(input,total,capacity,now);
            }
            case PORT_TEMPERATURE, PORT_CIRCULATION, COOLANT_VOLUME, COOLANT_CAPACITY, COOLANT_FILL, COOLANT_TEMPERATURE, COOLANT_CIRCULATION, COOLANT_HEAT, COOLANT_STEAM,
                    STEAM_PROGRESS, CONDENSATION_PROGRESS, PHASE_TRANSITION ->
                    net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.read(server,target,actor,input);
            case CELL_GENERATION, CELL_HOT, CELL_COLD, CELL_DELTA, CELL_EFFICIENCY, CELL_EXTRACTED, CELL_REJECTED,
                    THERMAL_GENERATION, COMBUSTION_HEAT,
                    CHAMBER_TEMPERATURE, CHAMBER_INLET, CHAMBER_OUTLET, COMBUSTION_FIRED, FUEL_AVAILABLE, FUEL_REMAINING,
                    THERMAL_ENABLED,
                    FEED_WATER, FEED_ROOM, STEAM_PRODUCTION, FEED_ACTIVE,
                    THERMAL_HOT, THERMAL_COLD, THERMAL_DELTA, THERMAL_EFFICIENCY, THERMAL_EXTRACTED, THERMAL_REJECTED,
                    THERMAL_DELIVERY, ACTIVE_CELLS, ARRAY_STORAGE,
                    BANK_TEMPERATURE, BANK_RECEIVED, BANK_RETURNED, BANK_REJECTION ->
                    net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.read(server,target,actor,input);
            case CREATE_RPM, MEKANISM_CHEMICAL, MEKANISM_JOULES, CHEMICAL_CAPACITY, CHEMICAL_PERCENT -> MachineMeasurements.read(server,target,facing(),actor,input,resource);
            default -> StarterRule.Reading.missing();
            case AE2_MONITOR_ITEMS -> AeStock.read(server, target, facing(), actor, now);
            case PLAYER_NEARBY -> net.sprocketgames.mainframe.runtime.PeripheralSettings.samplePlayers(server,worldPosition,detection.blocks(),now);
            case REDSTONE_INPUT -> StarterRule.Reading.of(server.getSignal(target, facing().getOpposite()), now);
            case ITEM_COUNT -> {
                var inv = server.getCapability(Capabilities.ItemHandler.BLOCK, target, facing());
                if (inv == null || inv.getSlots() > 256) yield StarterRule.Reading.missing();
                yield inventorySample.read(inv,now,inv.getSlots(),resource,
                        slot->net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(inv.getStackInSlot(slot).getItem()).toString(),
                        slot->inv.getStackInSlot(slot).getCount());
            }
        };
    }

    private boolean lastRouted;
    void closeLast() {
        rule.releaseSignal();
        var previous = lastOutput;
        lastOutput = null;
        if(lastRouted)AdvancedNetwork.releaseStarterControl(this);
        else if (previous instanceof BlockEntity be && !be.isRemoved()) previous.releaseOutput(id);
        lastRouted=false;
    }

    private boolean command(UUID sender, boolean on) {
        return command(sender,on?15:0);
    }

    private boolean command(UUID sender, int strength) {
        boolean on=strength>0;
        var server = (ServerLevel)level;
        if (controller != null && server.getGameTime() < leaseUntil && sender.compareTo(controller)>0) return false;
        controller = sender;
        leaseUntil = server.getGameTime() + 30;
        if (isResourcePort() && !controlled) takeControl();
        if (asserted != on || signalStrength!=strength) {
            signalStrength=strength;
            asserted = on;
            if(role()==DeviceBlock.Role.ACTUATOR)publishActuator(on);
        }
        if (on && role()==DeviceBlock.Role.ACTUATOR) server.scheduleTick(worldPosition, getBlockState().getBlock(), 30);
        return true;
    }
    boolean output() { return asserted && level != null && level.getGameTime() < leaseUntil; }
    private void publishActuator(boolean on) {
        if(isRemoved() || !(level instanceof ServerLevel server) || LoadedWorld.blockEntity(server,worldPosition)!=this)return;
        PeripheralIndicator.show(this,on);
        // The signal can change while the computer or a neighboring chunk is unloading.
        // Use already available states so closing a lease never requests a missing neighbor.
        var block=getBlockState().getBlock();
        int x=worldPosition.getX() & 15, z=worldPosition.getZ() & 15;
        if(x>0 && x<15 && z>0 && z<15 && server.isPositionEntityTicking(worldPosition)){
            server.updateNeighborsAt(worldPosition,block);
            return;
        }
        var loadedFaces=java.util.EnumSet.noneOf(Direction.class);
        for(var side:net.minecraft.world.level.redstone.NeighborUpdater.UPDATE_ORDER){
            var pos=worldPosition.relative(side);
            if(LoadedWorld.chunk(server,pos)!=null)loadedFaces.add(side);
        }
        net.neoforged.neoforge.event.EventHooks.onNeighborNotify(server,worldPosition,getBlockState(),loadedFaces,false);
        for(var side:net.minecraft.world.level.redstone.NeighborUpdater.UPDATE_ORDER){
            if(!loadedFaces.contains(side))continue;
            var pos=worldPosition.relative(side);
            var chunk=LoadedWorld.chunk(server,pos);
            if(chunk!=null)server.neighborChanged(chunk.getBlockState(pos),pos,block,worldPosition,false);
        }
    }
    void supervise() {
        if (output()) {
            ((ServerLevel)level).scheduleTick(worldPosition, getBlockState().getBlock(), (int)(leaseUntil - level.getGameTime()));
        } else {
            asserted = false;
            controller = null;
            publishActuator(false);
        }
    }
    boolean accepts() {
        if(!controlled)return true;
        if(!output())return false;
        try(var access=AccessPolicy.automation()){
            return permits(commandActor) && level instanceof ServerLevel world
                    && commandActuator!=null && AccessPolicy.allowed(world,commandActuator,commandActor)
                    && world.getBlockEntity(commandActuator) instanceof DeviceEntity actuator
                    && actuator.attachedGate==this && AccessPolicy.teammate(actuator.owner,commandActor);
        }
    }
    long lastCommittedTransfer(net.sprocketgames.mainframe.core.PortLimits.Family family) {
        return lastCommittedTransfers[family.ordinal()];
    }
    void measured(net.sprocketgames.mainframe.core.PortLimits.Family family, long count) {
        long tick=level.getGameTime();
        if(count>0 && tick>=0)lastCommittedTransfers[family.ordinal()]=count;
        if (limits.commit(family,tick,count)) setChanged();
    }

    @Override protected void saveAdditional(CompoundTag n, HolderLookup.Provider registries) {
        super.saveAdditional(n, registries);
        if(monitored!=null)n.putString("monitoredInput",monitored.name());
        if(supportsPlayerDetection())n.putInt(net.sprocketgames.mainframe.core.PlayerDetectionRange.SAVE_KEY,detection.blocks());
        if(peripheralName()!=null){
            n.putInt("PeripheralNumber",peripheralName.number());
            n.putString("PeripheralName",peripheralName.custom());
            n.putBoolean("PeripheralNamed",peripheralName.customised());
        }
        n.putByteArray("links",links().bytes());
        n.putInt("Format", 1); n.putUUID("Device", id);
        if (owner != null) n.putUUID("Owner", owner);
        n.putBoolean("Controlled", controlled);
        if (isResourcePort()) {
            n.putString("Limits",limits.encode());
            n.putInt("PortNumber",portName.number());
            n.putString("PortName",portName.custom());
        }
        if (role() != DeviceBlock.Role.COMPUTER) return;
        n.putInt("mainframe_starter_fe",power.stored());
        n.putInt(net.sprocketgames.mainframe.core.StarterPower.WORK_CREDIT_KEY,power.workCredit());
        n.putByteArray("addresses", addresses.encode().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        n.putBoolean("Enabled", rule.enabled);
        if (rule.sensor != null) n.putUUID("Sensor", rule.sensor);
        if (rule.actuator != null) n.putUUID("Actuator", rule.actuator);
        n.putString("Input", rule.settings.input().name()); n.putString("Comparison", rule.settings.comparison().name());
        n.putInt("SignalStrength",rule.signalStrength);
        n.putBoolean("KeepOutput",rule.keepState);
        n.putInt("Threshold", rule.settings.threshold()); n.putInt("Hysteresis", rule.settings.hysteresis());
    }

    @Override protected void loadAdditional(CompoundTag n, HolderLookup.Provider registries) {
        super.loadAdditional(n, registries);
        restoreMonitoring(n.getString("monitoredInput"));
        detection.restore(n.getInt(net.sprocketgames.mainframe.core.PlayerDetectionRange.SAVE_KEY));
        if(peripheralName()!=null)peripheralName.restore(n.getInt("PeripheralNumber"),
                n.getString("PeripheralName"),n.getBoolean("PeripheralNamed"));
        links().restore(n.getByteArray("links"));
        asserted = false;
        controller = null;
        if (n.getInt("Format") != 1) return;
        if (n.hasUUID("Device")) id = n.getUUID("Device");
        owner = n.hasUUID("Owner") ? n.getUUID("Owner") : null;
        controlled = n.getBoolean("Controlled");
        if (isResourcePort()) {
            limits.restore(n.getString("Limits"));
            portName.restore(n.getInt("PortNumber"),n.getString("PortName"));
        }
        if (role() != DeviceBlock.Role.COMPUTER) return;
        writeMigratedCharge=!n.contains("mainframe_starter_fe") && n.getInt("Format")==1 && n.hasUUID("Device");
        power.restore(writeMigratedCharge ? net.sprocketgames.mainframe.core.StarterPower.CAPACITY : n.getInt("mainframe_starter_fe"),
                n.getInt(net.sprocketgames.mainframe.core.StarterPower.WORK_CREDIT_KEY));
        addresses.restore(n.contains("addresses",net.minecraft.nbt.Tag.TAG_BYTE_ARRAY)
                ? new String(n.getByteArray("addresses"),java.nio.charset.StandardCharsets.UTF_8) : n.getString("addresses"));
        rule.sensor = n.hasUUID("Sensor") ? n.getUUID("Sensor") : null;
        rule.actuator = n.hasUUID("Actuator") ? n.getUUID("Actuator") : null;
        try {
            rule.settings = new StarterRule.Settings(StarterRule.Input.valueOf(n.getString("Input")),
                    StarterRule.Comparison.valueOf(n.getString("Comparison")),
                    Math.clamp(n.getInt("Threshold"), 0, 32767), Math.clamp(n.getInt("Hysteresis"), 0, 32767));
            rule.signalStrength=n.contains("SignalStrength")?Math.clamp(n.getInt("SignalStrength"),0,15):15;
            rule.keepState=n.getBoolean("KeepOutput");
            rule.enabled = n.getBoolean("Enabled") && rule.sensor != null && rule.actuator != null;
        } catch (IllegalArgumentException invalidSettings) {
            rule.enabled = false;
            rule.fault(3);
        }
    }
}
