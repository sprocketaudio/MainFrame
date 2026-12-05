package net.sprocketgames.mainframe.terminal;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.sprocketgames.mainframe.core.HardwareSurvey.Category;
import net.sprocketgames.mainframe.core.WorkloadScheduler.Service;
import net.sprocketgames.mainframe.core.WorkloadScheduler.Wait;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis.Severity;
import net.sprocketgames.mainframe.hardware.MiningService;
import net.sprocketgames.mainframe.hardware.display.DisplaySystem;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.hardware.power.ReservoirNetwork;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;

/** Presentation of existing survey faults and live operational limitations. */
record HardwareAlerts(Map<Category,Severity> faults, Map<Reading,Severity> readings, int cpuWaiting, String displayFault) {
    enum Reading {
        CPU_TEMPERATURE(Category.CPU), CPU_QUEUE(Category.CPU), COOLANT_TEMPERATURE(Category.COOLING),
        RAM_QUEUE(Category.RAM), POWER_SUPPLY(Category.POWER), POWER_RESERVE(Category.POWER),
        STORAGE_READINGS(Category.STORAGE), MINING_STORAGE(Category.STORAGE),
        GPU_TEMPERATURE(Category.GRAPHICS), GPU_MEMORY(Category.GRAPHICS), GPU_DISPLAYS(Category.GRAPHICS),
        NETWORK_ADDRESSES(Category.NETWORKING), NETWORK_ROUTE(Category.NETWORKING),
        COOLANT_FLOW(Category.COOLING);
        final Category category;
        Reading(Category category){this.category=category;}
    }

    Severity severity(Reading reading){return readings.getOrDefault(reading,Severity.NORMAL);}
    Severity fault(Category category){return faults.getOrDefault(category,Severity.NORMAL);}
    Severity category(Category category){
        Severity result=fault(category);
        for(var entry:readings.entrySet())if(entry.getKey().category==category)result=result.highest(entry.getValue());
        return result;
    }

    static Severity graphicsThermal(GraphicsNode.Reading card){
        return HardwareDiagnosis.thermal(card.trip(),card.online() && card.effective()<card.rated());
    }
    static boolean lowReserve(long stored,long capacity){return capacity>0 && stored*5<=capacity;}

    static HardwareAlerts read(CpuEntity cpu,UUID actor,AdvancedNetwork network,PowerSystem.Status power,
                               PowerSystem.Reserve reserve,List<GraphicsNode.Reading> cards,DisplaySystem.Usage displays,
                               int ramPaused){
        var formation=cpu.formation();
        var faults=new EnumMap<Category,Severity>(Category.class);
        formation.inspection().diagnostics().forEach((category,fault)->faults.put(category,HardwareDiagnosis.severity(fault.reason())));

        var readings=new EnumMap<Reading,Severity>(Reading.class);
        var cpuHeat=HardwareDiagnosis.thermal(PowerSystem.stopReason(cpu)==PowerSystem.StopReason.THERMAL,
                power.online() && power.workLimit()<formation.processing());
        if(cpuHeat!=Severity.NORMAL){
            readings.put(Reading.CPU_TEMPERATURE,cpuHeat);
            readings.put(Reading.COOLANT_TEMPERATURE,cpuHeat);
        }
        int cpuWaiting=0;
        for(var work:network.workloads().usage()){
            if(work.waiting()==Wait.CPU)cpuWaiting++;
            if(work.waiting()==Wait.POWER)readings.put(Reading.POWER_SUPPLY,Severity.WARNING);
            if(work.waiting()==Wait.RAM)readings.put(Reading.RAM_QUEUE,Severity.WARNING);
            if(work.waiting()==Wait.STORAGE && work.job().service()==Service.RECORDING)
                readings.put(Reading.STORAGE_READINGS,Severity.WARNING);
        }
        if(cpuWaiting>0)readings.put(Reading.CPU_QUEUE,Severity.WARNING);
        if(ramPaused>0)readings.put(Reading.RAM_QUEUE,Severity.WARNING);
        if(reserve.complete() && power.batteryDischarged()>0 && lowReserve(reserve.stored(),reserve.capacity()))
            readings.put(Reading.POWER_RESERVE,Severity.WARNING);
        var mining=MiningService.resourceWait(cpu,cpu.getLevel().getGameTime());
        if(mining.storage())readings.put(Reading.MINING_STORAGE,Severity.WARNING);
        if(mining.vram())readings.put(Reading.GPU_MEMORY,Severity.WARNING);
        var gpuHeat=cards.stream().map(HardwareAlerts::graphicsThermal).reduce(Severity.NORMAL,Severity::highest);
        if(gpuHeat!=Severity.NORMAL)readings.put(Reading.GPU_TEMPERATURE,gpuHeat);
        String displayFault=DisplaySystem.connectionFault(cpu,actor);
        if(displayFault!=null || displays.waiting()>0)readings.put(Reading.GPU_DISPLAYS,Severity.WARNING);

        if(network.waiting()>0)readings.put(Reading.NETWORK_ADDRESSES,Severity.WARNING);
        if(network.invalidCableRoute())readings.put(Reading.NETWORK_ROUTE,Severity.ERROR);
        if(ReservoirNetwork.stalledCircuit(cpu) || !formation.coolantPorts().isEmpty() && ReservoirNetwork.circulation(cpu).circuits()==0)
            readings.put(Reading.COOLANT_FLOW,Severity.WARNING);
        return new HardwareAlerts(Map.copyOf(faults),Map.copyOf(readings),cpuWaiting,displayFault);
    }
}
