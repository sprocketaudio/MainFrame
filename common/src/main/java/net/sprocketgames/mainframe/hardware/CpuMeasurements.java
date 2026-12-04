package net.sprocketgames.mainframe.hardware;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import net.sprocketgames.mainframe.core.StarterRule.Reading;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;

/** A physical sensor touching any member of the formed cube can observe its controller. */
public final class CpuMeasurements {
    private static final Set<Input> INPUTS=EnumSet.range(Input.CPU_TEMPERATURE,Input.CPU_FREE_ADDRESSES);
    private CpuMeasurements() {}
    public static void discover(ServerLevel level,BlockPos target,UUID actor,Set<Input> available) {
        net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.discover(level,target,actor,available);
        if(CpuLifecycle.attachedCpu(level,target,actor)!=null) available.addAll(INPUTS);
    }
    public static Reading read(ServerLevel level,BlockPos target,UUID actor,Input property) {
        var cpu=CpuLifecycle.attachedCpu(level,target,actor);
        if(cpu==null || !INPUTS.contains(property)) return Reading.missing();
        return computer(cpu,actor,property);
    }
    public static Reading computer(CpuEntity cpu,UUID actor,Input property){
        if(cpu.formation()==null || !INPUTS.contains(property))return Reading.missing();
        if(property==Input.CPU_FREE_STORAGE && !cpu.formation().drives().isEmpty() && !cpu.storageAccessible(actor))return Reading.missing();
        var level=cpu.getLevel();
        var power=PowerSystem.status(cpu);
        int total=switch(property){
            case CPU_WORK -> power.workLimit();
            case CPU_FREE_RULES -> cpu.formation().memoryMb();
            case CPU_FREE_STORAGE -> cpu.storageCapacity(actor);
            default -> 0;
        };
        int value=switch(property) {
            case CPU_TEMPERATURE -> (int)Math.round(power.temperature());
            case CPU_WORK -> power.workDone();
            case CPU_FREE_RULES -> Math.max(0,total-AdvancedNetwork.usedMemoryMb(cpu));
            case CPU_SUPPLY -> power.supplied();
            case CPU_BACKUP_DRAW -> power.batteryDischarged();
            case CPU_FREE_STORAGE -> Math.max(0,total-cpu.history(actor).count());
            case CPU_FREE_ADDRESSES -> Math.max(0,AdvancedNetwork.addressCapacity(cpu)-cpu.addressBook().size());
            default -> throw new IllegalArgumentException("Unsupported CPU measurement");
        };
        return switch(property){
            case CPU_WORK -> new Reading(value,level.getGameTime(),true,value,total,0);
            case CPU_FREE_RULES -> new Reading(value/1024,level.getGameTime(),true,total-value,total,0);
            case CPU_FREE_STORAGE -> new Reading(value,level.getGameTime(),true,total-value,total,0);
            default -> Reading.of(value,level.getGameTime());
        };
    }
}
