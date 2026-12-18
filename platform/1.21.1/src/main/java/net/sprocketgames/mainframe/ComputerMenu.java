package net.sprocketgames.mainframe;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.terminal.ConfigurationFloppy;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;

public final class ComputerMenu extends AbstractContainerMenu implements BasicComputerSync.Menu {
    BasicComputerSync.Snapshot console;
    @Override public void receive(BasicComputerSync.Snapshot snapshot){console=snapshot;}
    @Override public void numbers(ServerPlayer actor,BasicComputerSync.Numbers edit){
        if(computer==null || !stillValid(actor) || actor.level().getGameTime()==lastEdit)return;
        lastEdit=actor.level().getGameTime();
        computer.edit(-1,actor,edit);
        nextSnapshot=0;
    }
    @Override public void select(net.minecraft.server.level.ServerPlayer actor,BasicComputerSync.Selection selection){
        if(computer==null || !stillValid(actor) || actor.level().getGameTime()==lastEdit)return;
        lastEdit=actor.level().getGameTime();
        if(computer.edit(-1,actor,null,selection)){snapshot();nextSnapshot=computer.getLevel().getGameTime()+8;}
    }
    private static final int DATA_SIZE = 19;
    final ContainerData data = new SimpleContainerData(DATA_SIZE);
    final PortMenuData portData = new PortMenuData();
    private final DeviceEntity computer;
    private final Player viewer;
    private long lastEdit = Long.MIN_VALUE;
    private long nextSnapshot;

    ComputerMenu(int id,Inventory inventory,net.minecraft.network.RegistryFriendlyByteBuf data){
        this(id, inventory, (DeviceEntity)null);
        this.data.set(0,data.readVarInt());
        int initial=data.readInt();
        this.data.set(6,initial & 65535);
        this.data.set(7,initial >> 16);
        if(data.readBoolean())console=BasicComputerSync.Snapshot.CODEC.decode(data);
    }
    ComputerMenu(int id, Inventory inventory, DeviceEntity computer) {
        super(Mainframe.MENU.get(), id);
        this.computer = computer;
        viewer = inventory.player;
        addDataSlots(data);
        addDataSlots(portData);
        snapshot();
    }
    static BasicComputerSync.Snapshot initialSnapshot(DeviceEntity computer,ServerPlayer actor){
        if(!computer.canUse(actor))return null;
        boolean reachable=computer.refresh() && computer.network.valid(actor.getUUID());
        var network=computer.network;
        if(network==null)return null;
        var sensor=reachable?network.endpoint(computer.rule.sensor,true,actor.getUUID()):null;
        var actuator=reachable?network.endpoint(computer.rule.actuator,false,actor.getUUID()):null;
        var level=(ServerLevel)computer.getLevel();
        boolean allowed=(sensor==null || DeviceEntity.mayUseEndpoint(level,sensor,actor.getUUID())) &&
                (actuator==null || DeviceEntity.mayUseEndpoint(level,actuator,actor.getUUID()));
        return network.console(0,computer.deviceId(),actor.getUUID(),computer.rule,reachable,allowed,computer.power.usage(level.getGameTime()));
    }
    static int initialReading(DeviceEntity computer,ServerPlayer actor){
        if(!computer.canUse(actor) || !computer.refresh() || !computer.network.valid(actor.getUUID()))return -1;
        var sensor=computer.network.endpoint(computer.rule.sensor,true,actor.getUUID());
        var actuator=computer.network.endpoint(computer.rule.actuator,false,actor.getUUID());
        var level=(ServerLevel)computer.getLevel();
        if(sensor==null || !DeviceEntity.mayUseEndpoint(level,sensor,actor.getUUID()) ||
                actuator!=null && !DeviceEntity.mayUseEndpoint(level,actuator,actor.getUUID()))return -1;
        var reading=sensor.readMeasurement(actor.getUUID(),computer.rule.settings.input());
        return reading.available()?Math.clamp(reading.value(),0,Integer.MAX_VALUE):-1;
    }
    @Override public boolean stillValid(Player player) {
        if(computer==null)return true;
        if(!(player instanceof ServerPlayer actor))return false;
        try(var access=AccessPolicy.interaction(actor)){return computer.canUse(actor);}
    }
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    @Override public boolean clickMenuButton(Player player, int button) {
        if(!(player instanceof ServerPlayer actor) || computer==null)return false;
        try(var access=AccessPolicy.interaction(actor)){
            return computer.canUse(actor) && click(actor,button);
        }
    }
    private boolean click(ServerPlayer actor,int button){
        if(button==9){
            var disk=ConfigurationFloppy.held(actor);
            if(disk.isEmpty() || ConfigurationFloppy.occupied(disk))return false;
            ConfigurationFloppy.saveBasic(disk,computer.rule);
            actor.inventoryMenu.broadcastChanges();
            PlayerFeedback.actionBar(actor,"gui.mainframe.rule_saved");
            return true;
        }
        if (actor.level().getGameTime() == lastEdit || button < 0 || button > 8 && !StarterController.outputButton(button) && !StarterController.readingButton(button) && !PortMenuData.validButton(button)) return false;
        lastEdit = actor.level().getGameTime();
        boolean changed;
        if (PortMenuData.validButton(button)) {
            var port=port(actor);
            changed=PortEditor.edit(port,button,actor.getMainHandItem(),actor.getUUID(),() -> {
                computer.rule.enabled=false; computer.rule.fault(0); computer.closeLast(); computer.setChanged();
            });
        } else changed = computer.edit(button, actor);
        snapshot();
        return changed;
    }
    @Override public void broadcastChanges() {
        if (computer != null && viewer instanceof ServerPlayer actor) {
            try(var access=AccessPolicy.interaction(actor)){
                if(!computer.canUse(actor))return;
                if(computer.getLevel().getGameTime() >= nextSnapshot){
                    nextSnapshot = computer.getLevel().getGameTime() + 8;
                    snapshot();
                }
            }
        }
        super.broadcastChanges();
    }

    private void snapshot() {
        if (computer == null || !(viewer instanceof ServerPlayer actor) || !computer.canUse(actor)) return;
        var rule = computer.rule;
        var level = (ServerLevel)computer.getLevel();
        boolean reachable = computer.refresh() && computer.network.valid(actor.getUUID());
        ControlEndpoint sensor = null, actuator = null;
        if (reachable) {
            sensor = computer.network.endpoint(rule.sensor,true,actor.getUUID());
            actuator = computer.network.endpoint(rule.actuator,false,actor.getUUID());
        }
        boolean allowed = (sensor == null || DeviceEntity.mayUseEndpoint(level,sensor,actor.getUUID()))
                && (actuator == null || DeviceEntity.mayUseEndpoint(level,actuator,actor.getUUID()));
        if (!allowed) { sensor = null; actuator = null; }
        if(computer.network!=null && actor.containerMenu==this){
            var state=computer.network.console(containerId,computer.deviceId(),actor.getUUID(),rule,reachable,allowed,computer.power.usage(level.getGameTime()));
            if(!state.equals(console)){
                console=state;
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(actor,state);
            }
        }
        data.set(0, rule.settings.input().ordinal());
        data.set(1, rule.settings.comparison().ordinal());
        data.set(2, rule.settings.threshold());
        data.set(3, rule.settings.hysteresis());
        data.set(4, rule.enabled ? 1 : 0);
        data.set(5, !allowed ? 5 : !reachable ? 4 : rule.status);
        int live = -1;
        if (sensor != null) {
            var reading = sensor.readMeasurement(actor.getUUID(),rule.settings.input());
            if (reading.available()) live = Math.clamp(reading.value(),0,Integer.MAX_VALUE);
        }
        data.set(6, live & 65535);
        data.set(7, live >> 16);
        writeEndpoint(8, sensor);
        writeEndpoint(12, actuator);
        data.set(16, reachable && allowed ? computer.network.choices(actor.getUUID(),true).size() : 0);
        data.set(17, reachable && allowed ? computer.network.choices(actor.getUUID(),false).size() : 0);
        data.set(18,computer.power.stored());
        var port = reachable && allowed ? port(actor) : null;
        boolean measured=port!=null && sensor instanceof DeviceEntity device && device.getLevel() instanceof ServerLevel targetLevel
                && PortProbe.at(targetLevel,device.target(),actor.getUUID())==port;
        portData.snapshot(port==null ? null : port.limits(),level.getGameTime(),measured,port!=null && port.supportsChemicals(),(f,id) -> {
            var key=ResourceLocation.tryParse(id);
            if (key==null) return -1;
            if (f==net.sprocketgames.mainframe.core.PortLimits.Family.CHEMICAL) return MachineMeasurements.chemicalId(key);
            return f==net.sprocketgames.mainframe.core.PortLimits.Family.ITEM
                    ? BuiltInRegistries.ITEM.getOptional(key).map(BuiltInRegistries.ITEM::getId).orElse(-1)
                    : BuiltInRegistries.FLUID.getOptional(key).map(BuiltInRegistries.FLUID::getId).orElse(-1);
        });
    }
    private ConfiguredPort port(ServerPlayer actor) {
        if (!computer.refresh()) return null;
        return PortEditor.resolve((ServerLevel)computer.getLevel(),computer.network,computer.rule.actuator,actor.getUUID(),Mainframe.INTERFACE.get());
    }
    private void writeEndpoint(int index, ControlEndpoint endpoint) {
        data.set(index, endpoint == null ? 0 : 1);
        BlockPos pos = endpoint instanceof net.minecraft.world.level.block.entity.BlockEntity block
                ? block.getBlockPos().subtract(computer.getBlockPos()) : BlockPos.ZERO;
        data.set(index + 1, pos.getX()); data.set(index + 2, pos.getY()); data.set(index + 3, pos.getZ());
    }
}
