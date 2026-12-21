package net.sprocketgames.mainframe.hardware.power;

import net.sprocketgames.mainframe.hardware.HardwareReadout;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis;
import net.sprocketgames.mainframe.hardware.AssemblyLocation;
import net.sprocketgames.mainframe.hardware.CpuLifecycle;
import net.sprocketgames.mainframe.hardware.InspectionLocation;
import net.sprocketgames.mainframe.core.HardwareSurvey.Status;
import net.minecraft.ChatFormatting;
import java.util.UUID;
import java.util.List;
import java.util.function.Consumer;
import net.sprocketgames.mainframe.core.PowerAssembly;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.StarterRule;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Persistent FE held by one physical component. External ports only accept deposits. */
public abstract class PowerNode extends BlockEntity {
    SupplyNetwork.Group group;
    PowerAssembly.Bounds cabinet;
    void remember(PowerAssembly shape) {
        var current = new PowerAssembly.Bounds(shape.minimum(),shape.maximum());
        if (!current.equals(cabinet)) { cabinet = current; setChanged(); }
    }
    protected int[] cabinetOffsets() {
        if (cabinet == null) return new int[0];
        var min = cabinet.min(); var max = cabinet.max();
        return new int[]{min.x()-worldPosition.getX(),min.y()-worldPosition.getY(),min.z()-worldPosition.getZ(),
                max.x()-worldPosition.getX(),max.y()-worldPosition.getY(),max.z()-worldPosition.getZ()};
    }
    protected void loadCabinet(int[] offsets) {
        cabinet = null;
        if (offsets.length != 6 || !role().powerController()) return;
        for (int i=0;i<3;i++) if (offsets[i]>0 || offsets[i+3]<0 || (long)offsets[i+3]-offsets[i]>=16384) return;
        var low = worldPosition.offset(offsets[0],offsets[1],offsets[2]);
        var high = worldPosition.offset(offsets[3],offsets[4],offsets[5]);
        cabinet = new PowerAssembly.Bounds(new Pos(low.getX(),low.getY(),low.getZ()),
                new Pos(high.getX(),high.getY(),high.getZ()));
    }
    protected long inputTick = Long.MIN_VALUE;
    protected int received;
    protected long inputTotal, batteryInputTotal;
    protected int amount;
    protected UUID owner;
    protected boolean supported = true;
    private long deliveryTick = Long.MIN_VALUE;
    private int delivered;

    protected PowerNode(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    Part role() { return ((SupplyBlock)getBlockState().getBlock()).role; }

    public int capacity() {
        return switch (role()) {
            case POWER_CONTROLLER, ADVANCED_POWER_CONTROLLER -> 4 * rate();
            case BACKUP_BATTERY -> PowerAssembly.BATTERY_CAPACITY;
            case ADVANCED_BACKUP_BATTERY -> PowerAssembly.ADVANCED_BATTERY_CAPACITY;
            default -> 0;
        };
    }
    int rate() { return role() == Part.ADVANCED_POWER_CONTROLLER ? PowerAssembly.ADVANCED_RATE : PowerAssembly.STANDARD_RATE; }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel world) SupplyNetwork.queue(world, worldPosition);
    }

    int receive(Direction side, int offered, boolean simulate, Consumer<PowerNode> beforeChange) {
        if (offered <= 0 || !allowsInput(side)) return 0;
        var assembly = SupplyNetwork.group(this);
        if (!assembly.permits(owner)) return 0;
        var core = assembly.controller;
        long tick = ((ServerLevel)level).getGameTime();
        int used = core.inputTick == tick ? core.received : 0;
        int budget = Math.min(offered, core.rate() - used);
        if (budget <= 0) return 0;
        int accepted = core.deposit(budget, simulate, beforeChange);
        int buffered = accepted;
        for (var bank : assembly.batteries) {
            if (accepted == budget) break;
            accepted += bank.deposit(budget - accepted, simulate, beforeChange);
        }
        if (!simulate && accepted > 0) {
            beforeChange.accept(core);
            core.inputTick = tick;
            core.received = used + accepted;
            core.inputTotal += accepted;
            core.batteryInputTotal += accepted - buffered;
        }
        return accepted;
    }

    private int deposit(int offered, boolean simulate, Consumer<PowerNode> beforeChange) {
        int moved = Math.min(offered, capacity() - amount);
        if (!simulate && moved > 0) {
            beforeChange.accept(this);
            if (amount == 0) refreshIndicator();
            amount += moved;
        }
        return moved;
    }

    int portStorage(Direction side, boolean maximum) {
        if (!allowsInput(side)) return 0;
        var assembly = SupplyNetwork.group(this);
        if (!assembly.permits(owner)) return 0;
        return assembly.storage(maximum);
    }

    public int[] inspection(UUID actor) {
        if (!permits(actor)) return new int[0];
        var assembly = SupplyNetwork.group(this);
        if (!(level instanceof ServerLevel world) || assembly.shape.members().stream().anyMatch(member->
                !AccessPolicy.allowed(world,InspectionLocation.block(member),actor))) return new int[0];
        var core = assembly.controller;
        if (core != null && !core.permits(actor)) return new int[0];
        // An invalid, oversized group may exceed the FE API range during inspection.
        long stored = core == null ? 0 : core.stored();
        long capacity = core == null ? 0 : core.capacity();
        for (var bank : assembly.batteries) {
            if (!bank.permits(actor)) return new int[0];
            stored += bank.stored();
            capacity += bank.capacity();
        }
        for (var input : assembly.inputs) if (!input.permits(actor)) return new int[0];
        var min = assembly.shape.minimum();
        var max = assembly.shape.maximum();
        var problem = assembly.shape.problem();
        return new int[]{assembly.shape.fault().ordinal(), assembly.shape.poles(), assembly.batteries.size(),
                core == null ? 0 : core.rate(), (int)Math.min(stored,Integer.MAX_VALUE), (int)Math.min(capacity,Integer.MAX_VALUE),
                max.x()-min.x()+1, max.y()-min.y()+1, max.z()-min.z()+1, problem.x(), problem.y(), problem.z(), assembly.inputs.size(),
                core!=null && world.getGameTime()-core.inputTick<=1 && core.inputTick!=Long.MIN_VALUE?core.received:0,
                core!=null && world.getGameTime()-core.deliveryTick<=1 && core.deliveryTick!=Long.MIN_VALUE?core.delivered:0};
    }

    private static Component inspectionStatus(int[] data){
        var fault=PowerAssembly.Fault.values()[data[0]];
        if(fault!=PowerAssembly.Fault.NONE){
            if(fault==PowerAssembly.Fault.WRONG_INPUT_TIER)
                return HardwareReadout.status("mainframe.diagnostics.wrong_input_tier",ChatFormatting.RED);
            var reason=switch(fault){
                case POLES -> Status.POWER_CONTACT;
                case GAP -> Status.POWER_GAP;
                case EXTRA_CONNECTOR -> Status.POWER_EXTRA_CONNECTOR;
                case INTERIOR_INPUT -> Status.POWER_INPUT_INTERIOR;
                case STANDARD_BATTERY_REQUIRED -> Status.POWER_STANDARD_BATTERY_REQUIRED;
                case ADVANCED_BATTERY_REQUIRED -> Status.POWER_ADVANCED_BATTERY_REQUIRED;
                default -> null;
            };
            if(reason!=null)return HardwareDiagnosis.text(reason).copy().withStyle(ChatFormatting.RED);
            return HardwareReadout.status("mainframe.power."+fault.name().toLowerCase(java.util.Locale.ROOT),
                    ChatFormatting.RED,data[9],data[10],data[11]);
        }
        if(data[14]>0)return HardwareReadout.status("mainframe.diagnostics.power_delivering",ChatFormatting.GREEN);
        if(data[13]>0)return HardwareReadout.status("mainframe.diagnostics.power_charging",ChatFormatting.GREEN);
        return data[4]>0?HardwareReadout.status("mainframe.diagnostics.idle",ChatFormatting.GRAY)
                :HardwareReadout.status("mainframe.diagnostics.no_reserve",ChatFormatting.YELLOW);
    }

    public static void describe(int[] data, Consumer<Component> line) {
        if(data.length!=15 || data[0]<0 || data[0]>=PowerAssembly.Fault.values().length)return;
        var fault=PowerAssembly.Fault.values()[data[0]];
        line.accept(inspectionStatus(data));
        if (fault == PowerAssembly.Fault.TOO_LARGE || fault == PowerAssembly.Fault.SURVEY_LIMIT || fault == PowerAssembly.Fault.UNAVAILABLE) return;
        line.accept(HardwareReadout.detail("mainframe.power.dimensions", data[6], data[7], data[8]));
        line.accept(HardwareReadout.detail("mainframe.power.inputs", data[12]));
        boolean pair = PowerAssembly.oppositePair(data[1]);
        line.accept(HardwareReadout.detail(pair ? "mainframe.power.pair" : "mainframe.power.unpaired", Integer.bitCount(data[1])));
        line.accept(HardwareReadout.detail("mainframe.power.storage", data[2], data[4], data[5]));
        if (fault==PowerAssembly.Fault.NONE){
            line.accept(HardwareReadout.detail("mainframe.diagnostics.power_input",data[13]));
            line.accept(HardwareReadout.detail("mainframe.diagnostics.power_supplied",data[14]));
            line.accept(HardwareReadout.detail("mainframe.jade.power_capacity",data[3]));
        }
    }

    public static void describeJade(int[] data,Consumer<Component> line){
        if(data.length!=15 || data[0]<0 || data[0]>=PowerAssembly.Fault.values().length)return;
        var fault=PowerAssembly.Fault.values()[data[0]];
        line.accept(inspectionStatus(data));
        if(fault!=PowerAssembly.Fault.NONE)return;
        line.accept(Component.translatable("mainframe.diagnostics.power_input",data[13]));
        line.accept(Component.translatable("mainframe.diagnostics.power_supplied",data[14]));
        line.accept(Component.translatable("mainframe.jade.power_capacity",data[3]));
        if(data[5]>0)line.accept(Component.translatable("mainframe.jade.power_reserve",Math.round(100d*data[4]/data[5])));
    }

    public InspectionLocation readoutLocation(UUID actor) {
        if (!(level instanceof ServerLevel world) || !permits(actor)) return null;
        var group=SupplyNetwork.group(this);
        var shape=group.shape;
        var core=shape.controller();
        if (core==null || group.controller==null || !group.controller.permits(actor)
                || group.batteries.stream().anyMatch(node->!node.permits(actor))
                || group.inputs.stream().anyMatch(node->!node.permits(actor))
                || shape.members().stream().anyMatch(member->!AccessPolicy.allowed(world,InspectionLocation.block(member),actor))) return null;
        var anchor=group.controller.getBlockPos();
        var host=CpuLifecycle.peripheralHost(world,core,group.controller.role(),actor);
        if (shape.formed()) {
            if (!group.permits(actor))return null;
            return new InspectionLocation(host,"power",anchor,anchor,false,()->List.of(
                    new AssemblyLocation.Box(InspectionLocation.block(shape.minimum()),InspectionLocation.block(shape.maximum()))));
        }
        return switch(shape.fault()) {
            case WRONG_INPUT_TIER,POLES,SHARED,GAP,EXTRA_CONNECTOR,INTERIOR_INPUT,STANDARD_BATTERY_REQUIRED,ADVANCED_BATTERY_REQUIRED ->
                    InspectionLocation.fault(host,"power",anchor,InspectionLocation.block(shape.problem()));
            default -> null;
        };
    }

    public StarterRule.Reading readStorage(UUID actor,
            StarterRule.Input input, long tick) {
        var assembly = SupplyNetwork.group(this);
        if (!assembly.permits(actor)) return StarterRule.Reading.missing();
        return StarterRule.Reading.storage(input,
                assembly.storage(false), assembly.storage(true), tick);
    }
    public int chargeScanner(UUID actor, int request) {
        return canReadBackupCharge(actor) ? drain(Math.min(32000, request)) : 0;
    }

    public int stored() { return amount; }
    public boolean canReadBackupCharge(UUID actor) { return role().battery() && permits(actor); }
    public void place(UUID placer) {
        owner=placer; amount=0; delivered=0; deliveryTick=Long.MIN_VALUE; supported=true; setChanged();
    }

    boolean live() {
        return supported && !isRemoved() && level instanceof ServerLevel world && world.getServer().isSameThread()
                && net.sprocketgames.mainframe.runtime.LoadedWorld.blockEntity(world,worldPosition) == this;
    }
    int exposedFaces(SupplyNetwork.Group group) {
        if (!group.formed() || !role().powerInput()) return 0;
        var pos = new Pos(worldPosition.getX(),worldPosition.getY(),worldPosition.getZ());
        return PowerAssembly.exteriorFaces(pos, group.shape.minimum(), group.shape.maximum());
    }
    boolean allowsInput(Direction side) {
        if (!role().powerInput() || !live() || !AccessPolicy.automationAllowed((ServerLevel)level, worldPosition, owner)) return false;
        int exposed = exposedFaces(SupplyNetwork.group(this));
        return side == null ? exposed != 0 : (exposed & 1 << side.ordinal()) != 0;
    }
    boolean permits(UUID actor) {
        return live() && AccessPolicy.canUse(owner, actor)
                && AccessPolicy.allowed((ServerLevel)level, worldPosition, actor);
    }
    private void refreshIndicator() {
        if (level instanceof ServerLevel world) {
            SupplyNetwork.queue(world, worldPosition);
            if (group != null) for (PowerNode input : group.inputs) SupplyNetwork.queue(world, input.worldPosition);
        }
    }
    private int drain(int request) {
        int used = Math.min(amount, Math.max(0, request));
        if (used > 0) { amount -= used; if (amount == 0) refreshIndicator(); setChanged(); }
        return used;
    }
    int drawFrom(PowerNode source, int request, long tick) {
        int used = Math.min(source.amount, Math.min(request, deliverable(tick)));
        if (used <= 0) return 0;
        delivered += used;
        source.drain(used);
        return used;
    }

    int charge(PowerNode battery, long tick) {
        int moved = Math.min(Math.min(amount, remainingPrevious(tick)), battery.capacity() - battery.amount);
        if (moved <= 0) return 0;
        boolean wasEmpty = battery.amount == 0;
        // Commit both balances and the delivery budget before either node notifies the world.
        amount -= moved;
        battery.amount += moved;
        delivered += moved;
        if (amount == 0) refreshIndicator();
        if (wasEmpty) battery.refreshIndicator();
        setChanged();
        battery.setChanged();
        return moved;
    }

    int deliverable(long tick) {
        if (tick != deliveryTick) { deliveryTick = tick; delivered = 0; }
        return rate() - delivered;
    }
    int remainingPrevious(long tick) { return deliveryTick == tick ? rate() - delivered : 0; }
}
