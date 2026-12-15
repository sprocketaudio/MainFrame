package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.sprocketgames.mainframe.core.GraphicsCard;
import net.sprocketgames.mainframe.core.ProcessingCapacity;
import net.sprocketgames.mainframe.core.StarterPower;
import net.sprocketgames.mainframe.core.WorkEnergy;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.PoweredStarter;

/** One acoustic source at the Basic Computer or the modular CPU Control Unit. */
public final class ComputerAudio {
    private ComputerAudio() {}

    public static boolean anchor(BlockEntity entity) {
        // Sensors and other starter peripherals also implement PoweredStarter.
        return entity instanceof CpuEntity || entity instanceof PoweredStarter
                && BuiltInRegistries.BLOCK.getKey(entity.getBlockState().getBlock()).toString().equals("mainframe:basic_computer");
    }

    /** -1 for other devices, 0 for offline, 1 for powered idle and up to 100 under load. */
    public static int activity(BlockEntity entity) {
        if (!anchor(entity)) return -1;
        if (entity.isRemoved() || !(entity.getLevel() instanceof ServerLevel level)) return 0;
        if (entity instanceof PoweredStarter basic) {
            return starter(basic.starterPower().usage(level.getGameTime()));
        }
        var cpu = (CpuEntity) entity;
        var power = PowerSystem.status(cpu);
        var formation = cpu.formation();
        if (!power.online() || formation == null) return 0;
        // The rolling meter separates paid work from idle draw. Use only admitted
        // cards from this formation, including Matrix and standard processors.
        var draw = PowerSystem.meter(cpu);
        double gpuLimit = 0;
        for (var pos : formation.graphicsControllers().keySet()) {
            var card = formation.inspection().cards().get(pos);
            gpuLimit += card.processors() * GraphicsCard.Processor.STANDARD.fullLoad()
                    + card.matrixProcessors() * GraphicsCard.Processor.MATRIX.fullLoad();
        }
        double cpuLimit = (power.workLimit() - 1) * (double) WorkEnergy.MODULAR_COST / WorkEnergy.QUARTERS_PER_FE;
        return intensity(draw.cpu(), cpuLimit, draw.gpu(), gpuLimit);
    }

    static int starter(StarterPower.Usage usage) {
        return usage.powered() ? intensity(usage.smelting() + usage.automation(),
                ProcessingCapacity.workPerSecond(StarterPower.MANUFACTURING_MIPS), 0, 0) : 0;
    }

    static int intensity(double cpu, double cpuLimit, double gpu, double gpuLimit) {
        double c = cpuLimit > 0 ? Math.clamp(cpu / cpuLimit, 0, 1) : 0;
        double g = gpuLimit > 0 ? Math.clamp(gpu / gpuLimit, 0, 1) : 0;
        // Either engine can drive the hum. A second load fills the remaining headroom.
        return 1 + (int) Math.round(99 * (c + (1 - c) * g));
    }
}
