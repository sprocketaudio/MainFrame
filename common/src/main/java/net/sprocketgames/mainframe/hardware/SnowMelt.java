package net.sprocketgames.mainframe.hardware;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.SnowSweep;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.mainframe.manufacturing.MachineEntity;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.runtime.PoweredStarter;

public final class SnowMelt {
    private static final List<Set<BlockEntity>> devices =
            IntStream.range(0, SnowSweep.INTERVAL)
                    .<Set<BlockEntity>>mapToObj(i -> new LinkedHashSet<>())
                    .toList();

    private SnowMelt() {}

    public static void watch(BlockEntity device) {
        devices.get(SnowSweep.phase(0, device.getBlockPos().hashCode())).add(device);
    }

    public static void forget(BlockEntity device) {
        devices.get(SnowSweep.phase(0, device.getBlockPos().hashCode())).remove(device);
    }

    public static void tick(ServerTickEvent.Post event) {
        if (!event.getServer().isRunning()) return;
        for (var world : event.getServer().getAllLevels()) {
            var bucket = devices.get(SnowSweep.phase(world.getGameTime(), 0));
            for (var device : List.copyOf(bucket)) {
                if (device.getLevel() != world || device.isRemoved()
                        || LoadedWorld.blockEntity(world, device.getBlockPos()) != device) continue;
                if (!hasLayer(world, device.getBlockPos())) continue;
                boolean operating = device instanceof PoweredStarter starter
                        ? starter.starterPower().stored() > 0
                        : device instanceof MachineEntity machine
                        && AdvancedNetwork.operating(machine);
                if (operating) world.removeBlock(device.getBlockPos().above(), false);
            }
        }
    }

    public static void clear() { devices.forEach(Set::clear); }

    public static boolean due(ServerLevel world, BlockPos source) {
        return SnowSweep.phase(world.getGameTime(), source.hashCode()) == 0;
    }

    public static void sweep(ServerLevel world, BlockPos anchor, List<Pos> positions,
                             Predicate<Pos> eligible, BooleanSupplier current) {
        SnowSweep.visit(positions, SnowSweep.phase(world.getGameTime(), anchor.hashCode()), pos -> {
            if (!current.getAsBoolean()) return false;
            var source = new BlockPos(pos.x(),pos.y(),pos.z());
            if (hasLayer(world, source) && eligible.test(pos) && current.getAsBoolean())
                world.removeBlock(source.above(), false);
            return true;
        });
    }

    public static void above(ServerLevel world, BlockPos source) {
        if (hasLayer(world, source)) world.removeBlock(source.above(), false);
    }

    private static boolean hasLayer(ServerLevel world, BlockPos source) {
        return LoadedWorld.loaded(world, source) && world.getBlockState(source.above()).is(Blocks.SNOW);
    }
}