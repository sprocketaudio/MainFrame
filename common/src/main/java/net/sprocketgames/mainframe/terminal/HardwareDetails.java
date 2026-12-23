package net.sprocketgames.mainframe.terminal;

import java.util.UUID;
import java.util.Map;
import net.sprocketgames.mainframe.core.StorageUsage;
import net.sprocketgames.mainframe.core.WorkloadScheduler.Service;
import net.sprocketgames.mainframe.hardware.StorageSnapshot;
import net.sprocketgames.mainframe.core.HardwareSurvey.Category;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.display.DisplaySystem;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.hardware.power.ReservoirNetwork;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.runtime.NetworkConfig;

/** Read-only measurements for an authorised desktop refresh. */
record HardwareDetails(boolean integrated,int processors,int parallel,int normalBudget,boolean dense,int banks,int controllers,
                       int controllerRate,int delivery,int supplied,int idle,int backupUsed,PowerSystem.Reserve reserve,
                       int drives,int gpus,int displayCapacity,DisplaySystem.Usage displays,
                       int networkControllers,int addresses,int networkLimit,int effectiveAddresses,boolean invalidCableRoute,
                       int arrays,int range,boolean quantum,int fins,int coolantPorts,int waterUsed,int platterCount,
                       int usedMemoryMb,int availableMemoryMb,int ramPaused, Map<Service,Integer> memoryReservations,StorageUsage storage,java.util.List<net.sprocketgames.mainframe.hardware.display.GraphicsNode.Reading> cards,
                       HardwareAssemblies.Page assemblies,HardwareAlerts alerts,PowerSystem.Meter powerMeter){
    double ratedDemand(){
        if(cards.size()!=gpus)return Double.NaN;
        double total=net.sprocketgames.mainframe.core.WorkEnergy.ratedCpu(normalBudget,banks);
        for(var card:cards)total+=net.sprocketgames.mainframe.core.GraphicsCard.Processor.STANDARD.fullLoad()*card.processors()
                +net.sprocketgames.mainframe.core.GraphicsCard.Processor.MATRIX.fullLoad()*card.matrixProcessors();
        return total;
    }
    int gpuWork(){return cards.stream().mapToInt(card->card.used()).sum();}
    int gpuCapacity(){return cards.stream().mapToInt(card->card.effective()).sum();}
    int thermallyLostGpuCapacity(){return cards.stream().filter(c->c.thermalLimited()).mapToInt(c->Math.max(0,c.rated()-c.effective())).sum();}
    int gpuRated(){return cards.stream().mapToInt(card->card.rated()).sum();}
    int vramMb(){return cards.stream().mapToInt(card->card.vram()).sum();}
    int reservedVramMb(){return cards.stream().mapToInt(card->card.reservedMb()).sum();}
    static HardwareDetails read(CpuEntity cpu,UUID actor,PowerSystem.Status power,int selection){
        var f=cpu.formation();
        if(f==null || !power.online())return null;
        var network=AdvancedNetwork.forCpu(cpu);
        if(network==null)return null;
        var allocation=network.allocation();
        int enabled=cpu.programs().enabledCount(), channels=cpu.recordingChannels().size();
        int ramPaused=enabled-allocation.automationCount()+(cpu.storageCapacity(actor)>0?channels-allocation.recordingCount():0);
        var cards=f.graphicsControllers().keySet().stream()
                        .sorted(java.util.Comparator.comparingInt(net.sprocketgames.mainframe.core.HardwareSurvey.Pos::x)
                                .thenComparingInt(net.sprocketgames.mainframe.core.HardwareSurvey.Pos::y)
                                .thenComparingInt(net.sprocketgames.mainframe.core.HardwareSurvey.Pos::z))
                        .map(p->net.sprocketgames.mainframe.hardware.display.GraphicsNode.at((net.minecraft.server.level.ServerLevel)cpu.getLevel(),p))
                        .filter(n->n!=null && n.shape()!=null && n.shape().valid() && n.permitted(actor)).map(n->n.reading(cpu)).toList();
        var reserve=PowerSystem.reserve(cpu,actor);
        var displays=DisplaySystem.usage(cpu,actor);
        var storage = StorageSnapshot.read(cpu, actor, selection==Category.STORAGE.ordinal()+1);
        var memory = network.memoryReservations();
        int usedMemory = AdvancedNetwork.usedMemoryMb(cpu);
        var powerMeter=PowerSystem.meter(cpu);
        var alerts=HardwareAlerts.read(cpu,actor,network,power,powerMeter,cards,displays,ramPaused);
        var cooling=selection==Category.COOLING.ordinal()+1?ReservoirNetwork.installation(cpu,actor):null;
        int coolantPorts=f.coolantPorts().size();
        for(var card:cards){
            var shape=f.inspection().cards().get(new Pos(card.x(),card.y(),card.z()));
            if(shape!=null)coolantPorts+=shape.ports().size();
        }
        int circulation=cooling==null?0:cooling.circuits().stream().mapToInt(ReservoirNetwork.Circuit::flow).sum();
        return new HardwareDetails(cpu.advanced()!=null,f.processors(),f.parallelUnits(),f.processing(),f.denseRam(),f.connectedBanks(),
                f.powerControllers().size(),PowerSystem.controllerRate(),power.deliveryLimit(),power.supplied(),power.idleDemand(),
                power.batteryDischarged(),reserve,f.drives().size(),f.graphicsControllers().size(),
                f.graphicsControllers().values().stream().mapToInt(Integer::intValue).sum(),displays,
                f.networkControllers().size(),cpu.addressBook().size(),NetworkConfig.addressLimit(),AdvancedNetwork.addressCapacity(cpu),network.invalidCableRoute(),
                f.communications().size(),AdvancedNetwork.tabletRange(f.communications().values().stream().mapToInt(Integer::intValue).max().orElse(0)),
                f.quantumCommunications(),f.coolingFins().size(),coolantPorts,circulation,f.platters().size(),
                usedMemory,Math.max(0,f.memoryMb()-usedMemory),ramPaused,memory,storage.total(),
                cards,HardwareAssemblies.read(cpu,actor,selection,cards,alerts,power,cooling,storage),alerts,powerMeter);
    }
}
