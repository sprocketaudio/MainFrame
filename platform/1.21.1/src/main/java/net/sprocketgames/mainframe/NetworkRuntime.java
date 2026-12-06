package net.sprocketgames.mainframe;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.runtime.*;

final class NetworkRuntime {
    private static final Map<ServerLevel, Long> EPOCHS = new WeakHashMap<>();
    private static final LinkedHashSet<DeviceEntity> COMPUTERS = new LinkedHashSet<>();
    private static final boolean PROFILE = Boolean.getBoolean("mainframe.performanceWorld");
    static long lastSchedulerNanos;
    static int lastEvaluations;
    private static final Map<ServerLevel, Map<BlockPos, Set<DeviceEntity>>> WATCHED = new WeakHashMap<>();
    private NetworkRuntime() {}
    static void dirty(Object level) { if (level instanceof ServerLevel server) EPOCHS.merge(server, 1L, Long::sum); }
    static long epoch(ServerLevel level) { return EPOCHS.getOrDefault(level, 0L); }
    static void add(DeviceEntity device) { COMPUTERS.add(device); }
    static void remove(DeviceEntity device) { COMPUTERS.remove(device); unwatch(device); }
    static void stop(ServerStoppedEvent event) { COMPUTERS.clear(); EPOCHS.clear(); WATCHED.clear(); }

    static void watch(DeviceEntity device) {
        if (device.watched == device.network) return;
        unwatch(device);
        var index = WATCHED.computeIfAbsent((ServerLevel)device.getLevel(), k -> new HashMap<>());
        device.watched = device.network;
        for (var pos : device.watched.positions()) index.computeIfAbsent(pos, k -> new HashSet<>()).add(device);
    }

    static void unwatch(DeviceEntity device) {
        var network = device.watched;
        device.watched = null;
        var index = WATCHED.get(device.getLevel());
        if (network == null || index == null) return;
        for (var pos : network.positions()) {
            var owners = index.get(pos);
            if (owners != null && owners.remove(device) && owners.isEmpty()) index.remove(pos);
        }
    }

    static void cut(Object level, BlockPos pos) {
        dirty(level);
        var index = WATCHED.get(level);
        if (index == null || !index.containsKey(pos)) return;
        for (var computer : List.copyOf(index.get(pos))) {
            computer.rule.fault(4);
            computer.closeLast();
            unwatch(computer);
        }
    }

    static WiredNetwork.Node classify(BlockState s) {
        if(s.getBlock() instanceof net.sprocketgames.mainframe.manufacturing.MachineBlock)return WiredNetwork.Node.MACHINE;
        if (HardwareBlocks.isNetworkController(s.getBlock())) return WiredNetwork.Node.COMPUTER;
        if (HardwareBlocks.isSwitch(s.getBlock())) return WiredNetwork.Node.SWITCH;
        if (s.is(Mainframe.CABLE.get()) || net.sprocketgames.mainframe.hardware.wiring.CableRoutes.networkCable(s))
            return WiredNetwork.Node.CABLE;
        if (s.is(Mainframe.COMPUTER.get())) return WiredNetwork.Node.COMPUTER;
        if (s.is(Mainframe.SENSOR.get())) return WiredNetwork.Node.SENSOR;
        if (s.is(Mainframe.ACTUATOR.get())) return WiredNetwork.Node.ACTUATOR;
        return net.sprocketgames.mainframe.hardware.NetworkHardware.kind(s.getBlock());
    }

    static void switchPlaced(BlockEvent.EntityPlaceEvent event) {
        if (HardwareBlocks.isSwitch(event.getPlacedBlock().getBlock())
                || net.sprocketgames.mainframe.manufacturing.MachineAttachment.part(event.getPlacedBlock())) dirty(event.getLevel());
    }
    static void switchBroken(BlockEvent.BreakEvent event) {
        if (HardwareBlocks.isSwitch(event.getState().getBlock())
                || net.sprocketgames.mainframe.manufacturing.MachineAttachment.part(event.getState())) cut(event.getLevel(),event.getPos());
    }

    static void tick(MinecraftServer server) {
        long started=PROFILE ? System.nanoTime() : 0;
        lastEvaluations=0;
        int count = Math.min(4, COMPUTERS.size());
        for (int i = 0; i < count; i++) {
            var device = COMPUTERS.removeFirst();
            if (device.isRemoved()) continue;
            COMPUTERS.addLast(device);
            if (device.getLevel() instanceof ServerLevel level && level.getServer() == server
                    && level.isPositionEntityTicking(device.getBlockPos()) && level.getGameTime() >= device.nextRun) {
                device.nextRun = level.getGameTime() + 8;
                if (PROFILE && device.rule.enabled) lastEvaluations++;
                device.runRule();
            }
        }
        if (PROFILE) lastSchedulerNanos=System.nanoTime()-started;
    }

}
