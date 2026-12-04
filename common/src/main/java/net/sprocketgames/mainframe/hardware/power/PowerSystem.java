package net.sprocketgames.mainframe.hardware.power;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.sprocketgames.mainframe.core.CpuThermals;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.WorkloadScheduler;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.CpuLifecycle;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

/** Server-thread FE delivery and aggregate temperature for formed CPUs. */
public final class PowerSystem {
    public static final int THROTTLE_START=70;
    public static final int CRITICAL_TEMPERATURE=145;
    public static final int RESTART_TEMPERATURE=105;
    private static final int BROWNOUT_DELAY=40;
    public enum StopReason { NONE, DELIVERY, STORAGE, BROWNOUT, THERMAL, MEMORY }
    public static StopReason stopReason(CpuEntity cpu){
        var c=active.get(cpu);
        return c==null ? StopReason.NONE : c.reason;
    }
    private static final LinkedHashMap<CpuEntity, Cycle> active = new LinkedHashMap<>();

    public record Status(boolean online, int idleDemand, int supplied, int workDone, int workLimit,
                         int batteryDischarged, int waterUsed, double temperature, int deliveryLimit) {}
    private PowerSystem() {}

    static void install() {
        CpuLifecycle.listen(cpu -> active.computeIfAbsent(cpu, Cycle::new).advance(), cpu -> {
            var cycle = active.remove(cpu);
            if (cycle != null) {cycle.saveHeat();cycle.storeCells();cycle.lights(false,false);}
        });
        SupplyNetwork.install();
        ReservoirNetwork.install();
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
        cycle.recentActivity |= paid>0;
        return paid;
    }

    public sealed interface GpuSupply permits Cycle { int draw(int units); }

    /** Dispatch a tick of work to one attached card, charging the actual motherboard supply. */
    public static int requestGpuWork(CpuEntity cpu,HardwareSurvey.Pos controller,int units,int vram){
        var cycle=active.get(cpu);
        if(cycle==null || !cycle.current() || !cpu.formation().graphicsControllers().containsKey(controller))return 0;
        var card=net.sprocketgames.mainframe.hardware.display.GraphicsNode.at(cycle.world,controller);
        if(card==null || !card.permitted(cpu.ownerId()))return 0;
        return card.dispatch(cycle.tick,units,vram,cycle);
    }

    static CpuThermals coolantThermals(CpuEntity cpu) {
        var cycle=active.get(cpu);
        return cycle==null ? null : cycle.thermal;
    }

    static boolean canExchange(CpuEntity cpu){
        var cycle=active.get(cpu);
        return cycle!=null && cycle.formedThisTick();
    }
    static void recordFlow(CpuEntity cpu,int volume){
        var cycle=active.get(cpu);
        if(cycle!=null)cycle.water=(int)Math.min(Integer.MAX_VALUE,(long)cycle.water+volume);
    }

    public static WorkloadScheduler.Wait shortage(CpuEntity cpu) {
        var cycle = active.get(cpu);
        if (cycle != null && cycle.reason==StopReason.MEMORY) return WorkloadScheduler.Wait.RAM;
        if (cycle != null && cycle.reason==StopReason.THERMAL) return WorkloadScheduler.Wait.THERMAL;
        if (cycle == null || !cycle.powered || cycle.work < cycle.workLimit) return WorkloadScheduler.Wait.POWER;
        return cycle.workLimit < cpu.formation().processing() ? WorkloadScheduler.Wait.THERMAL : WorkloadScheduler.Wait.CPU;
    }

    public static WorkloadScheduler.Usage baseline(CpuEntity cpu) {
        var c = active.get(cpu);
        if (c == null) return null;
        return new WorkloadScheduler.Usage(
                new WorkloadScheduler.Job(WorkloadScheduler.Service.SYSTEM,cpu.computerId()),
                c.systemUnits,c.idleFe,c.powered ? net.sprocketgames.mainframe.core.ComputingResources.OS_MB : 0,c.powered ? WorkloadScheduler.Wait.NONE
                : shortage(cpu),c.tick);
    }
    public static void saveCells(CpuEntity cpu) {
        var cycle=active.get(cpu);
        if(cycle!=null)cycle.storeCells();
    }
    public static boolean observed(CpuEntity cpu){return active.containsKey(cpu);}

    public static Status status(CpuEntity cpu) {
        var c = active.get(cpu);
        return c == null ? new Status(false,0,0,0,0,0,0,20,0) :
                new Status(c.current(),c.idle,c.supplied,c.work,c.workLimit,c.backup,c.water,c.heat,c.deliveryLimit);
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
    public record CabinetReserve(long stored,long capacity) {}
    public static CabinetReserve cabinetReserve(PowerNode controller,java.util.UUID viewer){
        var cabinet=SupplyNetwork.group(controller);
        if(!cabinet.permits(viewer))return null;
        long stored=0,capacity=0;
        for(var battery:cabinet.batteries){
            stored+=battery.stored();
            capacity+=battery.capacity();
        }
        return new CabinetReserve(stored,capacity);
    }
    public static Reserve reserve(CpuEntity cpu,java.util.UUID viewer){
        var cycle=active.get(cpu);
        if(cycle==null || !cycle.current())return new Reserve(false,0,0,0,0);
        boolean complete=cycle.controllers.size()==cpu.formation().powerControllers().size();
        long stored=0,capacity=0;
        int count=0;
        for(var controller:cycle.controllers) {
            var assembly = SupplyNetwork.group(controller);
            if (!assembly.permits(viewer) || !assembly.permits(cpu.ownerId())) { complete=false; continue; }
            for (var bank : assembly.batteries) {
                count++;
                stored += bank.stored();
                capacity += bank.capacity();
            }
        }
        return new Reserve(complete,count,stored,capacity,cycle.charged);
    }
    public static int controllerRate(){return net.sprocketgames.mainframe.core.PowerAssembly.STANDARD_RATE;}

    public static CpuThermals.Reading temperatures(CpuEntity cpu) {
        var cycle = active.get(cpu);
        if (cycle == null || !cycle.current()) return null;
        return cycle.thermal.reading();
    }

    private static final class Cycle implements GpuSupply {
        final CpuEntity cpu;
        final ServerLevel world;
        final List<PowerNode> controllers = new ArrayList<>();
        int controllerCursor, idle, work, workLimit, supplied, backup, water, deliveryLimit;
        long tick = Long.MIN_VALUE;
        boolean powered, thermalTrip;
        long retryAt;
        StopReason reason=StopReason.NONE;
        int charged;
        long systemUnits, idleFe;
        final int[] workSamples=new int[40],supplySamples=new int[40];
        int sampleCursor,samples,recentWork,recentSupply;
        double heat;
        final CpuThermals thermal;
        final List<HardwareSurvey.Pos> computeLights;
        java.util.Set<HardwareSurvey.Pos> antennaLights = java.util.Set.of();
        boolean recentActivity;
        Boolean lastControl,lastCompute;

        void lights(boolean control,boolean compute){
            var antennas=cpu.formation()==null ? java.util.Set.<HardwareSurvey.Pos>of() : cpu.formation().quantumAntennas();
            if(lastControl==null || lastControl!=control || !antennaLights.equals(antennas)){
                setLamp(cpu.getBlockPos(),control);
                for(var p:antennaLights)if(!antennas.contains(p))setLamp(pos(p),false);
                for(var p:antennas)setLamp(pos(p),control);
                antennaLights=antennas;
            }
            if(lastCompute==null || lastCompute!=compute)for(var p:computeLights)setLamp(pos(p),compute);
            lastControl=control;lastCompute=compute;
        }
        private void setLamp(BlockPos pos,boolean value){
            if(!LoadedWorld.loaded(world,pos) || !AccessPolicy.allowed(world,pos,cpu.ownerId()))return;
            var state=world.getBlockState(pos);
            Part part = net.sprocketgames.mainframe.hardware.HardwareBlocks.part(state);
            if ((part==Part.CPU_CONTROL || part==Part.PROCESSOR || part==Part.PARALLEL_UNIT || part==Part.QUANTUM_ANTENNA) && state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)!=value)
                world.setBlock(pos,state.setValue(BlockStateProperties.LIT,value),2);
        }

        Cycle(CpuEntity cpu) {
            this.cpu = cpu;
            world = (ServerLevel)cpu.getLevel();
            double saved = NativePowerNode.readHeat(cpu);
            heat = Double.isFinite(saved) ? saved : 20;
            thermalTrip=cpu.getPersistentData().contains("thermalTrip");
            thermal=new CpuThermals(cpu.formation().thermal(),heat,net.sprocketgames.mainframe.runtime.NetworkConfig.thermals());
            var savedCells=NativePowerNode.readCells(cpu);
            if(savedCells!=null)thermal.restore(controlPosition(),savedCells);
            computeLights=cpu.formation().thermal().indicators();
        }

        boolean current() {
            return powered && formedThisTick();
        }

        boolean formedThisTick() {
            return world.getServer().isSameThread() && !cpu.isRemoved() && cpu.formation()!=null
                    && tick==world.getServer().getTickCount() && CpuLifecycle.structureAllowed(cpu,cpu.ownerId());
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
            if (consecutive && work>0) for (var controller : controllers) charge(controller);
            thermal.tick(consecutive ? Math.min(supplied,idle) : 0,consecutive ? Math.max(0,work-1) : 0);
            heat=thermal.hottest();
            tick = now;
            controllers.clear();
            work = supplied = backup = water = 0;
            idle = 1 + (geometry.processing() + 7) / 8 + geometry.connectedBanks();
            var contacts = geometry.powerControllers();
            deliveryLimit = 0;
            for (int i = 0; i < contacts.size(); i++) {
                var position = contacts.get(Math.floorMod(controllerCursor + i, contacts.size()));
                if (LoadedWorld.blockEntity(world, pos(position)) instanceof PowerNode controller
                        && controller.role().powerController() && SupplyNetwork.group(controller).permits(cpu.ownerId())) {
                    controllers.add(controller);
                    deliveryLimit += controller.rate();
                }
            }
            if (!contacts.isEmpty()) controllerCursor = (controllerCursor + 1) % contacts.size();
            boolean wasTripped=thermalTrip;
            thermalTrip=thermalTrip ? heat>RESTART_TEMPERATURE : heat>=CRITICAL_TEMPERATURE;
            if(thermalTrip!=wasTripped){
                if(thermalTrip)cpu.getPersistentData().putBoolean("thermalTrip",true);
                else cpu.getPersistentData().remove("thermalTrip");
                cpu.setChanged();
            }
            reason=admitIdle(now);
            powered=reason==StopReason.NONE;
            idleFe += supplied;
            if (powered) { work = 1; systemUnits++; }
            if((now & 15)==0 || lastControl==null || lastControl!=powered){
                lights(powered,powered && recentActivity);
                recentActivity=false;
            }
            double throttle = Math.clamp((CRITICAL_TEMPERATURE-heat)/(CRITICAL_TEMPERATURE-THROTTLE_START),0,1);
            workLimit = powered ? Math.max(1, (int)(geometry.processing() * throttle)) : 0;
            if ((now & 15L) == 0) saveHeat();
        }

        private StopReason admitIdle(long now) {
            if(thermalTrip)return StopReason.THERMAL;
            if(idle>deliveryLimit)return StopReason.DELIVERY;
            if(now<retryAt)return StopReason.BROWNOUT;
            int available = 0;
            for (var controller : controllers) {
                int stored = controller.stored();
                int limit = controller.deliverable(tick);
                for (var bank : SupplyNetwork.group(controller).batteries) {
                    if (stored >= limit) break;
                    stored += bank.stored();
                }
                available += Math.min(stored, limit);
                if (available >= idle) break;
            }
            if (available < idle) {
                retryAt = now + BROWNOUT_DELAY;
                return StopReason.STORAGE;
            }
            if(cpu.formation().memoryMb() < net.sprocketgames.mainframe.core.ComputingResources.OS_MB) return StopReason.MEMORY;
            draw(idle);
            return StopReason.NONE;
        }

        @Override public int draw(int wanted) {
            int delivered = 0;
            for (var controller : controllers) {
                if (!SupplyNetwork.group(controller).permits(cpu.ownerId())) continue;
                int take = Math.min(wanted - delivered, controller.deliverable(tick));
                int buffered = controller.drain(take);
                controller.deliver(buffered);
                delivered += buffered;
                if (delivered == wanted) break;
            }
            if (delivered < wanted) {
                for (var controller : controllers) {
                    var assembly = SupplyNetwork.group(controller);
                    if (!assembly.permits(cpu.ownerId())) continue;
                    int remaining = Math.min(wanted - delivered, controller.deliverable(tick));
                    for (var battery : assembly.batteries) {
                        if (remaining == 0) break;
                        int used = battery.drain(remaining);
                        controller.deliver(used);
                        backup += used;
                        delivered += used;
                        remaining -= used;
                    }
                    if (delivered == wanted) break;
                }
            }
            supplied += delivered;
            return delivered;
        }

        private void charge(PowerNode controller) {
            var assembly = SupplyNetwork.group(controller);
            if (!assembly.permits(cpu.ownerId())) return;
            int spare = Math.min(controller.stored(), controller.remainingPrevious(tick));
            if (spare == 0) return;
            for (var battery : assembly.batteries) {
                int moved = battery.add(spare);
                charged+=moved;
                controller.drain(moved);
                controller.deliver(moved);
                spare -= moved;
                if (spare == 0) break;
            }
        }

        private HardwareSurvey.Pos controlPosition() {
            var p=cpu.getBlockPos();
            return new HardwareSurvey.Pos(p.getX(),p.getY(),p.getZ());
        }
        private void storeCells() {
            cpu.getPersistentData().putIntArray("thermalCells",thermal.snapshot(controlPosition()));
        }
        void saveHeat() {
            cpu.getPersistentData().putDouble("temperature", heat);
            var chunk=LoadedWorld.chunk(world,cpu.getBlockPos());
            if(chunk!=null && chunk.getBlockEntity(cpu.getBlockPos())==cpu)NativePowerNode.markHeatDirty(chunk);
        }
    }
    private static BlockPos pos(HardwareSurvey.Pos position) {
        return new BlockPos(position.x(), position.y(), position.z());
    }
}
