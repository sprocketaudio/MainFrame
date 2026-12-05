package net.sprocketgames.mainframe.hardware;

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
import net.sprocketgames.mainframe.core.CpuThermals;
import net.sprocketgames.mainframe.core.HardwareSurvey.*;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.hardware.power.ReservoirNetwork;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import static net.sprocketgames.mainframe.hardware.CpuInspectionPacket.*;

final class CpuInspection {
    private record Watch(CpuEntity cpu, List<Row> rows) {}
    private static final Map<UUID,Watch> viewers = new HashMap<>();
    private CpuInspection() {}

    static void install(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1")
                .playToClient(TYPE, CODEC, (packet,ctx) -> CpuInspectionScreen.receive(packet))
                .playToServer(Locate.TYPE, Locate.CODEC, (request,ctx) -> {
                    if (ctx.player() instanceof ServerPlayer player) locate(player,request);
                })
                .playToServer(Close.TYPE, Close.CODEC, (packet,ctx) -> {
                    if (ctx.player() instanceof ServerPlayer p) {
                        var watch = viewers.get(p.getUUID());
                        if (watch != null && watch.cpu.getBlockPos().equals(packet.control())) viewers.remove(p.getUUID());
                    }
                }));
        NeoForge.EVENT_BUS.addListener(CpuInspection::tick);
        NeoForge.EVENT_BUS.addListener(InspectionLocation::register);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> viewers.clear());
    }

    static void open(ServerPlayer player, ServerLevel world, BlockPos position) {
        if (!(LoadedWorld.blockEntity(world,position) instanceof CpuEntity cpu) || !allowed(player,cpu)) return;
        var rows = snapshot(player,cpu);
        viewers.put(player.getUUID(),new Watch(cpu,rows));
        PacketDistributor.sendToPlayer(player,new CpuInspectionPacket(position,Action.OPEN,rows));
    }

    private static boolean allowed(ServerPlayer player, CpuEntity cpu) {
        var pos = cpu.getBlockPos();
        return !cpu.isRemoved() && player.level() == cpu.getLevel() && player.level() instanceof ServerLevel world
                && player.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5) <= 64
                && LoadedWorld.blockEntity(world,pos) == cpu && AccessPolicy.teammate(cpu.ownerId(),player.getUUID())
                && AccessPolicy.allowed(world,pos,player.getUUID());
    }

    private static void tick(ServerTickEvent.Post event) {
        if (viewers.isEmpty() || event.getServer().getTickCount() % 10 != 0) return;
        var it = viewers.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var player = event.getServer().getPlayerList().getPlayer(entry.getKey());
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

    static Component tr(String key, Object... arguments) {
        return Component.translatable("mainframe.inspect."+key, arguments);
    }

    private static void locate(ServerPlayer player, Locate request) {
        var watch = viewers.get(player.getUUID());
        if (watch == null || !watch.cpu.getBlockPos().equals(request.control()) || !allowed(player,watch.cpu)) return;
        if (snapshot(player,watch.cpu).stream().noneMatch(row -> request.fault().equals(row.target()))) return;
        long cell = request.fault().asLong();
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
