package net.sprocketgames.mainframe.platform;

import net.sprocketgames.mainframe.hardware.InstrumentTargets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.runtime.ControlEndpoint;
import net.sprocketgames.mainframe.runtime.BasicComputerSync;
import net.sprocketgames.mainframe.runtime.AeStock;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.runtime.StarterNetwork;
import net.sprocketgames.mainframe.runtime.WiredNetwork;

final class ComputerService {
    private static final Map<MinecraftServer, LinkedHashMap<DeviceEntity,Long>> QUEUES = new WeakHashMap<>();
    private static final Map<ServerLevel,Long> TOPOLOGY = new WeakHashMap<>();
    private ComputerService() {}
    static void invalidate(ServerLevel level) { TOPOLOGY.merge(level,1L,Long::sum); }
    static void edited(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel level && (classify(event.getPlacedBlock()) != WiredNetwork.Node.EMPTY
                || net.sprocketgames.mainframe.manufacturing.MachineAttachment.part(event.getPlacedBlock()))) invalidate(level);
    }
    static void broken(net.neoforged.neoforge.event.level.block.BreakBlockEvent event) {
        if (event.getLevel() instanceof ServerLevel level && (classify(event.getState()) != WiredNetwork.Node.EMPTY
                || net.sprocketgames.mainframe.manufacturing.MachineAttachment.part(event.getState()))) invalidate(level);
    }
    static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) { QUEUES.remove(event.getServer()); }
    static void schedule(DeviceEntity device) {
        if (!(device.getLevel() instanceof ServerLevel level)) return;
        var server = level.getServer();
        QUEUES.computeIfAbsent(server, ignored -> new LinkedHashMap<>())
                .putIfAbsent(device, (long)server.getTickCount() + 10);
    }
    static void remove(DeviceEntity device) {
        if (device.getLevel() instanceof ServerLevel level) {
            var queue = QUEUES.get(level.getServer());
            if (queue != null) queue.remove(device);
            release(device);
        }
    }
    static void tick(ServerTickEvent.Post event) {
        var queue = QUEUES.get(event.getServer());
        if (queue == null) return;
        for (int i=0; i<8 && !queue.isEmpty(); i++) {
            var head = queue.firstEntry();
            if (head.getValue() > event.getServer().getTickCount()) break;
            var device = queue.pollFirstEntry().getKey();
            if (device.isRemoved() || !device.controller.enabled || !(device.getLevel() instanceof ServerLevel level)) continue;
            // A ticket can return before chunk teardown, with no second onLoad to restart the rule.
            // Keep the normal retry interval until removal, without loading the chunk or holding a signal.
            var chunk = LoadedWorld.chunk(level,device.getBlockPos());
            if (chunk == null) {
                fail(device,4);
            } else {
                if (chunk.getBlockEntity(device.getBlockPos()) != device) continue;
                cycle(device,level);
            }
            schedule(device);
        }
    }

    static WiredNetwork.Node classify(BlockState state) {
        if(state.getBlock() instanceof net.sprocketgames.mainframe.manufacturing.MachineBlock)return WiredNetwork.Node.MACHINE;
        if (HardwareBlocks.isNetworkController(state.getBlock())) return WiredNetwork.Node.COMPUTER;
        if (HardwareBlocks.isSwitch(state.getBlock())) return WiredNetwork.Node.SWITCH;
        if (state.is(Mainframe.CABLE.get()) || net.sprocketgames.mainframe.hardware.wiring.CableRoutes.networkCable(state))
            return WiredNetwork.Node.CABLE;
        if (state.is(Mainframe.COMPUTER.get())) return WiredNetwork.Node.COMPUTER;
        if (state.is(Mainframe.SENSOR.get())) return WiredNetwork.Node.SENSOR;
        if (state.is(Mainframe.ACTUATOR.get())) return WiredNetwork.Node.ACTUATOR;
        return net.sprocketgames.mainframe.hardware.NetworkHardware.kind(state.getBlock());
    }
    static StarterNetwork route(DeviceEntity cpu) {
        var level=(ServerLevel)cpu.getLevel();
        long revision=TOPOLOGY.getOrDefault(level,0L);
        if (cpu.network==null || cpu.networkRevision!=revision || cpu.network.wiringChanged() || !cpu.network.valid()) {
            cpu.network=new StarterNetwork(level,cpu.getBlockPos(),cpu.ownerId(),ComputerService::classify);
            cpu.network.discover();
            cpu.networkRevision=revision;
        }
        return cpu.network;
    }
    static boolean edit(DeviceEntity cpu, UUID actor, int button) {
        return edit(cpu,actor,button,null);
    }
    static boolean edit(DeviceEntity cpu, UUID actor, int button, BasicComputerSync.Numbers numbers) {
        return edit(cpu,actor,button,numbers,null);
    }
    static boolean edit(DeviceEntity cpu, UUID actor,int button,BasicComputerSync.Numbers numbers,BasicComputerSync.Selection selection){
        if (!(cpu.getLevel() instanceof ServerLevel level) || !cpu.permits(actor) || cpu.lastEdit == level.getGameTime()) return false;
        cpu.lastEdit = level.getGameTime();
        var network = route(cpu);
        if (network.status() != WiredNetwork.Status.READY && !(button == 6 && cpu.controller.enabled)) return false;
        if (!network.valid(actor) && !(button == 6 && cpu.controller.enabled)) return false;
        var sensor=network.endpoint(cpu.controller.sensor,true,actor);
        var supported=sensor==null ? java.util.Set.<StarterRule.Input>of() : sensor.measurements(actor);
        var inputs=new ArrayList<>(network.choices(actor,true).keySet());
        var outputs=new ArrayList<>(network.choices(actor,false).keySet());
        boolean edited;
        if(selection!=null){
            var target=network.endpoint(selection.target(),selection.sensor(),actor);
            edited=BasicComputerSync.selectable(target,actor,selection.sensor())
                    && (selection.sensor()?cpu.controller.selectSource(selection.target(),inputs,target.measurements(actor)):cpu.controller.select(false,selection.target(),outputs));
        }else edited=numbers==null ? cpu.controller.edit(button,inputs,outputs,supported)
                : cpu.controller.editNumbers(numbers.threshold(),numbers.margin(),numbers.strength(),numbers.enable(),inputs,outputs,supported);
        if(!edited)return false;
        if(!cpu.controller.enabled || button==6 || numbers!=null && numbers.enable())release(cpu);
        cpu.setChanged();
        if (cpu.controller.enabled) schedule(cpu);
        return true;
    }
    private static void cycle(DeviceEntity cpu, ServerLevel level) {
        UUID actor = cpu.ownerId();
        if (!cpu.permits(actor)) { fail(cpu,5); return; }
        long tick=level.getGameTime();
        if(cpu.starterPower().availableWork(tick)==0)return;
        if (cpu.spendStarterWork(1,true)==0) { fail(cpu,6); return; }
        var network = route(cpu);
        if (network.status() != WiredNetwork.Status.READY) { fail(cpu,network.status()==WiredNetwork.Status.BRANCHED?7:4); return; }
        var sensor=network.endpoint(cpu.controller.sensor,true,actor);
        var actuator=network.endpoint(cpu.controller.actuator,false,actor);
        if (sensor==null || actuator==null) { fail(cpu,3); return; }
        long now = level.getGameTime();
        var reading = sensor.readMeasurement(actor,cpu.controller.settings.input());
        var result = cpu.controller.evaluate(reading,now);
        if(result==StarterRule.Result.UNAVAILABLE){release(cpu);return;}
        if (cpu.previousOutput != actuator || cpu.routedOutput!=network.linked()) release(cpu);
        int strength=cpu.controller.signal(result,actuator);
        boolean delivered=network.linked()
                ? net.sprocketgames.mainframe.runtime.AdvancedNetwork.starterCommand(cpu,cpu.controller.actuator,actor,strength,cpu.controller.keepState && result==StarterRule.Result.OFF)
                : actuator.controlSignal(actor,cpu.deviceId(),strength);
        if (!delivered) { fail(cpu,5); return; }
        if(!network.linked())net.sprocketgames.mainframe.hardware.MainframeMilestones.award(level,actor,net.sprocketgames.mainframe.hardware.MainframeMilestones.LOOK_NO_HANDS);
        cpu.controller.delivered(strength);
        cpu.previousOutput = actuator;
        cpu.routedOutput=network.linked();
    }
    static StarterRule.Reading sample(ServerLevel level, BlockPos target, Direction face, BlockPos sensor,
            StarterRule.Input input, UUID actor,long now,String resource,net.sprocketgames.mainframe.runtime.InventorySample inventorySample,int range) {
        if (!level.hasChunkAt(target) || level.isEmptyBlock(target)) return StarterRule.Reading.missing();
        if(InstrumentTargets.managed(level.getBlockState(target)))return StarterRule.Reading.missing();
        if(level.getBlockState(target).is(Mainframe.INTERFACE.get()))return net.sprocketgames.mainframe.runtime.PortProbe.read(level,target,actor,input);
        return switch(input) {
            case STORED_FE, FE_CAPACITY, FE_PERCENT -> {
                var cell=level.getCapability(Capabilities.Energy.BLOCK,target,face);
                yield cell==null?StarterRule.Reading.missing():StarterRule.Reading.storage(input,cell.getAmountAsLong(),cell.getCapacityAsLong(),now);
            }
            case STORED_FLUID, FLUID_CAPACITY, FLUID_PERCENT -> {
                var tanks=level.getCapability(Capabilities.Fluid.BLOCK,target,face);
                if(tanks==null || tanks.size()>256) yield StarterRule.Reading.missing();
                var registry=net.minecraft.core.registries.BuiltInRegistries.FLUID;
                var selected=resource.isEmpty()?null:registry.getOptional(net.minecraft.resources.Identifier.parse(resource)).orElse(null);
                if (!resource.isEmpty() && selected==null) yield StarterRule.Reading.missing();
                long total=0,capacity=0;
                for(int i=0;i<tanks.size();i++) {
                    var content=tanks.getResource(i);
                    if (selected!=null && !content.isEmpty() && content.getFluid()!=selected) continue;
                    var match=selected==null?content:net.neoforged.neoforge.transfer.fluid.FluidResource.of(selected);
                    if (selected!=null && content.isEmpty() && !tanks.isValid(i,match)) continue;
                    long amount=tanks.getAmountAsLong(i);
                    if(amount<0 || total>Long.MAX_VALUE-amount) yield StarterRule.Reading.missing();
                    total+=amount;
                    if(input!=StarterRule.Input.STORED_FLUID) {
                        long max=tanks.getCapacityAsLong(i,match);
                        if(max<0 || capacity>Long.MAX_VALUE-max) yield StarterRule.Reading.missing();
                        capacity+=max;
                    }
                }
                yield StarterRule.Reading.storage(input,total,capacity,now);
            }
            case PORT_TEMPERATURE, PORT_CIRCULATION, COOLANT_VOLUME, COOLANT_CAPACITY, COOLANT_FILL, COOLANT_TEMPERATURE, COOLANT_CIRCULATION, COOLANT_HEAT, COOLANT_STEAM,
                    STEAM_PROGRESS, CONDENSATION_PROGRESS, PHASE_TRANSITION ->
                    net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.read(level,target,actor,input);
            case CELL_GENERATION, CELL_HOT, CELL_COLD, CELL_DELTA, CELL_EFFICIENCY, CELL_EXTRACTED, CELL_REJECTED,
                    THERMAL_GENERATION, COMBUSTION_HEAT,
                    CHAMBER_TEMPERATURE, CHAMBER_INLET, CHAMBER_OUTLET, COMBUSTION_FIRED, FUEL_AVAILABLE, FUEL_REMAINING,
                    THERMAL_ENABLED,
                    FEED_WATER, FEED_ROOM, STEAM_PRODUCTION, FEED_ACTIVE,
                    THERMAL_HOT, THERMAL_COLD, THERMAL_DELTA, THERMAL_EFFICIENCY, THERMAL_EXTRACTED, THERMAL_REJECTED,
                    THERMAL_DELIVERY, ACTIVE_CELLS, ARRAY_STORAGE,
                    BANK_TEMPERATURE, BANK_RECEIVED, BANK_RETURNED, BANK_REJECTION ->
                    net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.read(level,target,actor,input);
            case AE2_MONITOR_ITEMS -> AeStock.read(level,target,face,actor,now);
            case PLAYER_NEARBY -> net.sprocketgames.mainframe.runtime.PeripheralSettings.samplePlayers(level,sensor,range,now);
            case REDSTONE_INPUT -> StarterRule.Reading.of(level.getSignal(target,face.getOpposite()),now);
            case ITEM_COUNT -> {
                var handler = level.getCapability(Capabilities.Item.BLOCK,target,face);
                if (handler == null || handler.size() > 256) yield StarterRule.Reading.missing();
                yield inventorySample.read(handler,now,handler.size(),resource,
                        slot->net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(handler.getResource(slot).getItem()).toString(),
                        handler::getAmountAsLong);
            }
            default -> StarterRule.Reading.missing(); // Optional measurements from other platform versions.
        };
    }
    private static void fail(DeviceEntity cpu,int status) { cpu.controller.fault(status); release(cpu); }
    static void release(DeviceEntity cpu) {
        cpu.controller.releaseSignal();
        if (cpu.routedOutput) net.sprocketgames.mainframe.runtime.AdvancedNetwork.releaseStarterControl(cpu);
        else if (cpu.previousOutput instanceof net.minecraft.world.level.block.entity.BlockEntity block && !block.isRemoved())
            cpu.previousOutput.releaseOutput(cpu.deviceId());
        cpu.previousOutput = null;
        cpu.routedOutput = false;
        cpu.previousGate = null;
    }
}
