package net.sprocketgames.basecontrol.hardware.power;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.basecontrol.core.HardwareSurvey;
import net.sprocketgames.basecontrol.core.WorkloadScheduler;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Part;
import net.sprocketgames.basecontrol.hardware.CpuEntity;
import net.sprocketgames.basecontrol.hardware.CpuLifecycle;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;
import net.sprocketgames.basecontrol.runtime.LoadedWorld;

/** Server-thread FE delivery and aggregate temperature for formed CPUs. */
public final class PowerSystem {
    public static final int THROTTLE_START=70;
    private static final LinkedHashMap<CpuEntity, Cycle> active = new LinkedHashMap<>();

    public record Status(boolean online, int idleDemand, int supplied, int workDone, int workLimit,
                         int batteryDischarged, int waterUsed, double temperature, int deliveryLimit) {}
    private PowerSystem() {}

    static void install() {
        CpuLifecycle.listen(cpu -> active.computeIfAbsent(cpu, Cycle::new).advance(), cpu -> {
            var cycle = active.remove(cpu);
            if (cycle != null) cycle.saveHeat();
        });
        CpuLifecycle.onInspect((player, cpu) -> inspect(player, cpu.getBlockPos(), cpu.formation()));
        NeoForge.EVENT_BUS.addListener(PowerSystem::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent event) ->
                active.values().forEach(Cycle::saveHeat));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> active.clear());
    }

    private static void tick(ServerTickEvent.Pre event) {
        if (!event.getServer().isRunning()) return;
        // Idle FE and cooling are physical tick costs, including on computers with no open terminal.
        // The workload dispatcher separately limits polling, graph execution and disk work.
        for (var cycle : active.values())
            if (!cycle.cpu.isRemoved() && cycle.cpu.formation() != null) cycle.advance();
    }

    public static boolean canRun(ServerLevel level, BlockPos control) {
        if (!(LoadedWorld.blockEntity(level,control) instanceof CpuEntity cpu)) return false;
        Cycle cycle = active.get(cpu);
        return cycle != null && cycle.current();
    }

    public static int requestWork(CpuEntity cpu, int requestedUnits) {
        Cycle cycle = active.get(cpu);
        if (requestedUnits <= 0 || cycle == null || !cycle.current()) return 0;
        int wanted = Math.min(requestedUnits, cycle.workLimit - cycle.work);
        if (wanted <= 0) return 0;
        int paid = cycle.draw(wanted);
        cycle.work += paid;
        cycle.heat = Math.min(600, cycle.heat + paid * 0.035);
        return paid;
    }

    public static WorkloadScheduler.Wait shortage(CpuEntity cpu) {
        var cycle = active.get(cpu);
        if (cycle == null || !cycle.powered || cycle.work < cycle.workLimit) return WorkloadScheduler.Wait.POWER;
        return cycle.workLimit < cpu.formation().processing() ? WorkloadScheduler.Wait.THERMAL : WorkloadScheduler.Wait.CPU;
    }

    public static WorkloadScheduler.Usage baseline(CpuEntity cpu) {
        var c = active.get(cpu);
        if (c == null) return null;
        return new WorkloadScheduler.Usage(
                new WorkloadScheduler.Job(WorkloadScheduler.Service.SYSTEM,cpu.computerId()),
                c.systemUnits,c.idleFe,0,c.powered ? WorkloadScheduler.Wait.NONE
                : WorkloadScheduler.Wait.POWER,c.tick);
    }
    public static boolean observed(CpuEntity cpu){return active.containsKey(cpu);}

    public static Status status(CpuEntity cpu) {
        var c = active.get(cpu);
        return c == null ? new Status(false,0,0,0,0,0,0,20,0) :
                new Status(c.current(),c.idle,c.supplied,c.work,c.workLimit,c.backup,c.water,c.heat,c.onlineControllers * PowerNode.DELIVERY);
    }
    public static Status displayStatus(CpuEntity cpu){
        var live=status(cpu);
        var cycle=active.get(cpu);
        if(!live.online() || cycle.samples==0)return live;
        int work=Math.min(live.workLimit(),Math.round((float)cycle.recentWork/cycle.samples));
        int supply=Math.round((float)cycle.recentSupply/cycle.samples);
        return new Status(true,live.idleDemand(),supply,work,live.workLimit(),live.batteryDischarged(),
                live.waterUsed(),live.temperature(),live.deliveryLimit());
    }
    public record Reserve(boolean complete,int count,long stored,long capacity,int charged) {}
    public static Reserve reserve(CpuEntity cpu,java.util.UUID viewer){
        var cycle=active.get(cpu);
        if(cycle==null || !cycle.current())return new Reserve(false,0,0,0,0);
        boolean complete=cycle.controllers.size()==cpu.formation().powerControllers().size();
        var seen=new java.util.HashSet<BlockPos>();
        long stored=0,capacity=0;
        int count=0;
        for(var controller:cycle.controllers)for(var face:Direction.values()){
            var pos=controller.getBlockPos().relative(face);
            if(!seen.add(pos))continue;
            if(!LoadedWorld.loaded(cycle.world,pos) || !AccessPolicy.allowed(cycle.world,pos,viewer)){
                complete=false;continue;
            }
            if(LoadedWorld.blockEntity(cycle.world,pos) instanceof PowerNode node && node.role()==Part.BACKUP_BATTERY){
                if(!node.canReadBackupCharge(viewer) || !node.canReadBackupCharge(cpu.ownerId())){complete=false;continue;}
                count++;stored+=node.stored();capacity+=node.capacity();
            }
        }
        return new Reserve(complete,count,stored,capacity,cycle.charged);
    }
    public static int controllerRate(){return PowerNode.DELIVERY;}

    public static void inspect(ServerPlayer actor, BlockPos control, HardwareSurvey.Result formation) {
        ServerLevel level = (ServerLevel) actor.level();
        if (formation == null ||
                !(LoadedWorld.blockEntity(level,control) instanceof CpuEntity cpu)
                || !AccessPolicy.teammate(cpu.ownerId(), actor.getUUID()) || !AccessPolicy.allowed(level, control, actor.getUUID())) return;
        Status s = status(cpu);
        actor.sendSystemMessage(Component.translatable(s.online() ? "basecontrol.power.online" : "basecontrol.power.offline",
                s.supplied(), s.idleDemand(), s.workDone(), s.workLimit(), Math.round(s.temperature()),
                s.batteryDischarged(), s.waterUsed(), s.deliveryLimit()));
    }

    private static final class Cycle {
        final CpuEntity cpu;
        final ServerLevel world;
        final net.minecraft.world.level.chunk.LevelChunk cpuChunk;
        final List<PowerNode> controllers = new ArrayList<>();
        int controllerCursor, coolerCursor, idle, work, workLimit, supplied, backup, water, onlineControllers;
        long tick = Long.MIN_VALUE;
        boolean powered;
        int charged;
        long systemUnits, idleFe;
        final int[] workSamples=new int[40],supplySamples=new int[40];
        int sampleCursor,samples,recentWork,recentSupply;
        double heat;

        Cycle(CpuEntity cpu) {
            this.cpu = cpu;
            world = (ServerLevel)cpu.getLevel();
            cpuChunk = LoadedWorld.chunk(world,cpu.getBlockPos());
            double saved = NativePowerNode.readHeat(cpu);
            heat = Double.isFinite(saved) ? Math.clamp(saved, 20, 600) : 20;
        }

        boolean current() {
            if (!world.getServer().isSameThread() || cpu.formation() == null || cpu.isRemoved()
                    || !CpuLifecycle.structureAllowed(cpu,cpu.ownerId())) return false;
            return powered && tick == world.getServer().getTickCount();
        }

        void advance() {
            long now = world.getServer().getTickCount();
            if (tick == now) return;
            boolean consecutive = tick == now - 1;
            if(consecutive && powered){
                recentWork+=work-workSamples[sampleCursor];
                recentSupply+=supplied-supplySamples[sampleCursor];
                workSamples[sampleCursor]=work;
                supplySamples[sampleCursor]=supplied;
                sampleCursor=(sampleCursor+1)%workSamples.length;
                samples=Math.min(samples+1,workSamples.length);
            }else if(samples>0){
                java.util.Arrays.fill(workSamples,0);
                java.util.Arrays.fill(supplySamples,0);
                sampleCursor=samples=recentWork=recentSupply=0;
            }
            var geometry = cpu.formation();
            powered = false;
            if (!CpuLifecycle.structureAllowed(cpu,cpu.ownerId())) {
                controllers.clear();
                return;
            }
            // Move unused input into the separate battery only after the preceding work cycle ends.
            charged=0;
            if (consecutive) for (var controller : controllers) charge(controller);
            tick = now;
            controllers.clear();
            work = supplied = backup = water = 0;
            idle = 1 + (geometry.processing() + 7) / 8 + geometry.connectedBanks();
            var contacts = geometry.powerControllers();
            for (int i = 0; i < contacts.size(); i++) {
                var controller = nodeAt(pos(contacts.get(Math.floorMod(controllerCursor++, contacts.size()))), Part.POWER_CONTROLLER);
                if (controller != null) controllers.add(controller);
            }
            onlineControllers = controllers.size();
            powered = draw(idle) == idle;
            idleFe += supplied;
            if (powered) { work = 1; systemUnits++; }
            int fins = geometry.coolingFins().size();
            heat = Math.max(20, heat + supplied * 0.008 - (heat - 20) * (0.002 + 0.0015 * fins));
            var coolers = geometry.waterCoolers();
            for (int i = 0; heat > 24 && i < coolers.size(); i++) {
                var cooler = nodeAt(pos(coolers.get(Math.floorMod(coolerCursor++, coolers.size()))), Part.WATER_COOLER);
                if (cooler != null) {
                    int used = cooler.drain(2);
                    water += used;
                    heat = Math.max(20, heat - 0.075 * used);
                }
            }
            double throttle = Math.clamp(1 - (heat - THROTTLE_START) / 80, 0.25, 1);
            workLimit = powered ? Math.max(1, (int)(geometry.processing() * throttle)) : 0;
            if ((now & 15L) == 0) saveHeat();
        }

        private PowerNode nodeAt(BlockPos position, Part role) {
            if (!(LoadedWorld.blockEntity(world,position) instanceof PowerNode module)
                    || module.role() != role || !module.permits(cpu.ownerId())) return null;
            return module;
        }

        private int draw(int wanted) {
            int delivered = 0;
            for (var controller : controllers) {
                if (delivered >= wanted) break;
                if (!controller.permits(cpu.ownerId())) continue;
                int permitted = Math.min(wanted - delivered, controller.deliverable(tick));
                int fed = controller.drain(permitted);
                if (fed < permitted) {
                    for (var face : Direction.values()) {
                        var battery = nodeAt(controller.getBlockPos().relative(face), Part.BACKUP_BATTERY);
                        if (battery != null) {
                            int fromReserve = battery.drain(permitted - fed);
                            backup += fromReserve;
                            fed += fromReserve;
                        }
                        if (fed == permitted) break;
                    }
                }
                controller.deliver(fed);
                delivered += fed;
            }
            supplied += delivered;
            return delivered;
        }

        private void charge(PowerNode controller) {
            if (!controller.permits(cpu.ownerId())) return;
            int spare = Math.min(controller.stored(), controller.remainingPrevious(tick));
            if (spare == 0) return;
            for (var face : Direction.values()) {
                var battery = nodeAt(controller.getBlockPos().relative(face), Part.BACKUP_BATTERY);
                if (battery == null) continue;
                int moved = battery.add(spare);
                charged+=moved;
                controller.drain(moved);
                controller.deliver(moved);
                spare -= moved;
                if (spare == 0) break;
            }
        }

        void saveHeat() {
            cpu.getPersistentData().putDouble("temperature", heat);
            if (cpuChunk != null) NativePowerNode.markHeatDirty(cpuChunk);
        }
    }
    private static BlockPos pos(HardwareSurvey.Pos position) {
        return new BlockPos(position.x(), position.y(), position.z());
    }
}
