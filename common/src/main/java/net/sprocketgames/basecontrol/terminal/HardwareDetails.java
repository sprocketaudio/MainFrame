package net.sprocketgames.basecontrol.terminal;

import java.util.UUID;
import net.sprocketgames.basecontrol.hardware.CpuEntity;
import net.sprocketgames.basecontrol.hardware.display.DisplaySystem;
import net.sprocketgames.basecontrol.hardware.power.PowerSystem;
import net.sprocketgames.basecontrol.runtime.AdvancedNetwork;
import net.sprocketgames.basecontrol.runtime.NetworkConfig;

/** Read-only measurements for an authorised desktop refresh. */
record HardwareDetails(int processors,int parallel,int normalBudget,boolean dense,int banks,int controllers,
                       int controllerRate,int delivery,int supplied,int idle,int backupUsed,PowerSystem.Reserve reserve,
                       int drives,int gpus,int displayCapacity,DisplaySystem.Usage displays,
                       int networkControllers,int addresses,int networkLimit,int effectiveAddresses,
                       int arrays,int range,boolean quantum,int fins,int waterCoolers,int waterUsed,int platterCount,
                       int configured,int running,int paused,int limited,int usedSlots,int ramPaused,int admittedGraphs,int admittedLogs){
    static HardwareDetails read(CpuEntity cpu,UUID actor,PowerSystem.Status power){
        var f=cpu.formation();
        if(f==null || !power.online())return null;
        var network=AdvancedNetwork.forCpu(cpu);
        if(network==null)return null;
        var allocation=network.allocation();
        int enabled=cpu.programs().enabledCount(), channels=cpu.recordingChannels().size();
        int configured=cpu.programs().programs().size()+cpu.loggingSettings().schedules().size();
        int admitted=allocation.automationCount()+allocation.recordingCount();
        int limited=network.programsWaitingForWork()+network.workloads().limited(net.sprocketgames.basecontrol.core.WorkloadScheduler.Service.RECORDING);
        int ramPaused=enabled-allocation.automationCount()+(cpu.storageCapacity(actor)>0?channels-allocation.recordingCount():0);
        return new HardwareDetails(f.processors(),f.parallelUnits(),f.processing(),f.denseRam(),f.connectedBanks(),
                f.powerControllers().size(),PowerSystem.controllerRate(),power.deliveryLimit(),power.supplied(),power.idleDemand(),
                power.batteryDischarged(),PowerSystem.reserve(cpu,actor),f.drives().size(),f.graphicsControllers().size(),
                f.graphicsControllers().values().stream().mapToInt(Integer::intValue).sum(),DisplaySystem.usage(cpu,actor),
                f.networkControllers().size(),cpu.addressBook().size(),NetworkConfig.addressLimit(),AdvancedNetwork.addressCapacity(cpu),
                f.communications().size(),AdvancedNetwork.tabletRange(f.communications().values().stream().mapToInt(Integer::intValue).max().orElse(0)),
                f.quantumCommunications(),f.coolingFins().size(),f.waterCoolers().size(),power.waterUsed(),f.platters().size(),
                configured,Math.max(0,admitted-limited),configured-admitted,limited,AdvancedNetwork.usedSlots(cpu),ramPaused,
                allocation.automationCount(),allocation.recordingCount());
    }
}
