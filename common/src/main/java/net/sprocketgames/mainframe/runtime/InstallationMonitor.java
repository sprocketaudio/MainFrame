package net.sprocketgames.mainframe.runtime;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.sprocketgames.mainframe.hardware.power.ReservoirNetwork;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.hardware.display.DisplaySystem;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import static net.sprocketgames.mainframe.core.FaultTracker.Issue.*;
import static net.sprocketgames.mainframe.core.WorkloadScheduler.Wait;

/** Observes one computer's existing survey and supervised endpoints. No discovery or peer traversal. */
final class InstallationMonitor {
    private final AdvancedNetwork host;
    private final Consumer<FaultTracker.Event> post;
    private final ArrayDeque<UUID> queue=new ArrayDeque<>();
    private final Set<UUID> present=new HashSet<>();
    private long nextSurvey;
    private PowerSystem.StopReason lastStop=PowerSystem.StopReason.NONE;
    InstallationMonitor(AdvancedNetwork host){
        this.host=host;
        post=event->NotificationService.fault(host.cpu(),event);
    }

    void tick(long now){
        var cpu=host.cpu();
        var actor=cpu.ownerId();
        if(actor==null || cpu.formation()==null || !PowerSystem.observed(cpu))return;
        var reason=PowerSystem.stopReason(cpu);
        if(lastStop==PowerSystem.StopReason.NONE && reason!=PowerSystem.StopReason.NONE)cpu.faults.interrupted(cpu.computerId(),false);
        boolean check=reason!=lastStop || Math.floorMod(now+cpu.computerId().hashCode(),20)==0;
        lastStop=reason;
        if(!check && queue.isEmpty())return;
        if(!CpuLifecycle.structureAllowed(cpu,actor))return;
        if(check)hardware(cpu,actor,now,reason);
        if(!host.online()){
            queue.clear();present.clear();
            cpu.faults.interrupted(cpu.computerId(),true);
            return;
        }
        if(queue.isEmpty() && now>=nextSurvey){
            nextSurvey=now+40;
            present.clear();
            queue.addAll(host.machineIds());
            queue.addAll(host.sensors().keySet());
            queue.addAll(host.actuators().keySet());
            if(queue.isEmpty())cpu.faults.reconcile(present,now,post);
        }
        for(int i=0;i<8 && !queue.isEmpty();i++){
            UUID id=queue.removeFirst();
            if(inspect(cpu,actor,id,now))present.add(id);
            if(queue.isEmpty())cpu.faults.reconcile(present,now,post);
        }
    }

    private boolean inspect(CpuEntity cpu,UUID actor,UUID id,long now){
        boolean sensor=host.sensors().containsKey(id);
        if(!sensor && !host.actuators().containsKey(id)){
            var machine=host.machine(id,actor);
            if(machine==null)return false;
            var name=machine.displayName(cpu);
            cpu.faults.contact(id,"machine",name);
            try(var frame=cpu.faults.inspect(id,name,now,post)){machine.observeFaults(frame);}
            return true;
        }
        var device=host.localEndpoint(id,sensor,actor);
        if(device==null || device.peripheralName()==null)return false;
        instrument(cpu.faults,device,actor,host.deviceName(device,actor),sensor,now,post);
        return true;
    }

    static void instrument(FaultTracker tracker,ControlEndpoint device,UUID actor,String name,boolean sensor,
                           long now,Consumer<FaultTracker.Event> post){
        var id=device.deviceId();
        // Saved peripherals on native equipment remain configurable, but do not
        // raise parallel faults for equipment already monitored by the computer.
        if(device instanceof BlockEntity mounted && mounted.getLevel() instanceof ServerLevel world
                && device.inspectionVisible(actor) && net.sprocketgames.mainframe.hardware.InstrumentTargets.managed(
                        world.getBlockState(PeripheralConfig.target(mounted)))){
            tracker.contact(id,"native",name);
            return;
        }
        if(sensor){
            var input=device.monitoredInput();
            var value=StarterRule.Reading.missing();
            String assembly=null;
            if(input!=null && input.automaticFault()!=null && device.inspectionVisible(actor)){
                if(device.measurements(actor).contains(input))value=device.readMeasurement(actor,input);
                if(device instanceof BlockEntity block && block.getLevel() instanceof ServerLevel world)
                    assembly=ReservoirNetwork.instrumentScope(world,PeripheralConfig.target(block),actor);
            }
            tracker.sensor(id,name,input,value,now,post,assembly);
        }else{
            tracker.contact(id,"actuator",name);
            try(var frame=tracker.inspect(id,name,now,post)){
                if(!device.canAct(actor))frame.warn(ACTUATOR);
            }
        }
    }

    static void stopped(FaultTracker.Frame frame,PowerSystem.StopReason reason){
        switch(reason){
            case THERMAL -> frame.critical(CPU_HEAT,"cpu_shutdown");
            case MEMORY -> frame.critical(RAM,"memory_stop");
            case DELIVERY -> frame.observe("POWER","delivery",2,40,"");
            case BROWNOUT,STORAGE -> frame.observe("POWER","blackout",2,40,"");
            default -> {}
        }
    }

    static void power(FaultTracker.Frame frame,PowerSystem.Meter meter,PowerSystem.Reserve reserve,boolean throttled){
        boolean assist=meter.batteryAssist();
        if(assist || meter.deficit())frame.observe("POWER",assist?"assist":"power",1,100,"");
        if(reserve.complete() && reserve.capacity()>0)
            frame.battery(reserve.stored(),reserve.capacity(),assist || meter.deficit() || meter.netDischarge()>0);
        if(throttled)frame.warn(CPU_HEAT);
    }

    private void hardware(CpuEntity cpu,UUID owner,long now,PowerSystem.StopReason reason){
        var survey=cpu.formation();
        var power=PowerSystem.status(cpu);
        var frame=cpu.faults.inspect(cpu.computerId(),"",now,post);
        // Offline computers cannot confirm recovery of their dependent workloads.
        if(reason!=PowerSystem.StopReason.NONE){
            stopped(frame,reason);
            return;
        }
        if(!power.online())return;
        try(frame){
            var meter=PowerSystem.meter(cpu);
            var reserve=PowerSystem.reserve(cpu,owner);
            boolean throttled=power.workLimit()<survey.processing();
            power(frame,meter,reserve,throttled);
            for(var entry:survey.inspection().diagnostics().entrySet()){
                var fault=entry.getValue().reason();
                frame.observe("module_"+entry.getKey(),"module."+entry.getKey().name(),
                        HardwareDiagnosis.severity(fault)==HardwareDiagnosis.Severity.ERROR?2:1,80,fault.name());
            }
            if(host.waiting()>0)frame.warn(ADDRESSES);
            if(host.invalidCableRoute() || !host.online() && cpu.faults.hasContacts())frame.warn(NETWORK);
            if(cpu.programs().enabledCount()>host.allocation().automationCount())frame.warn(RAM);
            if(!cpu.recordingChannels().isEmpty()){
                if(cpu.storageCapacity(owner)==0)frame.warn(RECORDING);
                else if(cpu.recordingChannels().size()>host.allocation().recordingCount())frame.warn(RAM);
            }
            for(var job:host.workloads().usage()){
                if(job.waiting()==Wait.RAM && job.job().service()!=WorkloadScheduler.Service.MANUFACTURING)frame.warn(RAM);
                if(job.waiting()==Wait.CPU && !throttled && !meter.deficit() && now-job.lastWork()>80)frame.warn(CPU);
                if(job.waiting()==Wait.STORAGE && job.job().service()==WorkloadScheduler.Service.RECORDING)frame.warn(RECORDING);
            }
            boolean heat=false;
            var world=(ServerLevel)cpu.getLevel();
            for(var pos:survey.graphicsControllers().keySet()){
                var card=GraphicsNode.at(world,pos);
                if(card==null || card.shape()==null || !card.shape().valid() || !card.permitted(owner))continue;
                var gpu=card.reading(cpu);
                String key="gpu:"+pos.x()+","+pos.y()+","+pos.z();
                if(gpu.trip() || gpu.thermalLimited()){
                    heat=true;
                    frame.observe(key,gpu.trip()?"gpu_shutdown":"gpu_heat",gpu.trip()?2:1,gpu.trip()?0:100,gpu.name());
                }
                if(gpu.powerLimited() && !meter.deficit())frame.warn(GPU_POWER,gpu.name());
            }
            var jobs=MiningService.resourceWait(cpu,now);
            if(jobs.storage())frame.warn(STORAGE);
            if(jobs.vram())frame.warn(VRAM);
            if(!heat && MiningService.missingProcessor(cpu))frame.warn(GRAPHICS);
            if(DisplaySystem.connectionFault(cpu,owner)!=null || DisplaySystem.usage(cpu,owner).waiting()>0)frame.warn(DISPLAY);
        }
    }
}
