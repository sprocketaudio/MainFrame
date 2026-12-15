package net.sprocketgames.mainframe.terminal;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.*;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.hardware.display.DisplaySystem;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis.Severity;
import net.sprocketgames.mainframe.hardware.power.*;
import net.sprocketgames.mainframe.runtime.*;
import static net.sprocketgames.mainframe.core.ComputingResources.*;

/** Details for the selected Hardware category, projected from the current authorised formation. */
final class HardwareAssemblies {
    record Metric(String label,String value,Severity severity) {}
    record MetricGroup(String name,List<Metric> metrics) {}
    record Section(String kind,Pos anchor,String summary,String status,List<Metric> metrics,String name,Severity severity,Fault unformed,List<MetricGroup> groups,StorageUsage storage,String advice) {
        Section { if(groups==null)groups=List.of(); }
        Section(String kind,Pos anchor,String summary,String status,List<Metric> metrics){this(kind,anchor,summary,status,metrics,"",Severity.NORMAL,null,List.of(),null,"");}
        Section named(CpuEntity cpu){return new Section(kind,anchor,summary,status,metrics,AssemblyIdentity.name(cpu,kind,block(anchor)),severity,unformed,groups,storage,advice);}
        Section severity(Severity value){return new Section(kind,anchor,summary,status,metrics,name,value,unformed,groups,storage,advice);}
        Section withGroups(List<MetricGroup> value){return new Section(kind,anchor,summary,status,metrics,name,severity,unformed,value,storage,advice);}
        Section withStorage(StorageUsage value){return new Section(kind,anchor,summary,status,metrics,name,severity,unformed,groups,value,advice);}
        Section withAdvice(String value){return new Section(kind,anchor,summary,status,metrics,name,severity,unformed,groups,storage,value);}
        Section withFault(Fault fault,boolean installed){
            var severity=HardwareDiagnosis.severity(fault.reason());
            var updated=new ArrayList<>(metrics);
            updated.addFirst(m("fault",HardwareDiagnosis.text(fault.reason()).getString(),severity));
            String status=installed?this.status:severity==Severity.ERROR?"invalid":"limited";
            return new Section(kind,anchor,summary,status,List.copyOf(updated),name,this.severity.highest(severity),installed?null:fault,groups,storage,advice);
        }
    }
    record Page(String dimension,Category category,List<Section> sections,Fault warning) {}
    private static Pos pos(BlockPos p){return new Pos(p.getX(),p.getY(),p.getZ());}
    private static BlockPos block(Pos p){return new BlockPos(p.x(),p.y(),p.z());}
    private static String dims(int w,int h,int d){return w+" × "+h+" × "+d;}
    private static String decimal(double v,String unit){return String.format(Locale.ROOT,"%.1f %s",v,unit);}
    private static Metric m(String label,Object value){return m(label,value,Severity.NORMAL);}
    private static Metric m(String label,Object value,Severity severity){return new Metric(label,String.valueOf(value),severity);}
    private static void addThermalMetrics(List<Metric> metrics, List<ThermalReadouts.Field> readings, Severity severity){
        for(var field:readings)metrics.add(m(field.key(),field.value(),field.thermalSeverity()?severity:Severity.NORMAL));
    }
    private static Section section(String kind,Pos p,String summary,String status,Metric... metrics){
        return new Section(kind,p,summary,status,List.of(metrics));
    }
    static String storageRatio(StorageUsage disk) {
        String used = disk.complete() ? memory(disk.usedMb()) : disk.accessible()==0
                ? net.minecraft.network.chat.Component.translatable("mainframe.station.unavailable").getString()
                : net.minecraft.network.chat.Component.translatable("mainframe.hardware.ui.storage.at_least",memory(disk.usedMb())).getString();
        String capacity = memory(disk.capacityMb());
        if (!disk.layoutComplete()) capacity = net.minecraft.network.chat.Component.translatable(disk.capacityMb()==0
                ? "mainframe.station.unavailable" : "mainframe.hardware.ui.storage.at_least",capacity).getString();
        return used+" / "+capacity;
    }
    static Page read(CpuEntity cpu,UUID actor,int selection,List<GraphicsNode.Reading> cards,HardwareAlerts alerts,PowerSystem.Status power,
                     ReservoirNetwork.Installation cooling,StorageSnapshot storage){
        if(selection<1 || selection>Category.values().length || !CpuLifecycle.structureAllowed(cpu,actor))return null;
        var category=Category.values()[selection-1];
        var f=cpu.formation();
        var info=f.inspection();
        var world=(ServerLevel)cpu.getLevel();
        var sections=new ArrayList<Section>();
        switch(category){
            case CPU -> {
                var heat=alerts.severity(HardwareAlerts.Reading.CPU_TEMPERATURE);
                var metrics=new ArrayList<>(List.of(m("dimensions",dims(f.width(),info.height(),info.depth())),m("processors",f.processors()),
                    m("parallel",f.parallelUnits()),m("connectors",f.terminals()),m("conductors",info.conductors()),m("pipes",info.pipes()),
                    m("fins",f.coolingFins().size())));
                var temperature=PowerSystem.temperatures(cpu);
                if(temperature!=null && f.processing()>0){
                    int base=CpuThermals.baseCapacity(f.processors());
                    var loop=ReservoirNetwork.circulation(cpu);
                    metrics.add(m("base_capacity",base+" MIPS"));
                    metrics.add(m("parallel_bonus",(f.processing()-base)+" MIPS"));
                    metrics.add(m("cpu_draw",String.format(java.util.Locale.US,"%,.1f FE/t",PowerSystem.meter(cpu).cpu())));
                    long throttling=Math.round(100d*(f.processing()-power.workLimit())/f.processing());
                    addThermalMetrics(metrics,ThermalReadouts.assembly(temperature.average(),temperature.hottest(),throttling,
                            temperature.generatedHeat(),temperature.passiveHeat()),heat);
                    if(loop.circuits()>0)metrics.add(m("active",ThermalReadouts.heat(loop.transferred())));
                }
                String status=heat==Severity.ERROR?"thermal_trip":heat==Severity.WARNING?"throttled":"online";
                sections.add(new Section("cpu",pos(cpu.getBlockPos()),f.processing()+" MIPS",status,metrics).severity(heat));
            }
            case RAM -> f.bankMemoryMb().forEach((p,capacity)->{
                int modules=info.bankModules().get(p);
                int each = capacity / modules;
                String type = net.minecraft.network.chat.Component.translatable(each==ComputingResources.MB_PER_GB
                        ? "block.mainframe.ram" : "block.mainframe.dense_ram").getString();
                sections.add(section("ram",p,memory(capacity),"connected",m("memory_type",type),m("modules",modules),
                        m("module_capacity",memory(each)),m("total_capacity",memory(capacity))));
            });
            case POWER -> {
                for(var p:f.powerControllers()){
                    if(!(LoadedWorld.blockEntity(world,block(p)) instanceof PowerNode node))continue;
                    var data=node.inspection(actor);
                    if(data.length!=15)continue;
                    boolean valid=data[0]==PowerAssembly.Fault.NONE.ordinal();
                    var metrics=new ArrayList<>(List.of(
                            m("dimensions",dims(data[6],data[7],data[8])),m("inputs",data[12]),m("batteries",data[2]),
                            m("charge",data[4]+" / "+data[5]+" FE")));
                    if(valid){
                        metrics.add(m("received",data[13]+" FE/t"));
                        metrics.add(m("delivered",data[14]+" FE/t"));
                    }
                    var reserve=valid?PowerSystem.cabinetReserve(node,actor):null;
                    var severity=valid?Severity.NORMAL:Severity.ERROR;
                    if(reserve!=null && reserve.capacity()>0){
                        metrics.add(m("backup",reserve.stored()+" / "+reserve.capacity()+" FE"));
                    }
                    String status=valid?"formed":"invalid";
                    sections.add(new Section("power",p,data[3]+" FE/t",status,metrics).severity(severity));
                }
            }
            case STORAGE -> storage.drives().forEach((p, disk) -> {
                var severity = disk.complete() ? Severity.NORMAL : Severity.WARNING;
                String status = disk.complete() ? "connected" : disk.accessible()==0 ? "unavailable" : "limited";
                sections.add(section("storage",p,memory(disk.capacityMb()),status,
                        m("accessible_platters",disk.accessible()+" / "+disk.installed(),severity),
                        m("occupied",storageRatio(disk),severity)).severity(severity).withStorage(disk));
            });
            case GRAPHICS -> {
                for(var c:cards){
                    var p=new Pos(c.x(),c.y(),c.z());
                    var shape=info.cards().get(p);
                    var heat=HardwareAlerts.graphicsThermal(c);
                    boolean measured = c.hasCompute();
                    var metrics=new ArrayList<>(List.of(m("dimensions",dims(c.width(),c.height(),c.depth())),m("processors",c.processors()),
                            m("vram_modules",c.memory()),m("power_draw",c.powerFe()+" FE/t"),
                            m("rated",gpu(c.rated())),m("effective",gpu(c.effective()),heat),
                            m("work",gpu(c.used())),m("vram",memory(c.reservedMb())+" / "+memory(c.vram())),
                            m("average",measured?ThermalReadouts.temperature(c.average()):"·",heat),
                            m("hottest",measured?ThermalReadouts.temperature(c.hottest()):"·",heat),
                            m("throttling",c.throttling()+"%",heat),
                            m("generated",measured?ThermalReadouts.heat(c.generated()):"·"),
                            m("passive",measured?ThermalReadouts.heat(c.passive()):"·"),
                            m("active",c.circuits()>0?ThermalReadouts.heat(c.active()):"·"),
                            m("outputs",shape==null?"·":shape.displayOutputs().size()),
                            m("display_capacity",shape==null?"·":shape.displaySlots())));
                    if(c.powerLimited())metrics.addFirst(m("fault",net.minecraft.network.chat.Component.translatable(
                            "mainframe.hardware.ui.gpu_power_wait").getString(),Severity.WARNING));
                    if(c.matrixProcessors()>0)metrics.add(2,m("matrix_processors",c.matrixProcessors()));
                    if(measured){
                        metrics.add(m("mining_work",gpu(c.miningWork())));
                        metrics.add(m("synthesis_work",gpu(c.used()-c.miningWork())));
                    }
                    if(c.circuits()>0){
                        metrics.add(m("circulation",c.flow()+" mB/t"));
                        metrics.add(m("cooling_circuits",c.circuits()));
                        metrics.add(m("coolant_inlet",c.flow()>0?ThermalReadouts.temperature(c.inlet()):"·"));
                        metrics.add(m("coolant_outlet",c.flow()>0?ThermalReadouts.temperature(c.outlet()):"·"));
                    }
                    var displays=DisplaySystem.cardDisplays(cpu,block(p),actor);
                    boolean displayWarning=displays.fault()!=null || displays.waiting()>0;
                    if(displays.waiting()>0)metrics.add(m("waiting_displays",displays.waiting(),Severity.WARNING));
                    if(displays.fault()!=null)metrics.addFirst(m("fault",net.minecraft.network.chat.Component.translatable("mainframe.graphics."+displays.fault()).getString(),Severity.WARNING));
                    String status=c.trip()?"thermal_trip":heat==Severity.WARNING?"throttled":
                            displayWarning || c.powerLimited()?"limited":c.online()?"online":"unavailable";
                    var section = new Section("graphics",p,gpu(c.rated())+" · "+memory(c.vram()),status,metrics)
                            .severity(displayWarning || c.powerLimited()?heat.highest(Severity.WARNING):heat);
                    sections.add(c.thermalLimited()?section.withAdvice("graphics.card_cooling_advice"):section);
                }
            }
            case NETWORKING -> f.networkControllers().forEach(p->sections.add(section("networking",p,
                    String.valueOf(HardwareSurvey.ADDRESSES_PER_CONTROLLER),"connected")));
            case COMMUNICATIONS -> f.communications().forEach((p,count)->sections.add(section("communications",p,
                    String.valueOf(AdvancedNetwork.tabletRange(count)),"connected",m("antennas",count))));
            case COOLING -> {
                for(var v:cooling.vessels()){
                    var flow=v.flow()==0?Severity.WARNING:Severity.NORMAL;
                    var metrics=new ArrayList<>(List.of(m("volume",v.volume()+" / "+v.capacity()+" mB",v.volume()==0?flow:Severity.NORMAL),
                            m("circulation",v.flow()+" mB/t",flow),m("blocks",v.blocks())));
                    metrics.add(m("temperature",v.volume()>0?decimal(v.temperature(),"°C"):"·"));
                    sections.add(new Section("reservoir",pos(v.anchor()),v.capacity()+" mB",v.flow()>0?"circulating":"no_flow",metrics).severity(flow));
                }
                for(var c:cooling.circuits()){
                    var flow=c.flow()==0?Severity.WARNING:Severity.NORMAL;
                    var metrics=new ArrayList<>(List.of(m("segments",c.segments()),m("circulation",c.flow()+" mB/t",flow)));
                    metrics.add(m("inlet",c.flow()>0?decimal(c.supply(),"°C"):"·"));
                    metrics.add(m("outlet",c.flow()>0?decimal(c.returned(),"°C"):"·"));
                    metrics.add(m("heat_rejected",c.flow()>0?ThermalReadouts.heat(c.rejected()):"·"));
                    if(c.flow()>0 && c.exchanged()!=0)metrics.add(m("heat_exchanged",ThermalReadouts.heat(c.exchanged())));
                    var groups=c.devices().stream()
                            .sorted(Comparator.comparing(ReservoirNetwork.DeviceCooling::card,
                                    Comparator.nullsFirst(Comparator.comparing(HardwareAssemblies::block))))
                            .map(device->{
                                var card=device.card();
                                String name=card==null?AssemblyIdentity.name(cpu,"cpu",cpu.getBlockPos()):
                                        AssemblyIdentity.name(cpu,"graphics",block(card));
                                return new MetricGroup(name,List.of(
                                        m("coolant_inlet",ThermalReadouts.temperature(device.inlet())),m("coolant_outlet",ThermalReadouts.temperature(device.outlet())),
                                        m("active",ThermalReadouts.heat(device.transferred())),m("circulation",decimal(device.flow(),"mB/t")),
                                        m("cooling_circuits",device.circuits())));
                            }).toList();
                    sections.add(new Section("circuit",pos(c.source()),c.flow()+" mB/t",c.flow()>0?"circulating":"no_flow",metrics)
                            .severity(flow).withGroups(groups));
                }
            }
        }
        info.assemblyFaults().forEach((key,issue)->{
            if(key.category()!=category || !AccessPolicy.allowed(world,block(key.anchor()),actor))return;
            if(category==Category.GRAPHICS){
                var node=GraphicsNode.at(world,key.anchor());
                if(node!=null && !node.permitted(actor))return;
            }
            var site=issue.position();
            var fault=site!=null && !AccessPolicy.allowed(world,block(site),actor)?new Fault(issue.reason(),null):issue;
            for(int i=0;i<sections.size();i++){
                var section=sections.get(i);
                if(section.anchor().equals(key.anchor())){
                    sections.set(i,section.withFault(fault,true));
                    return;
                }
            }
            String kind=category.name().toLowerCase(Locale.ROOT);
            sections.add(section(kind,key.anchor(),"","").withFault(fault,false));
        });
        sections.sort(Comparator.comparing(Section::kind).thenComparing(s->block(s.anchor())));
        var warning=info.diagnostics().get(category);
        if(warning!=null && warning.position()!=null && !AccessPolicy.allowed(world,block(warning.position()),actor))
            warning=new Fault(warning.reason(),null);
        return new Page(StationPlatform.dimension(world),category,sections.stream().map(s->s.named(cpu)).toList(),warning);
    }
}
