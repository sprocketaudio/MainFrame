package net.sprocketgames.mainframe.hardware;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import net.sprocketgames.mainframe.core.StarterRule.Reading;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;

/** Internal CPU channels available through the computer and its authorised network. */
public final class CpuMeasurements {
    private static final Set<Input> INPUTS=EnumSet.range(Input.CPU_TEMPERATURE,Input.CPU_FREE_ADDRESSES);
    static { INPUTS.addAll(EnumSet.range(Input.UNREAD_NOTIFICATIONS,Input.ACTIVE_CRITICAL_FAULTS));INPUTS.add(Input.CPU_THROTTLING); }
    private CpuMeasurements() {}
    public static Reading computer(CpuEntity cpu,UUID actor,Input property){
        if(cpu.formation()==null || !INPUTS.contains(property))return Reading.missing();
        if(property==Input.CPU_FREE_STORAGE && !cpu.formation().drives().isEmpty() && !cpu.storageAccessible(actor))return Reading.missing();
        var level=cpu.getLevel();
        if(property.notification()){
            if(!(level instanceof net.minecraft.server.level.ServerLevel world))return Reading.missing();
            return NotificationService.measure(MaterialWorldState.at(world),cpu.computerId(),cpu.faults,property,world.getGameTime());
        }
        // CPU load is based on completed ticks. Sampling the current tick here would
        // exclude the manufacturing jobs that run after dashboard and automation polling.
        var power=property==Input.CPU_WORK?PowerSystem.displayStatus(cpu):PowerSystem.status(cpu);
        if(property==Input.CPU_THROTTLING){
            int rated=cpu.formation().processing();
            return Reading.storage(property,rated-power.workLimit(),rated,level.getGameTime());
        }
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
