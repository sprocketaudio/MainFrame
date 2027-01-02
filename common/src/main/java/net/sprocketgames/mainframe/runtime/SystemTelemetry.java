package net.sprocketgames.mainframe.runtime;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import net.sprocketgames.mainframe.core.StarterRule.Reading;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.power.*;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import static net.sprocketgames.mainframe.core.StarterRule.Input.*;

/** Channels scoped to one computer. Their identities never enter the network address book. */
public final class SystemTelemetry {
    private static final Set<Input> GRAPHICS=EnumSet.of(GPU_WORK,GPU_CAPACITY,GPU_UTILISATION,VRAM_USED,VRAM_CAPACITY,GPU_TEMPERATURE,GPU_THROTTLING);
    private static final Set<Input> PRODUCTION=EnumSet.of(MANUFACTURING_WORKING,MANUFACTURING_INPUT,MANUFACTURING_OUTPUT);
    private static final Set<Input> STORAGE=EnumSet.of(STORAGE_USED,STORAGE_CAPACITY);
    private static final Set<Input> BATTERY=EnumSet.of(STORED_FE,FE_CAPACITY,FE_PERCENT);
    private static final Set<Input> COOLING=EnumSet.of(COOLANT_CIRCULATION,COOLANT_TEMPERATURE,COOLANT_HEAT);
    private static final Set<Input> CARD_CHANNELS=EnumSet.copyOf(GRAPHICS);
    private static final Set<Input> CPU_CHANNELS=EnumSet.of(CPU_WORK,CPU_UTILISATION,CPU_TEMPERATURE,CPU_THROTTLING,COOLANT_CIRCULATION,COOLANT_TEMPERATURE,COOLANT_HEAT);
    private static final Set<Input> TOTALS=EnumSet.range(CPU_UTILISATION,MANUFACTURING_OUTPUT);
    private static final Set<Input> OTHER=EnumSet.of(RAM_USED,CPU_FREE_RULES,CPU_SUPPLY,CPU_BACKUP_DRAW,CPU_FREE_STORAGE,
            CPU_FREE_ADDRESSES,MINING_WORK,MINING_STORAGE);
    static {
        var counts=EnumSet.range(UNREAD_NOTIFICATIONS,ACTIVE_CRITICAL_FAULTS);
        OTHER.addAll(counts);
        TOTALS.addAll(counts);
        TOTALS.add(CPU_THROTTLING);
        CARD_CHANNELS.addAll(COOLING);
        TOTALS.addAll(EnumSet.range(CPU_TEMPERATURE,CPU_FREE_ADDRESSES));
        TOTALS.addAll(BATTERY);
        TOTALS.addAll(COOLING);
    }
    enum Kind { SYSTEM, CPU, CARD, BANK, DISK, POWER, MACHINE, OTHER, BIO }
    private final AdvancedNetwork network;
    private final CpuEntity cpu;
    private final Map<UUID,Source> sources=new LinkedHashMap<>();
    private HardwareSurvey.Result formation;
    private List<UUID> machines,ports;

    SystemTelemetry(AdvancedNetwork network,CpuEntity cpu){this.network=network;this.cpu=cpu;}
    private void refresh(){
        if(formation==cpu.formation() && Objects.equals(ports,network.simulationIds()) && Objects.equals(machines,network.machineIds())){
            machines=network.machineIds();
            return;
        }
        formation=cpu.formation();machines=network.machineIds();sources.clear();
        if(formation==null)return;
        add(Kind.SYSTEM,cpu.getBlockPos(),null);
        add(Kind.CPU,cpu.getBlockPos(),null);
        formation.graphicsControllers().keySet().forEach(p->add(Kind.CARD,block(p),null));
        formation.bankMemoryMb().keySet().forEach(p->add(Kind.BANK,block(p),null));
        formation.powerControllers().forEach(p->add(Kind.POWER,block(p),null));
        formation.platters().forEach(p->add(Kind.DISK,block(p),null));
        ports=network.simulationIds();
        for(var port:ports){
            UUID binding=cpu.bindingId("BIO/"+port);
            sources.put(binding,new Source(binding,Kind.BIO,null,port));
        }
        machines.forEach(id->add(Kind.MACHINE,null,id));
        add(Kind.OTHER,cpu.getBlockPos(),null);
    }
    private static BlockPos block(Pos p){return new BlockPos(p.x(),p.y(),p.z());}
    private static Pos point(BlockPos p){return new Pos(p.getX(),p.getY(),p.getZ());}
    private static String productionPath(UUID machine){return Kind.MACHINE+"/"+machine;}
    UUID productionId(UUID machine){return cpu.bindingId(productionPath(machine));}
    public static UUID productionId(UUID computer,UUID machine){
        return net.sprocketgames.mainframe.hardware.ComputerConfiguration.bindingId(computer,productionPath(machine));
    }
    ControlEndpoint production(UUID id,UUID actor){
        if(id==null || id.version()!=3)return null;
        refresh();
        var source=sources.get(id);
        if(source!=null && source.kind==Kind.BIO && source.visible(actor))return source;
        return source!=null && source.kind==Kind.MACHINE?network.machine(source.machineId,actor):null;
    }
    private void add(Kind kind,BlockPos pos,UUID machine){
        UUID id=machine==null?cpu.bindingId(kind+"/"+pos.asLong()):productionId(machine);
        sources.put(id,new Source(id,kind,pos,machine));
    }
    Source find(UUID id,UUID actor){
        if(id==null || id.version()!=3)return null;
        refresh();
        var source=sources.get(id);
        return source!=null && source.visible(actor)?source:null;
    }
    List<AdvancedNetwork.Entry> entries(UUID actor,List<AdvancedNetwork.Entry> devices,boolean routed){
        refresh();
        var result=new ArrayList<AdvancedNetwork.Entry>();
        if(!network.permits(actor) || !CpuLifecycle.structureAllowed(cpu,actor) || formation==null)return devices;
        for(var source:sources.values()){
            // Already-saved channels resolve SYSTEM by ID. New selections use the specific source.
            if(source.kind==Kind.SYSTEM || source.kind==Kind.MACHINE && (routed || !devices.isEmpty()))continue;
            if(source.kind==Kind.OTHER)result.addAll(devices);
            if(!source.hardwareVisible(actor))continue;
            if(source.kind==Kind.BIO){
                var node=network.chamber(source.machineId,actor);
                if(node!=null)result.add(new AdvancedNetwork.Entry(source.id,"bio_simulation_controller",node.getBlockPos(),
                        StationPlatform.dimension((ServerLevel)node.getLevel()),cpu.addressBook().address(source.machineId),routed));
                continue;
            }
            var machine=source.kind==Kind.MACHINE?network.machine(source.machineId,actor):null;
            result.add(new AdvancedNetwork.Entry(source.id,"system",machine==null?source.pos:machine.getBlockPos(),
                    StationPlatform.dimension(machine==null?world():(ServerLevel)machine.getLevel()),0,routed));
        }
        return result;
    }
    private ServerLevel world(){return (ServerLevel)cpu.getLevel();}
    public final class Source implements ControlEndpoint {
        private final UUID id,machineId;
        private final Kind kind;
        private final BlockPos pos;
        private Source(UUID id,Kind kind,BlockPos pos,UUID machine){this.id=id;this.kind=kind;this.pos=pos;machineId=machine;}
        boolean productionSource(){return kind==Kind.MACHINE;}
        // A survey can recreate this adapter. The binding belongs to the computer,
        // and the physical target must still be installed for every cached read.
        CpuEntity host(){return cpu;}
        Object target(UUID actor){
            return switch(kind){
                case MACHINE -> network.machine(machineId,actor);
                case BIO -> network.chamber(machineId,actor);
                case POWER, CARD, DISK -> LoadedWorld.blockEntity(world(),pos);
                case BANK -> world().getBlockState(pos);
                case CPU, SYSTEM, OTHER -> cpu;
            };
        }
        boolean visible(UUID actor){
            if(!network.permits(actor) || !CpuLifecycle.structureAllowed(cpu,actor))return false;
            return hardwareVisible(actor);
        }
        boolean hardwareVisible(UUID actor){
            if(kind==Kind.BIO)return network.chamber(machineId,actor)!=null;
            if(kind==Kind.MACHINE)return network.machine(machineId,actor)!=null;
            if(kind==Kind.CARD){var card=GraphicsNode.at(world(),point(pos));return card!=null && card.shape()!=null && card.shape().valid() && card.permitted(actor);}
            return kind==Kind.SYSTEM || LoadedWorld.loaded(world(),pos) && AccessPolicy.allowed(world(),pos,actor);
        }
        private BioNode chamber(){
            return kind==Kind.BIO?network.chamber(machineId,cpu.ownerId()):null;
        }
        public String name(UUID actor){
            if(kind==Kind.BIO){var n=chamber();return n==null?"":n.label();}
            if(kind==Kind.SYSTEM)return net.minecraft.network.chat.Component.translatable("mainframe.station.service.system").getString();
            if(kind==Kind.OTHER)return net.minecraft.network.chat.Component.translatable("mainframe.station.telemetry_other").getString();
            if(kind==Kind.MACHINE){
                var machine=network.machine(machineId,actor);
                return machine==null?"":machine.displayName(cpu);
            }
            if(kind==Kind.DISK){
                return LoadedWorld.blockEntity(world(),pos) instanceof DriveEntity drive && drive.allows(actor)?net.minecraft.network.chat.Component.translatable("mainframe.station.system_source",drive.displayName(cpu)).getString():"";
            }
            String type=switch(kind){case CPU->"cpu";case CARD->"graphics";case BANK->"ram";case POWER->"power";default->throw new IllegalStateException();};
            return net.minecraft.network.chat.Component.translatable("mainframe.station.system_source",AssemblyIdentity.name(cpu,type,pos)).getString();
        }
        @Override public UUID deviceId(){return id;}
        @Override public UUID ownerId(){return cpu.ownerId();}
        @Override public boolean canAct(UUID actor){return kind==Kind.BIO && visible(actor) && chamber()!=null;}
        @Override public boolean controlOutput(UUID actor,UUID host,boolean on){
            return canAct(actor) && cpu.computerId().equals(host) && chamber().allowWork(host,on);
        }
        @Override public void releaseOutput(UUID host){var n=chamber();if(n!=null)n.release(host);}
        @Override public Set<Input> measurements(UUID actor){
            return switch(kind){
                case BIO->Set.of(STORED_FLUID,FLUID_CAPACITY,FLUID_PERCENT,MANUFACTURING_WORKING,MANUFACTURING_PAUSED,MANUFACTURING_BLOCKED);
                case SYSTEM->TOTALS;case OTHER->OTHER;case CPU->CPU_CHANNELS;case CARD->CARD_CHANNELS;case BANK->Set.of(RAM_CAPACITY);
                case DISK->STORAGE;case POWER->BATTERY;case MACHINE->{
                    var m=network.machine(machineId,actor);
                    yield m==null?Set.of():m.measurements(actor);
                }
            };
        }
        @Override public Reading readMeasurement(UUID actor,Input input){
            return readMeasurement(actor,input,"");
        }
        @Override public Reading readMeasurement(UUID actor,Input input,String resource){
            if(!visible(actor))return Reading.missing();
            if(kind==Kind.MACHINE)return network.machine(machineId,actor).readMeasurement(actor,input,resource);
            if(!measurements(actor).contains(input) || !resource.isEmpty())return Reading.missing();
            long now=world().getGameTime();
            if(kind==Kind.BIO){var n=chamber();return n==null?Reading.missing():n.reading(input,actor,now);}
            if(kind==Kind.BANK)return Reading.of(formation.bankMemoryMb().get(point(pos)),now);
            if(kind==Kind.POWER)return LoadedWorld.blockEntity(world(),pos) instanceof PowerNode node?node.readStorage(actor,input,now):Reading.missing();
            if(PRODUCTION.contains(input)){
                long total=0;
                for(var id:machines){
                    var m=network.machine(id,actor);
                    if(m==null)continue;
                    var reading=m.readMeasurement(actor,input);
                    if(!reading.available())return Reading.missing();
                    total+=reading.value();
                }
                return Reading.of(total,now);
            }
            if(input==MINING_WORK)return Reading.of(MiningService.performed(cpu,now),now);
            if(GRAPHICS.contains(input)){
                long used=0,capacity=0,rated=0,vram=0,reserved=0;double peak=Double.NaN;
                var cards=kind==Kind.CARD?Set.of(point(pos)):formation.graphicsControllers().keySet();
                for(var at:cards){
                    var card=GraphicsNode.at(world(),at);
                    if(card==null || card.shape()==null || !card.shape().valid() || !card.permitted(actor))return Reading.missing();
                    var value=card.reading(cpu);
                    used+=value.used();capacity+=value.effective();rated+=value.rated();vram+=value.vram();reserved+=value.reservedMb();
                    if(value.hasCompute())peak=Double.isNaN(peak)?value.hottest():Math.max(peak,value.hottest());
                }
                return switch(input){
                    case GPU_WORK->Reading.of(used,now);case GPU_CAPACITY->Reading.of(capacity,now);
                    case GPU_UTILISATION->Reading.storage(input,used,capacity,now);
                    case VRAM_USED->Reading.of(reserved,now);case VRAM_CAPACITY->Reading.of(vram,now);
                    case GPU_THROTTLING->Reading.storage(input,rated-capacity,rated,now);
                    default->Double.isNaN(peak)?Reading.missing():Reading.of(Math.round(peak),now);
                };
            }
            if(STORAGE.contains(input) || input==MINING_STORAGE){
                var disks=cpu.mountedPlatters(actor);
                if(disks.isEmpty() && !formation.platters().isEmpty())return Reading.missing();
                long total=0;boolean found=false;
                for(var disk:disks){
                    if(kind==Kind.DISK && !disk.getBlockPos().equals(pos))continue;
                    found=true;
                    total+=input==STORAGE_CAPACITY?SignaturePlatter.CAPACITY:input==MINING_STORAGE && !disk.mining()?0:disk.usedMb();
                }
                return kind==Kind.DISK && !found?Reading.missing():Reading.of(total,now);
            }
            if(BATTERY.contains(input)){
                long stored=0,max=0;
                for(var at:formation.powerControllers()){
                    if(!(LoadedWorld.blockEntity(world(),block(at)) instanceof PowerNode node))return Reading.missing();
                    var sample=node.readStorage(actor,FE_PERCENT,now);
                    if(!sample.available())return Reading.missing();
                    stored+=sample.stored();max+=sample.capacity();
                }
                return Reading.storage(input,stored,max,now);
            }
            if(COOLING.contains(input)){
                var cooling=switch(kind){
                    case CPU -> ReservoirNetwork.circulation(cpu);
                    case CARD -> ReservoirNetwork.circulation(cpu,point(pos));
                    default -> ReservoirNetwork.systemCirculation(cpu);
                };
                return switch(input){
                    case COOLANT_CIRCULATION->Reading.of(cooling.flow(),now);
                    case COOLANT_HEAT->Reading.of(Math.round(1000*cooling.transferred()),now);
                    default->cooling.flow()>0?Reading.of(Math.round(cooling.outlet()*input.sampleDivisor()),now):Reading.missing();
                };
            }
            return switch(input){
                case RAM_CAPACITY->Reading.of(formation.memoryMb(),now);
                case RAM_USED->Reading.of(AdvancedNetwork.usedMemoryMb(cpu),now);
                case CPU_SUPPLY->Reading.of(PowerSystem.displayStatus(cpu).supplied(),now);
                case CPU_UTILISATION->{var p=PowerSystem.displayStatus(cpu);yield Reading.storage(input,p.workDone(),p.workLimit(),now);}
                default->CpuMeasurements.computer(cpu,actor,input);
            };
        }
    }
}
