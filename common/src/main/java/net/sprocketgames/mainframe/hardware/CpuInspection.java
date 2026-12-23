package net.sprocketgames.mainframe.hardware;

import net.sprocketgames.mainframe.watch.Abilities;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.core.ComputingResources;
import net.sprocketgames.mainframe.core.CpuThermals;
import net.sprocketgames.mainframe.core.HardwareSurvey.*;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.hardware.power.ReservoirNetwork;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;
import static net.sprocketgames.mainframe.hardware.CpuInspectionPacket.*;

public final class CpuInspection {
    private record Watch(CpuEntity cpu, List<Row> rows) {}
    private static final Map<UUID,Watch> viewers = new HashMap<>();
    private record EquipmentWatch(ServerLevel world, net.minecraft.world.level.block.Block block,
                                  net.minecraft.world.level.block.entity.BlockEntity entity, CpuInspectionPacket view) {}
    private static final Map<UUID,EquipmentWatch> equipment = new HashMap<>();
    private CpuInspection() {}

    public static void openEquipment(ServerPlayer player, ServerLevel world, BlockPos pos) {
        if (!equipmentAllowed(player,world,pos)) {
            if(player.level()==world && !player.isSpectator() && world.hasChunkAt(pos)
                    && !AccessPolicy.allowed(world,pos,player.getUUID())) PlayerFeedback.accessDenied(player);
            return;
        }
        var state=world.getBlockState(pos);
        var entity=world.getBlockEntity(pos);
        var view=equipmentView(world,pos,player,Action.OPEN);
        if(view==null){
            var part=HardwareBlocks.part(state);
            if(HardwareReadout.supports(part) || part.powerController()) PlayerFeedback.accessDenied(player);
            return;
        }
        viewers.remove(player.getUUID());
        equipment.put(player.getUUID(),new EquipmentWatch(world,state.getBlock(),entity,view));
        PacketDistributor.sendToPlayer(player,view);
    }

    private static boolean equipmentAllowed(ServerPlayer player,ServerLevel world,BlockPos pos) {
        return player.level()==world && !player.isSpectator() && world.hasChunkAt(pos)
                && player.distanceToSqr(pos.getCenter())<=Math.pow(player.blockInteractionRange()+1,2)
                && AccessPolicy.allowed(world,pos,player.getUUID());
    }

    private static CpuInspectionPacket equipmentView(ServerLevel world,BlockPos pos,ServerPlayer player,Action action) {
        var part=HardwareBlocks.part(world.getBlockState(pos));
        var rows=new ArrayList<Row>();
        if(net.sprocketgames.mainframe.hardware.power.ThermalPanel.fill(world,pos,player.getUUID(),rows)){
            return new CpuInspectionPacket(pos,action,List.copyOf(rows),"power_thermal");
        }
        String article;
        if(part.powerController() && world.getBlockEntity(pos) instanceof net.sprocketgames.mainframe.hardware.power.PowerNode power){
            var readings=power.inspection(player.getUUID());
            if(readings.length==0)return null;
            article="hardware.power";
            var description=new ArrayList<Component>();
            net.sprocketgames.mainframe.hardware.power.PowerNode.describe(readings,description::add);
            if(description.isEmpty())return null;
            rows.add(equipmentRow(description.getFirst()));
            if(readings[0]!=net.sprocketgames.mainframe.core.PowerAssembly.Fault.NONE.ordinal()){
                var location=power.readoutLocation(player.getUUID());
                if(location!=null && location.fault() && location.visible(world,player.getUUID()))
                    markFault(rows,location.target());
            }
            // PowerNode.describe returns only the status for faults where the assembly
            // cannot be measured safely. Keep that established readout behaviour.
            if(description.size()>1){
                rows.add(section("assembly"));
                rows.add(field("assembly_dimensions",Component.literal(readings[6]+" × "+readings[7]+" × "+readings[8])));
                rows.add(field("power_inputs",Component.literal(Integer.toString(readings[12]))));
                rows.add(field("batteries",Component.literal(Integer.toString(readings[2]))));
                rows.add(equipmentRow(description.get(3)));
                rows.add(section("power"));
                if(readings[0]==net.sprocketgames.mainframe.core.PowerAssembly.Fault.NONE.ordinal()){
                    rows.add(field("current_input",Component.literal(readings[13]+" FE/t")));
                    rows.add(field("power_consumption",Component.literal(readings[14]+" FE/t")));
                    rows.add(field("available_capacity",Component.literal(readings[3]+" FE/t")));
                }
                rows.add(section("energy_reserve"));
                rows.add(field("energy_reserve",Component.literal(readings[4]+" / "+readings[5]+" FE")));
                if(readings[5]>0)rows.add(meter(readings[4]/(double)readings[5]));
            }
        }else{
            article=switch(part){
                case GRAPHICS_CONTROLLER -> "hardware.graphics";
                case NETWORK_CONTROLLER -> "hardware.network";
                case DRIVE_CONTROLLER -> "production.partitions";
                case COMMUNICATIONS_ARRAY -> "tablet";
                default -> null;
            };
            if(article==null)return null;
            var report=HardwareReadout.snapshot(world,pos,player,part);
            if(report==null)return null;
            if(part==net.sprocketgames.mainframe.core.HardwareSurvey.Part.GRAPHICS_CONTROLLER
                    && world.getBlockEntity(pos) instanceof net.sprocketgames.mainframe.hardware.display.GraphicsNode graphics){
                var values=graphics.inspect(player.getUUID());
                if(values.length==20)graphicsRows(values,rows);
                else for(var line:report.lines())rows.add(equipmentRow(line));
            }else if(part==net.sprocketgames.mainframe.core.HardwareSurvey.Part.DRIVE_CONTROLLER)
                driveRows(report,rows);
            else for(var line:report.lines()) rows.add(equipmentRow(line));
            if(report.faultPosition!=null)markFault(rows,report.faultPosition);
            if(part!=net.sprocketgames.mainframe.core.HardwareSurvey.Part.DRIVE_CONTROLLER && report.fraction()>=0)
                rows.add(meter(report.fraction()));
        }
        if(!article.equals("hardware.graphics") && !article.equals("hardware.power")
                && !article.equals("production.partitions") && rows.size()>1)
            rows.add(1,new Row(false,Tone.SECTION,"",Component.translatable("mainframe.diagnostics.readings")));
        return new CpuInspectionPacket(pos,action,List.copyOf(rows),article);
    }

    private static void graphicsRows(int[] data,List<Row> rows){
        rows.add(new Row(false,data[7]!=0?Tone.READY:Tone.ERROR,"",Component.translatable(
                data[7]!=0?"mainframe.jade.online":"mainframe.gpu.offline")));
        rows.add(section("assembly"));
        rows.add(field("gpu_dimensions",Component.literal(data[0]+" × "+data[1]+" × "+data[2])));
        rows.add(field("processors",Component.literal(Integer.toString(data[3]))));
        if(data[18]>0)rows.add(field("matrix_processors",Component.literal(Integer.toString(data[18]))));
        rows.add(field("memory_blocks",Component.literal(Integer.toString(data[4]))));
        rows.add(field("display_outputs",Component.literal(data[15]+" · "+data[16]+" slots")));
        rows.add(section("performance"));
        rows.add(field("gpu_shared_capacity",Component.literal(ComputingResources.gpu(data[5]))));
        double utilisation=data[8]<=0?0:Math.clamp(data[9]/(double)data[8],0,1);
        rows.add(new Row(false,Tone.METER,"mainframe.diagnostics.field.gpu_utilisation",
                Component.literal(Double.toString(utilisation))));
        double vram=data[6]<=0?0:Math.clamp(data[17]/(double)data[6],0,1);
        rows.add(new Row(false,Tone.METER,"mainframe.diagnostics.field.vram_utilisation",Component.literal(Double.toString(vram))));
        rows.add(field("vram_usage",Component.literal(data[17]+" / "+data[6]+" MB")));
        rows.add(field("power_consumption",Component.literal(data[19]+" FE/t")));
        rows.add(section("thermal"));
        rows.add(field("temperature",Component.literal(String.format(java.util.Locale.ROOT,"%.1f °C",data[10]/10d))));
        rows.add(field("cooling",Component.literal(String.format(java.util.Locale.ROOT,"%.1f / %.1f HU/t",data[13]/10d,data[14]/10d))));
        rows.add(field("coolant_flow",Component.literal(data[12]+" mB/t")));
    }

    private static Row section(String name){
        return new Row(false,Tone.SECTION,"",Component.translatable("mainframe.diagnostics.section."+name));
    }

    private static Row field(String name,Component value){
        String key="mainframe.diagnostics.field."+name;
        return new Row(false,Tone.VALUE,key,Component.translatable(key+".value",value));
    }

    private static void markFault(List<Row> rows,BlockPos position){
        if(rows.isEmpty())return;
        var row=rows.getFirst();
        rows.set(0,new Row(false,row.tone(),row.label(),row.value(),position));
    }

    private static Row meter(double fraction){
        return new Row(false,Tone.METER,"",Component.literal(Double.toString(fraction)));
    }

    private static void driveRows(HardwareReadout report,List<Row> rows){
        var lines=report.lines();
        if(lines.isEmpty())return;
        rows.add(equipmentRow(lines.getFirst()));
        rows.add(section("storage"));
        for(int i=1;i<lines.size();i++){
            var line=lines.get(i);
            if(line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                    && text.getKey().equals("mainframe.diagnostics.partition") && text.getArgs().length==3){
                var name=text.getArgs()[0];
                if(name instanceof Component partition && partition.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents key){
                    String field=switch(key.getKey()){
                        case "mainframe.station.production.reporting" -> "reporting_storage";
                        case "mainframe.station.production.mining_partition" -> "material_data_storage";
                        default -> null;
                    };
                    if(field!=null){
                        rows.add(field(field,Component.translatable("mainframe.diagnostics.field.partition_storage.value",
                                text.getArgs()[1],text.getArgs()[2])));
                        continue;
                    }
                }
            }
            rows.add(equipmentRow(line));
            if(line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                    && text.getKey().equals("mainframe.diagnostics.storage") && report.fraction()>=0)
                rows.add(meter(report.fraction()));
        }
    }

    private static Row equipmentRow(Component line){
        var color=line.getStyle().getColor();
        var tone=color==null?Tone.DETAIL:switch(color.getValue()){
            case 0x55ff55 -> Tone.READY;
            case 0xffff55 -> Tone.WARNING;
            case 0xff5555 -> Tone.ERROR;
            default -> Tone.DETAIL;
        };
        if(line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text){
            String field=switch(text.getKey()){
                case "mainframe.diagnostics.power_input" -> "input";
                case "mainframe.diagnostics.power_supplied" -> "supplied";
                case "mainframe.jade.power_capacity" -> "capacity";
                case "mainframe.power.dimensions" -> "dimensions";
                case "mainframe.power.inputs" -> "inputs";
                case "mainframe.diagnostics.network_devices" -> "devices";
                case "mainframe.diagnostics.free_addresses" -> "free_addresses";
                case "mainframe.jade.temperature" -> "temperature";
                case "mainframe.diagnostics.storage" -> "storage";
                case "mainframe.diagnostics.gpu_vram" -> "vram";
                case "mainframe.diagnostics.cross_dimension" -> "cross_dimension";
                case "mainframe.diagnostics.range" -> "range";
                case "mainframe.diagnostics.addresses" -> "addresses";
                default -> null;
            };
            if(field!=null){
                String prefix="mainframe.diagnostics.field."+field;
                return new Row(false,Tone.VALUE,prefix,Component.translatable(prefix+".value",text.getArgs()));
            }
        }
        return new Row(false,tone,"",line);
    }

    private static void tickEquipment(ServerTickEvent.Post event){
        var it=equipment.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();
            var watch=entry.getValue();
            var pos=watch.view.control();
            var player=event.getServer().getPlayerList().getPlayer(entry.getKey());
            try(var interaction=AccessPolicy.inspection(player)){
                CpuInspectionPacket next=null;
                if(player!=null && equipmentAllowed(player,watch.world,pos)
                        && watch.world.getBlockState(pos).getBlock()==watch.block
                        && watch.world.getBlockEntity(pos)==watch.entity)
                    next=equipmentView(watch.world,pos,player,Action.UPDATE);
                if(next==null){
                    if(player!=null)PacketDistributor.sendToPlayer(player,new CpuInspectionPacket(pos,Action.CLOSE,List.of(),watch.view.article()));
                    it.remove();
                }else if(!next.rows().equals(watch.view.rows())){
                    entry.setValue(new EquipmentWatch(watch.world,watch.block,watch.entity,next));
                    PacketDistributor.sendToPlayer(player,next);
                }
            }
        }
    }

    static void install(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToClient(TYPE, CODEC, (packet,ctx) -> CpuInspectionScreen.receive(packet))
                .playToServer(Locate.TYPE, Locate.CODEC, (request,ctx) -> {
                    if (ctx.player() instanceof ServerPlayer player) locate(player,request);
                })
                .playToServer(Close.TYPE, Close.CODEC, (packet,ctx) -> {
                    if (ctx.player() instanceof ServerPlayer p) {
                        var other=equipment.get(p.getUUID());
                        if(other!=null && other.view.control().equals(packet.control())) equipment.remove(p.getUUID());
                        var watch = viewers.get(p.getUUID());
                        if (watch != null && watch.cpu.getBlockPos().equals(packet.control())) viewers.remove(p.getUUID());
                    }
                }));
        NeoForge.EVENT_BUS.addListener(CpuInspection::tick);
        NeoForge.EVENT_BUS.addListener(InspectionLocation::register);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> viewers.clear());
    }

    static void open(ServerPlayer player, ServerLevel world, BlockPos position) {
        if (!(LoadedWorld.blockEntity(world,position) instanceof CpuEntity cpu)) return;
        if (!allowed(player,cpu)) {
            if (!AccessPolicy.canUse(cpu.ownerId(),player.getUUID()) || !AccessPolicy.allowed(world,position,player.getUUID()))
                PlayerFeedback.accessDenied(player);
            return;
        }
        equipment.remove(player.getUUID());
        var rows = snapshot(player,cpu);
        viewers.put(player.getUUID(),new Watch(cpu,rows));
        PacketDistributor.sendToPlayer(player,new CpuInspectionPacket(position,Action.OPEN,rows));
    }

    private static boolean allowed(ServerPlayer player, CpuEntity cpu) {
        var pos = cpu.getBlockPos();
        return !cpu.isRemoved() && !player.isSpectator() && player.level() == cpu.getLevel() && player.level() instanceof ServerLevel world
                && Abilities.menuRange(player,pos)
                && LoadedWorld.blockEntity(world,pos) == cpu && AccessPolicy.canUse(cpu.ownerId(),player.getUUID())
                && AccessPolicy.allowed(world,pos,player.getUUID());
    }

    private static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 10 != 0) return;
        tickEquipment(event);
        var it = viewers.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            try(var interaction=AccessPolicy.inspection(player)){
                var watch = entry.getValue();
                var pos = watch.cpu.getBlockPos();
                if (player == null || !allowed(player,watch.cpu)) {
                    if (player != null) PacketDistributor.sendToPlayer(player,new CpuInspectionPacket(pos,Action.CLOSE,List.of()));
                    it.remove();
                    continue;
                }
                var rows = snapshot(player,watch.cpu);
                if (!rows.equals(watch.rows)) {
                    entry.setValue(new Watch(watch.cpu,rows));
                    PacketDistributor.sendToPlayer(player,new CpuInspectionPacket(pos,Action.UPDATE,rows));
                }
            }
        }
    }

    static Component tr(String key, Object... arguments) {
        return Component.translatable("mainframe.inspect."+key, arguments);
    }

    private static void locate(ServerPlayer player, Locate request) {
        try(var interaction=AccessPolicy.interaction(player)){
            var selected=equipment.get(player.getUUID());
            if(selected!=null && selected.view.control().equals(request.control())){
                if(!equipmentAllowed(player,selected.world,request.control())
                        || selected.world.getBlockState(request.control()).getBlock()!=selected.block
                        || selected.world.getBlockEntity(request.control())!=selected.entity)return;
                var current=equipmentView(selected.world,request.control(),player,Action.UPDATE);
                if(current!=null && current.rows().stream().anyMatch(row->request.fault().equals(row.target())))
                    showFault(player,request.fault());
                return;
            }
            var watch = viewers.get(player.getUUID());
            if (watch == null || !watch.cpu.getBlockPos().equals(request.control()) || !allowed(player,watch.cpu)) return;
            if (snapshot(player,watch.cpu).stream().noneMatch(row -> request.fault().equals(row.target()))) return;
            showFault(player,request.fault());
        }
    }

    /** Reuse the read-only inspection projection without opening a terminal session. */
    public static List<Row> visor(ServerPlayer player,BlockPos pos){
        var world=(ServerLevel)player.level();
        if(!equipmentAllowed(player,world,pos))return List.of();
        if(world.getBlockEntity(pos) instanceof CpuEntity cpu)return allowed(player,cpu)?snapshot(player,cpu):List.of();
        var report=equipmentView(world,pos,player,Action.UPDATE);
        return report==null?List.of():report.rows();
    }

    private static void showFault(ServerPlayer player,BlockPos fault){
        long cell=fault.asLong();
        net.sprocketgames.mainframe.terminal.StationRoom.sendAssemblyMarker(player,List.of(new AssemblyLocation.Box(cell,cell)));
    }

    private static String decimal(double value) { return String.format(Locale.ROOT,"%.1f",value); }
    private static List<Row> snapshot(ServerPlayer player, CpuEntity cpu) {
        var result = CpuLifecycle.report(cpu,player.getUUID());
        var rows = new Rows((ServerLevel)cpu.getLevel(),player.getUUID());
        if (result == null) {
            var message = tr(CpuLifecycle.structureAllowed(cpu,player.getUUID()) ? "pending" : "unavailable");
            rows.detail(message);
            rows.system = true;
            rows.detail(message);
            return rows.list;
        }
        if (result.status()==Status.INACCESSIBLE || result.status()==Status.SAFETY_LIMIT) {
            var message = HardwareDiagnosis.text(result.status());
            rows.row("formation",Tone.ERROR,tr("unchecked"));
            rows.located(message,result.status(),result.location());
            rows.system = true;
            rows.row("boot",Tone.ERROR,tr("blocked"));
            rows.located(message,result.status(),result.location());
            return rows.list;
        }
        var info = result.inspection();
        var power = PowerSystem.displayStatus(cpu);
        boolean live = power.online() && result == cpu.formation();
        boolean formed = result.thermal() != null && info.cpuFault() == null;
        boolean missingRam = info.modulesInspected() && result.memoryMb()<net.sprocketgames.mainframe.core.ComputingResources.OS_MB;
        boolean boardConflict = result.status().motherboardConflict();
        var loop = ReservoirNetwork.circulation(cpu);
        boolean powerFault = switch(result.status()) {
            case POWER_CONTACT, POWER_PAIR, SHARED_POWER_ASSEMBLY, POWER_BANK_LIMIT, POWER_GAP, POWER_EXTRA_CONNECTOR, POWER_INPUT_INTERIOR, POWER_INPUT_MISSING,
                    POWER_STANDARD_BATTERY_REQUIRED, POWER_ADVANCED_BATTERY_REQUIRED, POWER_CONTROLLER_LIMIT -> true;
            default -> false;
        };
        var stop=PowerSystem.stopReason(cpu);
        boolean thermalStop=stop==PowerSystem.StopReason.THERMAL;
        var powerReason = powerFault ? HardwareDiagnosis.text(result.status())
                                : result.powerControllers().isEmpty() ? tr("no_power")
                : switch(stop){
                    case DELIVERY -> tr("delivery_short",power.idleDemand(),power.deliveryLimit());
                    case STORAGE, BROWNOUT -> tr("buffer_short",power.idleDemand());
                    case THERMAL -> tr("thermal_stop",decimal(power.temperature()),PowerSystem.RESTART_TEMPERATURE);
                    case MEMORY -> HardwareDiagnosis.text(Status.RAM_REQUIRED);
                    default -> tr("no_supply");
                };
        rows.section("construction");
        rows.row("formation",formed ? Tone.READY : Tone.ERROR,tr(formed ? "formed" : "invalid"));
        rows.value("dimensions",result.width()+" × "+info.height()+" × "+info.depth());
        rows.row("board",boardConflict || info.motherboard()==null ? Tone.ERROR : Tone.VALUE,
                tr(boardConflict ? "board_conflict" : info.motherboard()==null ? "disconnected" : "connected"));
        if (boardConflict && info.cpuFault()!=null) rows.located(HardwareDiagnosis.text(info.cpuFault().reason()),info.cpuFault().reason(),info.cpuFault().position());
        if (!powerFault && !missingRam && result.status()!=Status.FORMED) rows.located(HardwareDiagnosis.text(result.status()),result.status(),result.location());
        String cpuName=cpu.programs().name(AssemblyIdentity.id(cpu,"cpu",cpu.getBlockPos()));
        if(cpuName.isEmpty())rows.section("components");
        else rows.row("components",Tone.SECTION,tr("named_components",cpuName));
        rows.value("processors",result.processors());
        rows.value("parallel",result.parallelUnits());
        rows.value("conductors",info.conductors());
        rows.value("fins",result.coolingFins().size());
        rows.value("pipes",info.pipes());
        rows.value("connectors",result.terminals());
        if (info.pipes()>0 || info.coolantCasings()>0) {
            rows.section("liquid");
            rows.value("circuits",cpu.formation()!=null ? loop.circuits() : tr("unassessed"));
            if (live) {
                rows.value("active",ThermalReadouts.heat(loop.transferred()));
                rows.value("circulation",tr(loop.flow()>0 ? "flowing":"stopped",loop.flow()));
                if (loop.flow()>0) {
                    rows.value("inlet",ThermalReadouts.temperature(loop.inlet()));
                    rows.value("outlet",ThermalReadouts.temperature(loop.outlet()));
                }
            }
        }
        rows.section("rated");
        if(info.modulesInspected())rows.value("memory",net.sprocketgames.mainframe.core.ComputingResources.memory(result.memoryMb()));
        int base = CpuThermals.baseCapacity(result.processors());
        rows.value("base",tr("work",base));
        if (formed) {
            rows.value("bonus",tr("work",result.processing()-base));
            rows.value("maximum",tr("work",result.processing()));
        }
        rows.section("operating");
        if (!live) {
            Component reason;
            if (boardConflict) reason=tr("board_conflict_offline");
            else if (info.motherboard()==null) reason=tr("board_offline");
            else if (!formed) reason=tr("cpu_offline");
            else if (missingRam) reason=HardwareDiagnosis.text(Status.RAM_REQUIRED);
            else if (result.status()!=Status.FORMED) reason=HardwareDiagnosis.text(result.status());
            else reason=powerReason;
            rows.detail(powerFault && formed ? tr("blocked_by",tr("power")) : tr("offline_reason",reason));
        }
        else {
            long usage = power.workLimit()>0 ? Math.round(100d*power.workDone()/power.workLimit()) : 0;
            rows.value("utilisation",tr("usage",usage,power.workDone(),power.workLimit()));
            rows.value("work_rate",Component.translatable("mainframe.station.work_capacity",
                    net.sprocketgames.mainframe.core.ProcessingCapacity.workPerSecond(power.workDone()),
                    net.sprocketgames.mainframe.core.ProcessingCapacity.workPerSecond(power.workLimit())));
            rows.value("consumption",power.supplied()+" FE/t");
            rows.section("thermal");
            var heat = PowerSystem.temperatures(cpu);
            Tone temperatureTone = tone(HardwareDiagnosis.thermal(false,power.workLimit()<result.processing()));
            long throttling = Math.round(100d*(result.processing()-power.workLimit())/result.processing());
            for(var field:ThermalReadouts.assembly(heat.average(),heat.hottest(),throttling,heat.generatedHeat(),heat.passiveHeat()))
                rows.row(field.key(),field.thermalSeverity()?temperatureTone:Tone.VALUE,Component.literal(field.value()));

        }

        rows.system = true;
        if (!boardConflict && info.motherboard()==null) {
            rows.row("board",Tone.ERROR,tr("disconnected"));
            rows.detail(tr("no_system"));
            return rows.list;
        }
        String blocker = boardConflict ? "board" : missingRam ? "ram" : !thermalStop && (result.status()==Status.FORMED || powerFault) ? "power" : "cpu";
        rows.row("boot",live ? Tone.READY : Tone.ERROR,live ? tr("post_ready") : missingRam && !boardConflict && formed ? tr("boot_memory") : tr("blocked_by",tr(blocker)));
        if (boardConflict) rows.located(HardwareDiagnosis.text(result.status()),result.status(),result.location());
        rows.section("hardware");
        for (Category category : Category.values()) {
            String key = category.name().toLowerCase(Locale.ROOT);
            var warning = info.diagnostics().get(category);
            String displayFault = category == Category.GRAPHICS && live
                    ? net.sprocketgames.mainframe.hardware.display.DisplaySystem.connectionFault(cpu,player.getUUID()) : null;
            Tone tone;
            if (category==Category.CPU) tone = !thermalStop && formed && (result.status()==Status.FORMED || powerFault || missingRam || boardConflict)
                    ? tone(HardwareDiagnosis.thermal(false,live && power.workLimit()<result.processing())) : Tone.ERROR;
            else if (category==Category.RAM && info.modulesInspected() && result.connectedBanks()==0) tone=Tone.ERROR;
            else if (warning!=null) tone = tone(HardwareDiagnosis.severity(warning.reason()));
            else if (displayFault!=null) tone = Tone.WARNING;
            else if (!info.modulesInspected() && category!=Category.COOLING) {
                rows.row(key,Tone.DETAIL,tr("unchecked"));
                continue;
            } else tone = switch(category) {
                case POWER -> powerFault || result.powerControllers().isEmpty()
                        || result.status()==Status.FORMED && !live && !thermalStop && stop!=PowerSystem.StopReason.MEMORY ? Tone.ERROR : Tone.READY;
                case RAM -> installed(result.connectedBanks());
                case STORAGE -> installed(result.drives().size());
                case GRAPHICS -> installed(result.graphicsControllers().size());
                case NETWORKING -> installed(result.networkControllers().size());
                case COMMUNICATIONS -> installed(result.communications().size());
                case COOLING -> !result.coolantPorts().isEmpty() && loop.circuits()==0 ? Tone.WARNING
                        : installed(result.coolingFins().size()+loop.circuits()+info.conductors());
                default -> throw new IllegalStateException();
            };
            rows.row(key,tone,tr(tone.name().toLowerCase(Locale.ROOT)));
            if (warning!=null) rows.located(HardwareDiagnosis.text(warning.reason()),warning.reason(),warning.position());
            else if (category==Category.CPU && tone==Tone.ERROR) {
                var cpuFault = info.cpuFault();
                if(thermalStop)rows.detail(powerReason);
                else {
                    var fault=cpuFault!=null?cpuFault:new Fault(result.status(),result.location());
                    rows.located(HardwareDiagnosis.text(fault.reason()),fault.reason(),fault.position());
                }
            }
            else if (category==Category.RAM && tone==Tone.ERROR) rows.detail(HardwareDiagnosis.text(Status.RAM_REQUIRED));
            else if (category==Category.POWER && tone==Tone.ERROR) {
                if(powerFault)rows.located(powerReason,result.status(),result.location());else rows.detail(powerReason);
            }
            else if (displayFault!=null) rows.detail(Component.translatable("mainframe.graphics."+displayFault));
            else if (category==Category.COOLING && tone==Tone.WARNING) rows.detail(tr("no_circuit"));
        }
        return rows.list;
    }

    private static Tone installed(int count) { return count>0 ? Tone.READY : Tone.ABSENT; }
    private static Tone tone(HardwareDiagnosis.Severity severity){
        return switch(severity){case NORMAL -> Tone.READY;case WARNING -> Tone.WARNING;case ERROR -> Tone.ERROR;};
    }
    private static final class Rows {
        final List<Row> list = new ArrayList<>();
        final ServerLevel world;
        final UUID viewer;
        Rows(ServerLevel world,UUID viewer){this.world=world;this.viewer=viewer;}
        void located(Component message,Status reason,Pos where){
            var p=where!=null && reason.hasFaultSite()?new BlockPos(where.x(),where.y(),where.z()):null;
            if(p!=null && (!LoadedWorld.loaded(world,p) || !AccessPolicy.allowed(world,p,viewer)))p=null;
            list.add(new Row(system,Tone.DETAIL,"",message,p));
        }
        boolean system;
        void row(String key,Tone tone,Component value) { list.add(new Row(system,tone,key,value)); }
        void value(String key,Object value) { row(key,Tone.VALUE,value instanceof Component c ? c : Component.literal(value.toString())); }
        void detail(Component value) { row("",Tone.DETAIL,value); }
        void section(String key) { row(key,Tone.SECTION,Component.empty()); }
    }
}
