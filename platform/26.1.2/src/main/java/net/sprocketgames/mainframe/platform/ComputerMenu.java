package net.sprocketgames.mainframe.platform;

import net.sprocketgames.mainframe.watch.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.terminal.ConfigurationFloppy;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.Identifier;
import net.sprocketgames.mainframe.runtime.*;

public final class ComputerMenu extends AbstractContainerMenu implements BasicComputerSync.Menu {
    BasicComputerSync.Snapshot console;
    @Override public void receive(BasicComputerSync.Snapshot snapshot){console=snapshot;}
    @Override public void numbers(net.minecraft.server.level.ServerPlayer actor,BasicComputerSync.Numbers edit){
        if(device!=null && stillValid(actor)){
            ComputerService.edit(device,actor.getUUID(),-1,edit);
            nextSnapshot=0;
        }
    }
    @Override public void select(net.minecraft.server.level.ServerPlayer actor,BasicComputerSync.Selection selection){
        if(device==null || !stillValid(actor))return;
        if(ComputerService.edit(device,actor.getUUID(),-1,null,selection))snapshot(actor);
    }
    private static final int COUNT = 12;
    final DeviceEntity device;
    final ContainerData data;
    final PortMenuData portData=new PortMenuData();
    private final Player viewer;
    private StarterNetwork viewNetwork;
    private java.util.List<java.util.UUID> sensors=java.util.List.of();
    private java.util.List<java.util.UUID> actuators=java.util.List.of();
    private long nextSnapshot;
    private int liveReading=-1;
    ComputerMenu(int id,Inventory inventory,net.minecraft.network.RegistryFriendlyByteBuf data){
        this(id, inventory, null,null);
        this.data.set(2,data.readVarInt());
        this.data.set(7,data.readInt());
        if(data.readBoolean())console=BasicComputerSync.Snapshot.CODEC.decode(data);
    }

    ComputerMenu(int id, Inventory inv, DeviceEntity device,StarterNetwork route) {
        super(Mainframe.MENU.get(),id);
        this.device = device;
        viewer = inv.player;
        viewNetwork=route;
        updateChoices();
        if(device!=null)liveReading=initialReading(device,viewer,route);
        data = device == null ? new SimpleContainerData(COUNT) : new ContainerData() {
            public int get(int key) {
                var program = device.controller;
                return switch(key) {
                    case 0 -> program.sensor==null?0:sensors.indexOf(program.sensor)+1;
                    case 1 -> program.actuator==null?0:actuators.indexOf(program.actuator)+1;
                    case 2 -> program.settings.input().ordinal();
                    case 3 -> program.settings.comparison().ordinal();
                    case 4 -> program.settings.threshold();
                    case 5 -> program.settings.hysteresis();
                    case 6 -> program.enabled ? 1 : 0;
                    case 7 -> hiddenBinding()? -1 : liveReading;
                    case 8 -> hiddenBinding() && program.enabled?5:program.status;
                    case 9 -> sensors.size();
                    case 10 -> actuators.size();
                    case 11 -> device.starterPower().stored();
                    default -> 0;
                };
            }
            public void set(int key,int value) {}
            public int getCount() { return COUNT; }
        };
        addDataSlots(data);
        addDataSlots(portData);
    }
    static BasicComputerSync.Snapshot initialSnapshot(DeviceEntity device,Player viewer,StarterNetwork route){
        if(route==null || !device.permits(viewer.getUUID()))return null;
        var level=(ServerLevel)device.getLevel();
        return route.console(0,device.deviceId(),viewer.getUUID(),device.controller,
                route.valid(viewer.getUUID()),true,device.starterPower().usage(level.getGameTime()));
    }
    static int initialReading(DeviceEntity device,Player viewer,StarterNetwork route){
        if(route==null || !device.permits(viewer.getUUID()) || !route.valid(viewer.getUUID()))return -1;
        var sensor=route.endpoint(device.controller.sensor,true,viewer.getUUID());
        if(sensor==null)return -1;
        var reading=sensor.readMeasurement(viewer.getUUID(),device.controller.settings.input());
        return reading.available()?Math.clamp(reading.value(),0,Integer.MAX_VALUE):-1;
    }
    private void updateChoices() {
        if (viewNetwork==null || !viewNetwork.valid(viewer.getUUID())) {
            sensors=java.util.List.of();
            actuators=java.util.List.of();
            return;
        }
        sensors=java.util.List.copyOf(viewNetwork.choices(viewer.getUUID(),true).keySet());
        actuators=java.util.List.copyOf(viewNetwork.choices(viewer.getUUID(),false).keySet());
    }
    private boolean hiddenBinding() {
        var program=device.controller;
        return !viewer.getUUID().equals(device.ownerId()) && (program.sensor!=null && !sensors.contains(program.sensor)
                || program.actuator!=null && !actuators.contains(program.actuator));
    }
    private ConfiguredPort port() {
        if (device == null || !stillValid(viewer) || device.controller.actuator == null) return null;
        return PortEditor.resolve((ServerLevel)device.getLevel(),viewNetwork,device.controller.actuator,viewer.getUUID(),Mainframe.INTERFACE.get());
    }
    @Override public void broadcastChanges() {
        if(device!=null && viewer instanceof ServerPlayer actor){
            try(var access=AccessPolicy.interaction(actor)){
                if(!device.permits(actor.getUUID()))return;
                if(device.getLevel().getGameTime()>=nextSnapshot)snapshot(actor);
            }
        }
        super.broadcastChanges();
    }
    private void snapshot(ServerPlayer actor){
        nextSnapshot=device.getLevel().getGameTime()+8;
        viewNetwork=ComputerService.route(device);
        updateChoices();
        liveReading=hiddenBinding()?-1:initialReading(device,viewer,viewNetwork);
        var state=viewNetwork.console(containerId,device.deviceId(),actor.getUUID(),device.controller,
                viewNetwork.valid(actor.getUUID()),true,device.starterPower().usage(device.getLevel().getGameTime()));
        if(!state.equals(console)){
            console=state;
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(actor,state);
        }
        var port=port();
        var sensor=port==null ? null : viewNetwork.endpoint(device.controller.sensor,true,viewer.getUUID());
        boolean measured=false;
        if (sensor instanceof DeviceEntity endpoint && endpoint.getLevel() instanceof ServerLevel level
                && endpoint.getBlockState().hasProperty(PeripheralBlock.FACING) && endpoint.permits(viewer.getUUID())) {
            var target=endpoint.getBlockPos().relative(endpoint.getBlockState().getValue(PeripheralBlock.FACING).getOpposite());
            measured=PortProbe.at(level,target,viewer.getUUID())==port;
        }
        long portTick=port instanceof net.minecraft.world.level.block.entity.BlockEntity block && block.getLevel()!=null
                ? block.getLevel().getGameTime() : device.getLevel().getGameTime();
        portData.snapshot(port==null ? null : port.limits(),portTick,measured,(f,id) -> {
            var key=Identifier.tryParse(id);
            if (key==null) return -1;
            return f==net.sprocketgames.mainframe.core.PortLimits.Family.ITEM
                    ? BuiltInRegistries.ITEM.getOptional(key).map(BuiltInRegistries.ITEM::getId).orElse(-1)
                    : BuiltInRegistries.FLUID.getOptional(key).map(BuiltInRegistries.FLUID::getId).orElse(-1);
        });
    }
    @Override public boolean clickMenuButton(Player player,int button) {
        if(!(player instanceof ServerPlayer actor) || device==null)return false;
        try(var access=AccessPolicy.interaction(actor)){
            return valid(actor) && click(actor,button);
        }
    }
    private boolean click(ServerPlayer actor,int button){
        if(button==9){
            var disk=ConfigurationFloppy.held(actor);
            if(disk.isEmpty() || ConfigurationFloppy.occupied(disk))return false;
            ConfigurationFloppy.saveBasic(disk,device.controller);
            actor.inventoryMenu.broadcastChanges();
            PlayerFeedback.actionBar(actor,"gui.mainframe.rule_saved");
            return true;
        }
        if (PortMenuData.validButton(button)) {
            if (device.lastEdit==device.getLevel().getGameTime()) return false;
            device.lastEdit=device.getLevel().getGameTime();
            viewNetwork=ComputerService.route(device);
            boolean edited=PortEditor.edit(port(),button,actor.getMainHandItem(),() -> {
                device.controller.enabled=false; device.controller.fault(0); ComputerService.release(device); device.setChanged();
            });
            nextSnapshot=0;
            return edited;
        }
        return button >= 0 && (button <= 8 || StarterController.outputButton(button) || StarterController.readingButton(button))
                && ComputerService.edit(device,actor.getUUID(),button);
    }
    @Override public ItemStack quickMoveStack(Player player,int slot) { return ItemStack.EMPTY; }
    @Override public boolean stillValid(Player player) {
        if (device==null) return true;
        if (!(player instanceof ServerPlayer actor))return false;
        try(var access=AccessPolicy.interaction(actor)){return valid(actor);}
    }
    private boolean valid(ServerPlayer player) {
        if (device.isRemoved() || player.level()!=device.getLevel() || !Abilities.menuRange(player,device.getBlockPos())
                || !device.permits(player.getUUID())) return false;
        viewNetwork=ComputerService.route(device);
        return viewNetwork.status()!=WiredNetwork.Status.READY || viewNetwork.valid(player.getUUID());
    }
}
