package net.sprocketgames.mainframe.terminal;

import java.util.UUID;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.display.DisplaySystem;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.runtime.NetworkConfig;

/** Read-only measurements for an authorised desktop refresh. */
record HardwareDetails(int processors,int parallel,int normalBudget,boolean dense,int banks,int controllers,
                       int controllerRate,int delivery,int supplied,int idle,int backupUsed,PowerSystem.Reserve reserve,
                       int drives,int gpus,int displayCapacity,DisplaySystem.Usage displays,
                       int networkControllers,int addresses,int networkLimit,int effectiveAddresses,
                       int arrays,int range,boolean quantum,int fins,int coolantPorts,int waterUsed,int platterCount,
                       int configured,int running,int paused,int limited,int usedMemoryMb,int ramPaused,int admittedGraphs,int admittedLogs,java.util.List<net.sprocketgames.mainframe.hardware.display.GraphicsNode.Reading> cards){
    static HardwareDetails read(CpuEntity cpu,UUID actor,PowerSystem.Status power){
        var f=cpu.formation();
        if(f==null || !power.online())return null;
        var network=AdvancedNetwork.forCpu(cpu);
        if(network==null)return null;
        var allocation=network.allocation();
        int enabled=cpu.programs().enabledCount(), channels=cpu.recordingChannels().size();
        int configured=cpu.programs().programs().size()+cpu.loggingSettings().schedules().size();
        int admitted=allocation.automationCount()+allocation.recordingCount();
        int limited=network.programsWaitingForWork()+network.workloads().limited(net.sprocketgames.mainframe.core.WorkloadScheduler.Service.RECORDING);
        int ramPaused=enabled-allocation.automationCount()+(cpu.storageCapacity(actor)>0?channels-allocation.recordingCount():0);
        return new HardwareDetails(f.processors(),f.parallelUnits(),f.processing(),f.denseRam(),f.connectedBanks(),
                f.powerControllers().size(),PowerSystem.controllerRate(),power.deliveryLimit(),power.supplied(),power.idleDemand(),
                power.batteryDischarged(),PowerSystem.reserve(cpu,actor),f.drives().size(),f.graphicsControllers().size(),
                f.graphicsControllers().values().stream().mapToInt(Integer::intValue).sum(),DisplaySystem.usage(cpu,actor),
                f.networkControllers().size(),cpu.addressBook().size(),NetworkConfig.addressLimit(),AdvancedNetwork.addressCapacity(cpu),
                f.communications().size(),AdvancedNetwork.tabletRange(f.communications().values().stream().mapToInt(Integer::intValue).max().orElse(0)),
                f.quantumCommunications(),f.coolingFins().size(),f.coolantPorts().size(),power.waterUsed(),f.platters().size(),
                configured,Math.max(0,admitted-limited),configured-admitted,limited,AdvancedNetwork.usedMemoryMb(cpu),ramPaused,
                allocation.automationCount(),allocation.recordingCount(),f.graphicsControllers().keySet().stream()
                        .sorted(java.util.Comparator.comparingInt(net.sprocketgames.mainframe.core.HardwareSurvey.Pos::x)
                                .thenComparingInt(net.sprocketgames.mainframe.core.HardwareSurvey.Pos::y)
                                .thenComparingInt(net.sprocketgames.mainframe.core.HardwareSurvey.Pos::z))
                        .map(p->net.sprocketgames.mainframe.hardware.display.GraphicsNode.at((net.minecraft.server.level.ServerLevel)cpu.getLevel(),p))
                        .filter(n->n!=null && n.shape()!=null && n.shape().valid() && n.permitted(actor)).map(n->n.reading(cpu)).toList());
    }
}
