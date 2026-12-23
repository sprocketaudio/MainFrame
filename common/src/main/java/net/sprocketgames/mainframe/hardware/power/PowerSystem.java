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
import net.sprocketgames.mainframe.core.WorkEnergy;
import net.sprocketgames.mainframe.core.GpuScheduler;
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

    private static Cycle[] tickCycles;

    public record Status(boolean online, int idleDemand, int supplied, int workDone, int workLimit,
                         int batteryDischarged, int waterUsed, double temperature, int deliveryLimit) {}
    public record Meter(double incoming,double idle,double cpu,double gpu,double demand,double charge,double discharge,
                        boolean deficit,boolean sustainedDischarge){
        public double consumption(){return idle+cpu+gpu;}
        public double netDischarge(){return discharge-charge;}
        public boolean batteryAssist(){return sustainedDischarge && netDischarge()>0 && demand>incoming;}
        public double unmetDemand(){return Math.max(0,demand-consumption());}
    }
    public static Meter meter(CpuEntity cpu){
        var cycle=active.get(cpu);
        return cycle==null?new Meter(0,0,0,0,0,0,0,false,false):cycle.meter.reading();
    }
    private PowerSystem() {}

    static void install() {
        CpuLifecycle.listen(cpu -> {
            tickCycles = null;
            active.computeIfAbsent(cpu, Cycle::new).advance();
        }, cpu -> {
            var cycle = active.remove(cpu);
            if (cycle != null) {
                tickCycles = null;
                cycle.retire();
            }
        });
        SupplyNetwork.install();
        ReservoirNetwork.install();
        NeoForge.EVENT_BUS.addListener(PowerSystem::tick);
        NeoForge.EVENT_BUS.addListener(PowerSystem::snow);
        NeoForge.EVENT_BUS.addListener(net.sprocketgames.mainframe.hardware.SnowMelt::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent event) ->
                active.values().forEach(Cycle::saveHeat));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> { active.clear(); tickCycles = null; net.sprocketgames.mainframe.hardware.SnowMelt.clear(); });
    }

    private static void tick(ServerTickEvent.Pre event) {
        if (!event.getServer().isRunning()) return;
        // Idle FE and cooling are physical tick costs, including on computers with no open terminal.
        // The workload dispatcher separately limits polling, graph execution and disk work.
        if (tickCycles == null) tickCycles = active.values().toArray(Cycle[]::new);
        for (var cycle : tickCycles) cycle.advance();
    }

    private static void snow(ServerTickEvent.Post event) {
        if (!event.getServer().isRunning()) return;
        if (tickCycles == null) tickCycles = active.values().toArray(Cycle[]::new);
        for (var cycle : tickCycles) cycle.clearSnow();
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
        int before=cycle.supplied;
        int paid=cycle.payWork(wanted,WorkEnergy.MODULAR_COST);
        cycle.cpuDraw+=cycle.supplied-before;
        cycle.work += paid;
        cycle.recentActivity |= paid>0;
        return paid;
    }

    public enum Burst { READY, OFFLINE, RATING, CPU, POWER }

    /** Check or buy one indivisible, power-inclusive slice of the current CPU cycle. */
    public record Headroom(int rating, int free, long stored, long capacity, int deliverable, boolean throttled) {}

    /** The same tick and controller limits used by burst admission, including work already reserved. */
    public static Headroom headroom(CpuEntity cpu) {
        var cycle=active.get(cpu);
        if(cycle==null || !cycle.current() || !cycle.validSupply())return null;
        long stored=0, capacity=0, available=0;
        for(var contact:cycle.controllers){
            if(!contact.group().permits(cpu.ownerId()))continue;
            var controller=contact.controller();
            long bank=controller.stored();
            capacity+=controller.capacity();
            for(var battery:contact.group().batteries){
                bank+=battery.stored();
                capacity+=battery.capacity();
            }
            stored+=bank;
            available+=cycle.delivery(controller,bank);
        }
        int rating=cycle.formation.processing();
        return new Headroom(rating,Math.max(0,cycle.workLimit-cycle.work),stored,capacity,
                (int)Math.min(Integer.MAX_VALUE,available),cycle.workLimit<rating);
    }

    public static Burst burst(CpuEntity cpu,int minimumMips,int work,int fe,boolean commit){
        Cycle cycle=active.get(cpu);
        if(cycle==null || cpu.advanced()!=null || !cycle.current())return Burst.OFFLINE;
        if(cycle.formation.processing()<minimumMips)return Burst.RATING;
        // The OS step is already in cycle.work. Every caller pays its entire slice.
        if(work<1 || work>cycle.workLimit-cycle.work)return Burst.CPU;
        if(fe<1 || !cycle.canDeliver(fe))return Burst.POWER;
        if(commit){
            cycle.work+=work;
            cycle.demandQuarters+=4L*fe;
            int drawn=cycle.drawFe(fe);
            cycle.cpuDraw+=drawn;
            if(drawn!=fe){cycle.work-=work;return Burst.POWER;}
            cycle.recentActivity=true;
        }
        return Burst.READY;
    }

    public record GpuDraw(int units,int fe) {}
    public sealed interface GpuSupply permits Cycle { GpuDraw draw(int units,int quartersPerUnit); }

    /** Dispatch a tick of work to one attached card, charging the actual motherboard supply. */
    public static GpuScheduler.Work requestGpuWork(CpuEntity cpu,HardwareSurvey.Pos controller,GpuScheduler.Kind kind,GpuScheduler.Work work){
        var cycle=active.get(cpu);
        if(cycle==null || !cycle.current() || !cycle.formation.graphicsControllers().containsKey(controller))return GpuScheduler.Work.ZERO;
        var card=net.sprocketgames.mainframe.hardware.display.GraphicsNode.at(cycle.world,controller);
        if(card==null || !card.permitted(cpu.ownerId()) || !cycle.validSupply())return GpuScheduler.Work.ZERO;
        return card.dispatch(cycle.tick,kind,work,cycle);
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
        if (cycle != null && cycle.validSupply() && cycle.reason==StopReason.MEMORY) return WorkloadScheduler.Wait.RAM;
        if (cycle != null && cycle.validSupply() && cycle.reason==StopReason.THERMAL) return WorkloadScheduler.Wait.THERMAL;
        if (cycle == null || !cycle.current() || cycle.work < cycle.workLimit) return WorkloadScheduler.Wait.POWER;
        return cycle.workLimit < cycle.formation.processing() ? WorkloadScheduler.Wait.THERMAL : WorkloadScheduler.Wait.CPU;
    }

    public static WorkloadScheduler.Usage baseline(CpuEntity cpu) {
        var c = active.get(cpu);
        if (c == null) return null;
        boolean online = c.current();
        return new WorkloadScheduler.Usage(
                new WorkloadScheduler.Job(WorkloadScheduler.Service.SYSTEM,cpu.computerId()),
                c.systemUnits,c.idleFe*WorkEnergy.QUARTERS_PER_FE,online ? net.sprocketgames.mainframe.core.ComputingResources.OS_MB : 0,online ? WorkloadScheduler.Wait.NONE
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
                new Status(c.current(),c.idle,c.supplied,c.work,c.validSupply()?c.workLimit:0,c.backup,c.water,c.heat,c.deliveryLimit);
    }
    public static Status displayStatus(CpuEntity cpu){
        var live=status(cpu);
        var cycle=active.get(cpu);
        if(!live.online() || cycle==null || cycle.samples==0)return live;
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
        if(cpu.advanced()!=null)return new Reserve(true,1,cpu.advanced().stored(),cpu.advanced().capacity(),0);
        boolean complete=cycle.controllers.size()==cycle.formation.powerControllers().size();
        long stored=0,capacity=0;
        int count=0;
        for(var contact:cycle.controllers) {
            var assembly = contact.group();
            if (!assembly.permits(viewer) || !assembly.permits(cpu.ownerId())) { complete=false; continue; }
            for (var bank : assembly.batteries) {
                count++;
                stored += bank.stored();
                capacity += bank.capacity();
            }
        }
        return cycle.validSupply() ? new Reserve(complete,count,stored,capacity,cycle.charged)
                : new Reserve(false,0,0,0,0);
    }
    public static int controllerRate(){return net.sprocketgames.mainframe.core.PowerAssembly.STANDARD_RATE;}

    public static CpuThermals.Reading temperatures(CpuEntity cpu) {
        var cycle = active.get(cpu);
        if (cycle == null || !cycle.current()) return null;
        return cycle.thermal.reading();
    }

    private record Contact(PowerNode controller, SupplyNetwork.Group group) {
        boolean current() { return !controller.isRemoved() && controller.group == group && group.formed(); }
    }

    private static final class Cycle implements GpuSupply {
        final CpuEntity cpu;
        final ServerLevel world;
        final List<Contact> controllers = new ArrayList<>();
        HardwareSurvey.Result formation;
        boolean retired;
        int controllerCursor, idle, work, workLimit, supplied, backup, water, deliveryLimit;
        long tick = Long.MIN_VALUE;
        boolean powered, thermalTrip;
        long retryAt;
        StopReason reason=StopReason.NONE;
        int charged;
        long systemUnits, idleFe;
        final int[] workSamples=new int[40],supplySamples=new int[40];
        int sampleCursor,samples,recentWork,recentSupply;
        final PowerMeter meter=new PowerMeter();
        final WorkEnergy workEnergy=new WorkEnergy();
        final java.util.Map<PowerNode,Intake> intake=new java.util.IdentityHashMap<>();
        private record Intake(long total,long battery){}
        int idleDraw,cpuDraw,gpuDraw;
        long demandQuarters;
        boolean shortOfPower;
        double heat;
        final CpuThermals thermal;
        final List<HardwareSurvey.Pos> computeLights;
        java.util.Set<HardwareSurvey.Pos> antennaLights = java.util.Set.of();
        boolean recentActivity;
        Boolean lastControl,lastCompute;

        void lights(boolean control,boolean compute){
            var previous = antennaLights;
            var antennas = formation.quantumAntennas();
            if (lastControl == null || lastControl != control || !previous.equals(antennas)) {
                for (var p : previous) {
                    if (!validSupply()) return;
                    if (!antennas.contains(p)) setLamp(pos(p),false);
                }
                if (!validSupply()) return;
                antennaLights = antennas;
                setLamp(cpu.getBlockPos(),control);
                for (var p : antennas) {
                    if (!validSupply()) return;
                    setLamp(pos(p),control);
                }
            }
            if (lastCompute == null || lastCompute != compute) {
                for (var p : computeLights) {
                    if (!validSupply()) return;
                    setLamp(pos(p),compute);
                }
            }
            lastControl=control;lastCompute=compute;
        }

        void retire() {
            retired = true;
            powered = false;
            saveHeat();
            storeCells();
            clearLights();
        }

        private void clearLights() {
            setLamp(cpu.getBlockPos(),false);
            for (var p : antennaLights) setLamp(pos(p),false);
            for (var p : computeLights) setLamp(pos(p),false);
            lastControl = lastCompute = false;
        }

        private void setLamp(BlockPos pos,boolean value){
            if(!LoadedWorld.loaded(world,pos) || !AccessPolicy.automationAllowed(world,pos,cpu.ownerId()))return;
            var state=world.getBlockState(pos);
            Part part = net.sprocketgames.mainframe.hardware.HardwareBlocks.part(state);
            if ((part==Part.CPU_CONTROL || part==Part.PROCESSOR || part==Part.PARALLEL_UNIT || part==Part.QUANTUM_ANTENNA) && state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)!=value)
                world.setBlock(pos,state.setValue(BlockStateProperties.LIT,value),2);
        }

        Cycle(CpuEntity cpu) {
            this.cpu = cpu;
            world = (ServerLevel)cpu.getLevel();
            workEnergy.restore(NativePowerNode.readWorkCredit(cpu));
            double saved = NativePowerNode.readHeat(cpu);
            heat = Double.isFinite(saved) ? saved : 20;
            thermalTrip=cpu.getPersistentData().contains("thermalTrip");
            thermal=new CpuThermals(cpu.formation().thermal(),heat,net.sprocketgames.mainframe.runtime.NetworkConfig.thermals());
            var savedCells=NativePowerNode.readCells(cpu);
            if(savedCells!=null)thermal.restore(controlPosition(),savedCells);
            computeLights=cpu.formation().thermal().indicators();
        }

        boolean current() {
            return powered && formedThisTick() && validSupply();
        }

        boolean formedThisTick() {
            return world.getServer().isSameThread() && validFormation()
                    && tick==world.getServer().getTickCount()
                    && CpuLifecycle.structureAllowed(cpu,cpu.ownerId()) && validFormation();
        }

        private boolean validFormation() {
            return PowerAdmission.sameFormation(formation, cpu.formation(), retired || cpu.isRemoved());
        }

        private boolean validSupply() {
            if (!validFormation()) return false;
            for (var contact : controllers) if (!contact.current()) return false;
            return true;
        }

        void advance() {
            long now = world.getServer().getTickCount();
            if (retired || tick == now) return;
            var geometry = cpu.formation();
            if (geometry == null || cpu.isRemoved()) return;
            formation = geometry;
            if(cpu.advanced()!=null)cpu.advanced().graphics().step(now);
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
            powered = false;
            if (!CpuLifecycle.structureAllowed(cpu,cpu.ownerId()) || !validFormation()) {
                controllers.clear();
                return;
            }
            // Move unused input into the separate battery only after the preceding work cycle ends.
            charged=0;
            if (consecutive && work>0) {
                for (var contact : controllers) {
                    if (!validFormation()) return;
                    charge(contact);
                }
            }
            if(consecutive){
                long incoming=cpu.advanced()==null?0:cpu.advanced().sampleInput(),externalCharge=0;
                for(var contact:controllers){
                    var controller=contact.controller();
                    var before=intake.get(controller);
                    if(before!=null){
                        incoming+=Math.max(0,controller.inputTotal-before.total);
                        externalCharge+=Math.max(0,controller.batteryInputTotal-before.battery);
                    }
                }
                meter.sample(new PowerMeter.Tick(incoming,idleDraw,cpuDraw,gpuDraw,demandQuarters,
                        charged+externalCharge,backup,shortOfPower));
            }else meter.clear();
            if (!validFormation()) return;
            thermal.tick(consecutive ? Math.min(supplied,idle) : 0,consecutive ? Math.max(0,work-1) : 0);
            heat=thermal.hottest();
            if (!validFormation()) return;
            tick = now;
            controllers.clear();
            intake.clear();
            work = supplied = backup = water = 0;
            idleDraw=cpuDraw=gpuDraw=0;
            shortOfPower=false;
            idle = WorkEnergy.idleDemand(geometry.processing(),geometry.connectedBanks());
            var contacts = geometry.powerControllers();
            deliveryLimit = cpu.advanced()==null?0:cpu.advanced().capacity();
            for (int i = 0; i < contacts.size(); i++) {
                var position = contacts.get(Math.floorMod(controllerCursor + i, contacts.size()));
                if (!(LoadedWorld.blockEntity(world, pos(position)) instanceof PowerNode controller)
                        || !controller.role().powerController()) continue;
                var group = SupplyNetwork.group(controller);
                boolean permitted = group.permits(cpu.ownerId());
                if (!validFormation()) return;
                var contact = new Contact(controller, group);
                if (permitted && contact.current()) {
                    controllers.add(contact);
                    intake.put(controller,new Intake(controller.inputTotal,controller.batteryInputTotal));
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
            reason=PowerAdmission.idle(this::validSupply, thermalTrip, deliveryLimit, idle, now<retryAt,
                    geometry.memoryMb(), net.sprocketgames.mainframe.core.ComputingResources.OS_MB,
                    this::available, this::drawFe);
            idleDraw=supplied;
            shortOfPower=reason==StopReason.STORAGE || reason==StopReason.DELIVERY || reason==StopReason.BROWNOUT;
            demandQuarters=reason==StopReason.NONE || shortOfPower?(long)idle*WorkEnergy.QUARTERS_PER_FE:0;
            idleFe += supplied;
            if (!validSupply()) {
                if (!retired) clearLights();
                return;
            }
            if (reason==StopReason.STORAGE) retryAt = now + BROWNOUT_DELAY;
            boolean admitted = reason==StopReason.NONE;
            if((now & 15)==0 || lastControl==null || lastControl!=admitted){
                lights(admitted,admitted && recentActivity);
                recentActivity=false;
            }
            if (!validSupply()) {
                reason = StopReason.DELIVERY;
                if (!retired) clearLights();
                return;
            }
            powered = admitted;
            if (powered) {
                work = 1; systemUnits++;
                if(cpu.advanced()==null)
                    net.sprocketgames.mainframe.hardware.MainframeMilestones.award(world,cpu.ownerId(),net.sprocketgames.mainframe.hardware.MainframeMilestones.ITS_ALIVE);
            }
            double throttle = Math.clamp((CRITICAL_TEMPERATURE-heat)/(CRITICAL_TEMPERATURE-THROTTLE_START),0,1);
            workLimit = powered ? Math.max(1, (int)(geometry.processing() * throttle)) : 0;
            if ((now & 15L) == 0) saveHeat();
        }

        private void clearSnow() {
            if (!validFormation() || tick != world.getServer().getTickCount()) return;
            boolean online = powered && validSupply();
            var positions = formation.hardwarePositions();
            net.sprocketgames.mainframe.hardware.SnowMelt.sweep(world, cpu.getBlockPos(), positions,
                    point -> validFormation() && (online && validSupply()
                            || thermal.warmAt(point, net.sprocketgames.mainframe.core.SnowSweep.MELT_TEMPERATURE)),
                    this::validFormation);
        }

        private int delivery(PowerNode controller,long stored){
            return (int)Math.min(controller.deliverable(tick),stored);
        }
        private boolean canDeliver(int wanted){
            for(var contact:controllers){
                if(!contact.group().permits(cpu.ownerId()))continue;
                var controller=contact.controller();
                int limit=controller.deliverable(tick);
                long stored=controller.stored();
                for(var battery:contact.group().batteries){
                    if(stored>=limit)break;
                    stored+=battery.stored();
                }
                wanted-=delivery(controller,stored);
                if(wanted<=0)return validSupply();
            }
            return false;
        }

        private int available() {
            if(cpu.advanced()!=null)return cpu.advanced().stored();
            int available = 0;
            for (var contact : controllers) {
                var controller = contact.controller();
                int stored = controller.stored();
                int limit = controller.deliverable(tick);
                for (var bank : contact.group().batteries) {
                    if (stored >= limit) break;
                    stored += bank.stored();
                }
                available += Math.min(stored, limit);
                if (available >= idle) break;
            }
            return available;
        }

        @Override public GpuDraw draw(int wanted,int quartersPerUnit) {
            int before=supplied;
            int paid=payWork(wanted,quartersPerUnit);
            int fe=supplied-before;
            gpuDraw+=fe;
            return new GpuDraw(paid,fe);
        }

        private int payWork(int wanted,int cost){
            if(wanted<=0 || !validSupply())return 0;
            demandQuarters+=(long)wanted*cost;
            int previousCredit=workEnergy.credit();
            int paid=workEnergy.pay(wanted,cost,this::drawFe);
            shortOfPower|=paid<wanted;
            if(workEnergy.credit()!=previousCredit){
                cpu.getPersistentData().putInt("workEnergyCredit",workEnergy.credit());
                cpu.setChanged();
            }
            return paid;
        }

        private int drawFe(int wanted) {
            if(cpu.advanced()!=null){
                int drawn=cpu.advanced().consume(wanted);
                supplied+=drawn;
                return drawn;
            }
            int delivered = 0;
            for (var contact : controllers) {
                if (!validSupply() || delivered == wanted) break;
                if (!contact.group().permits(cpu.ownerId())) continue;
                if (!validSupply()) break;
                var controller = contact.controller();
                int buffered = controller.drawFrom(controller, wanted - delivered, tick);
                supplied += buffered;
                delivered += buffered;
            }
            if (delivered < wanted) {
                for (var contact : controllers) {
                    if (!validSupply() || delivered == wanted) break;
                    if (!contact.group().permits(cpu.ownerId())) continue;
                    var controller = contact.controller();
                    for (var battery : contact.group().batteries) {
                        if (!validSupply() || delivered == wanted || controller.deliverable(tick) == 0) break;
                        int used = controller.drawFrom(battery, wanted - delivered, tick);
                        backup += used;
                        supplied += used;
                        delivered += used;
                    }
                }
            }
            return PowerAdmission.usableDelivery(this::validSupply, delivered);
        }

        private void charge(Contact contact) {
            if (!contact.current() || !contact.group().permits(cpu.ownerId())) return;
            var controller = contact.controller();
            for (var battery : contact.group().batteries) {
                if (!validFormation() || !contact.current()
                        || controller.stored() == 0 || controller.remainingPrevious(tick) == 0) break;
                charged += controller.charge(battery, tick);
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
