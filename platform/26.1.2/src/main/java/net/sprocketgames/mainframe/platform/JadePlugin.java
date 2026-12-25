package net.sprocketgames.mainframe.platform;

import net.sprocketgames.mainframe.hardware.InstrumentTargets;
import net.sprocketgames.mainframe.hardware.wiring.TrayReadout;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.hardware.CpuControlBlock;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.manufacturing.MachineEntity;
import net.sprocketgames.mainframe.manufacturing.MachineBlock;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.hardware.power.PowerNode;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.power.SupplyBlock;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class JadePlugin implements IWailaPlugin {
    @Override public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(Provider.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.communicationsBlockClass());
        registration.registerBlockDataProvider(GeneratorInfo.INSTANCE,net.sprocketgames.mainframe.hardware.power.GeneratorDiagnostics.entityClass());
        registration.registerBlockDataProvider(TrayInfo.INSTANCE,TrayReadout.blockClass());
        registration.registerBlockDataProvider(ThermalInfo.INSTANCE,net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.blockClass());
        registration.registerBlockDataProvider(ThermalInfo.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.conductorClass());
        registration.registerBlockDataProvider(ThermalInfo.INSTANCE,net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.finClass());
        registration.registerBlockDataProvider(Provider.INSTANCE,MachineEntity.class);
        registration.registerBlockDataProvider(Provider.INSTANCE,net.sprocketgames.mainframe.hardware.DriveEntity.class);
        registration.registerBlockDataProvider(Cooling.INSTANCE,net.sprocketgames.mainframe.hardware.power.ReservoirBlock.class);
        registration.registerBlockDataProvider(Cooling.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.coolantPipeClass());
        registration.registerBlockDataProvider(Cooling.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.coolantPortClass());
        registration.registerBlockDataProvider(Cooling.INSTANCE,net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.blockClass());
        registration.registerBlockDataProvider(Discovery.INSTANCE,net.minecraft.world.level.block.Block.class);
        registration.registerBlockDataProvider(Provider.INSTANCE,DeviceEntity.class);
        registration.registerBlockDataProvider(Provider.INSTANCE,CpuEntity.class);
        registration.registerBlockDataProvider(Provider.INSTANCE,PowerNode.class);
        registration.registerBlockDataProvider(Provider.INSTANCE,GraphicsNode.class);
    }
    @Override public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(Tooltip.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.communicationsBlockClass());
        registration.registerBlockComponent(GeneratorTooltip.INSTANCE,net.sprocketgames.mainframe.hardware.power.GeneratorDiagnostics.blockClass());
        registration.registerBlockComponent(TrayTooltip.INSTANCE,TrayReadout.blockClass());
        registration.registerBlockComponent(ThermalTooltip.INSTANCE,net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.blockClass());
        registration.registerBlockComponent(ThermalTooltip.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.conductorClass());
        registration.registerBlockComponent(ThermalTooltip.INSTANCE,net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.finClass());
        registration.registerBlockComponent(Tooltip.INSTANCE,MachineBlock.class);
        registration.registerBlockComponent(Tooltip.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.driveBlockClass());
        registration.registerBlockComponent(CoolingTooltip.INSTANCE,net.sprocketgames.mainframe.hardware.power.ReservoirBlock.class);
        registration.registerBlockComponent(CoolingTooltip.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.coolantPipeClass());
        registration.registerBlockComponent(CoolingTooltip.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.coolantPortClass());
        registration.registerBlockComponent(CoolingTooltip.INSTANCE,net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.blockClass());
        registration.registerBlockComponent(DiscoveryTooltip.INSTANCE,net.minecraft.world.level.block.Block.class);
        registration.registerBlockComponent(Tooltip.INSTANCE,DeviceBlock.class);
        registration.registerBlockComponent(Tooltip.INSTANCE,CpuControlBlock.class);
        registration.registerBlockComponent(Tooltip.INSTANCE,SupplyBlock.class);
        registration.registerBlockComponent(Tooltip.INSTANCE,GraphicsNode.Controller.class);
        registration.registerBlockComponent(Tooltip.INSTANCE,GraphicsNode.Output.class);
    }
    private interface ViewerData extends IServerDataProvider<BlockAccessor> {
        @Override default void appendServerData(CompoundTag tag,BlockAccessor accessor){
            if(accessor.getPlayer() instanceof net.minecraft.server.level.ServerPlayer player){
                try(var interaction=AccessPolicy.inspection(player)){
                    inspect(tag,accessor);
                }
            }
        }
        void inspect(CompoundTag tag,BlockAccessor accessor);
    }
    private enum TrayInfo implements ViewerData {
        INSTANCE;
        private static final Identifier UID=Identifier.fromNamespaceAndPath("mainframe","cable_tray_status");
        public Identifier getUid(){return UID;}
        public void inspect(CompoundTag tag,BlockAccessor access){
            if(access.getLevel() instanceof ServerLevel level){
                tag.putLong("trayPos",access.getPosition().asLong());
                tag.putIntArray("tray",TrayReadout.inspect(level,access.getPosition(),access.getPlayer()));
            }
        }
    }
    private enum TrayTooltip implements IBlockComponentProvider {
        INSTANCE;
        public Identifier getUid(){return TrayInfo.UID;}
        public void appendTooltip(ITooltip tip,BlockAccessor access,IPluginConfig config){
            var data=access.getServerData();
            if(data.getLongOr("trayPos",Long.MIN_VALUE)!=access.getPosition().asLong())return;
            TrayReadout.describe(data.getIntArray("tray").orElseGet(()->new int[0]),access.getSide(),tip::add);
        }
    }
    private enum ThermalInfo implements ViewerData {
        INSTANCE;
        private static final Identifier UID=Identifier.fromNamespaceAndPath("mainframe","thermal_station_status");
        public Identifier getUid(){return UID;}
        public void inspect(CompoundTag tag,BlockAccessor access){
            if(access.getLevel() instanceof ServerLevel level){
                var values=net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.inspect(level,access.getPosition(),access.getPlayer().getUUID());
                if(values.length>0){tag.putLong("stationPos",access.getPosition().asLong());tag.putLongArray("station",values);}
            }
        }
    }
    private enum ThermalTooltip implements IBlockComponentProvider {
        INSTANCE;
        public Identifier getUid(){return ThermalInfo.UID;}
        public void appendTooltip(ITooltip tip,BlockAccessor access,IPluginConfig config){
            var data=access.getServerData();
            if(data.getLongOr("stationPos",Long.MIN_VALUE)!=access.getPosition().asLong())return;
            net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.lines(data.getLongArray("station").orElseGet(()->new long[0])).forEach(tip::add);
        }
    }
    private enum GeneratorInfo implements ViewerData {
        INSTANCE;
        private static final Identifier UID=Identifier.fromNamespaceAndPath("mainframe","generator_status");
        public Identifier getUid(){return UID;}
        public void inspect(CompoundTag tag,BlockAccessor access){
            if(access.getLevel() instanceof ServerLevel level){tag.putLong("generatorPos",access.getPosition().asLong());tag.putLongArray("generator",net.sprocketgames.mainframe.hardware.power.GeneratorDiagnostics.inspect(level,access.getPosition(),access.getPlayer().getUUID()));}
        }
    }
    private enum GeneratorTooltip implements IBlockComponentProvider {
        INSTANCE;
        public Identifier getUid(){return GeneratorInfo.UID;}
        public void appendTooltip(ITooltip tip,BlockAccessor access,IPluginConfig config){
            if(access.getServerData().getLongOr("generatorPos",Long.MIN_VALUE)!=access.getPosition().asLong())return;
            long[] data=access.getServerData().getLongArray("generator").orElseGet(()->new long[0]); if(data.length!=3)return;
            tip.add(net.sprocketgames.mainframe.hardware.power.GeneratorDiagnostics.status((int)data[0]));
            tip.add(Component.translatable("mainframe.diagnostics.generator_output",data[2],
                    java.math.BigDecimal.valueOf(data[1],1).stripTrailingZeros().toPlainString()));
        }
    }
    private enum Cooling implements ViewerData {
        INSTANCE;
        private static final Identifier UID=Identifier.fromNamespaceAndPath("mainframe","cooling");
        public Identifier getUid(){return UID;}
        public void inspect(CompoundTag tag,BlockAccessor access){
            if(access.getLevel() instanceof ServerLevel w){
                var values=net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.reservoirPanel(w,access.getPosition(),access.getPlayer().getUUID());
                if(values.length>0){tag.putLong("coolingPos",access.getPosition().asLong());tag.putLongArray("cooling",values);}
            }
        }
    }
    private enum CoolingTooltip implements IBlockComponentProvider{
        INSTANCE;
        public Identifier getUid(){return Cooling.UID;}
        public void appendTooltip(ITooltip tip,BlockAccessor access,IPluginConfig config){
            var data=access.getServerData();
            if(data.getLongOr("coolingPos",Long.MIN_VALUE)!=access.getPosition().asLong())return;
            long[] v=data.getLongArray("cooling").orElseGet(()->new long[0]);if(v.length==0)return;
            net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.coolingLines(v).forEach(tip::add);
        }
    }
    private enum Discovery implements ViewerData {
        INSTANCE;
        private static final Identifier UID=Identifier.fromNamespaceAndPath("mainframe","attachment_hint");
        public Identifier getUid(){return UID;}
        private static net.minecraft.world.item.ItemStack held(BlockAccessor access){
            var main=access.getPlayer().getMainHandItem();
            return main.is(Mainframe.SENSOR.get().asItem()) || main.is(Mainframe.ACTUATOR.get().asItem())
                    ?main:access.getPlayer().getOffhandItem();
        }
        @Override public boolean shouldRequestData(BlockAccessor access){
            return held(access).is(Mainframe.SENSOR.get().asItem()) || held(access).is(Mainframe.ACTUATOR.get().asItem());
        }
        public void inspect(CompoundTag tag,BlockAccessor access){
            var player=access.getPlayer();
            boolean sensor=held(access).is(Mainframe.SENSOR.get().asItem());
            if(!sensor && !held(access).is(Mainframe.ACTUATOR.get().asItem()))return;
            if(!(access.getLevel() instanceof ServerLevel level) || player.level()!=level ||
                    !(player.pick(player.blockInteractionRange(),1,false) instanceof net.minecraft.world.phys.BlockHitResult hit) ||
                    hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK || !hit.getBlockPos().equals(access.getPosition()) ||
                    hit.getDirection()!=access.getSide())return;
            var pos=hit.getBlockPos();var actor=player.getUUID();
            if(!level.hasChunkAt(pos) || !AccessPolicy.allowed(level,pos,actor) || level.isEmptyBlock(pos))return;
            if(level.getBlockEntity(pos) instanceof net.sprocketgames.mainframe.runtime.WiredDevice device &&
                    !AccessPolicy.canUse(device.ownerId(),actor))return;

            var values=InstrumentTargets.managed(level.getBlockState(pos))?new int[]{-3}:
                    sensor?DeviceEntity.inspectFace(level,pos,hit.getDirection(),actor).stream().sorted().mapToInt(Enum::ordinal).toArray():
                    new int[]{net.sprocketgames.mainframe.runtime.PortProbe.at(level,pos,actor)!=null?-2:-1};
            if(values.length==0)return;
            tag.putLong("bc_hint_pos",pos.asLong());tag.putInt("bc_hint_face",hit.getDirection().ordinal());
            tag.putIntArray("bc_hint",values);
        }
    }
    private enum DiscoveryTooltip implements IBlockComponentProvider {
        INSTANCE;
        public Identifier getUid(){return Discovery.UID;}
        public void appendTooltip(ITooltip tooltip,BlockAccessor access,IPluginConfig config){
            var tag=access.getServerData();
            var hints=tag.getIntArray("bc_hint").orElse(new int[0]);
            if(hints.length==0 || tag.getLongOr("bc_hint_pos",Long.MIN_VALUE)!=access.getPosition().asLong() ||
                    tag.getIntOr("bc_hint_face",-1)!=access.getSide().ordinal())return;
            var held=Discovery.held(access);
            if(hints[0]==-3){
                if(held.is(Mainframe.SENSOR.get().asItem()) || held.is(Mainframe.ACTUATOR.get().asItem()))
                    tooltip.add(Component.translatable("gui.mainframe.peripheral.native_hint"));
            }else if(hints[0]<0){
                if(held.is(Mainframe.ACTUATOR.get().asItem()))
                    tooltip.add(Component.translatable(hints[0]==-2?"mainframe.help.jade_gate":"mainframe.help.jade_redstone"));
            }else if(held.is(Mainframe.SENSOR.get().asItem())){
                for(int i=0;i<Math.min(3,hints.length);i++)tooltip.add(Component.translatable("gui.mainframe.input."+hints[i]));
                if(hints.length>3)tooltip.add(Component.translatable("mainframe.help.more_readings",hints.length-3));
            }
        }
    }
    private enum Provider implements ViewerData {
        INSTANCE;
        private static final Identifier UID = Identifier.fromNamespaceAndPath("mainframe","device");
        @Override public Identifier getUid() { return UID; }
        @Override public void inspect(CompoundTag tag,BlockAccessor accessor) {
            if (!(accessor.getLevel() instanceof ServerLevel level) || !level.hasChunkAt(accessor.getPosition())) return;
            var viewer = accessor.getPlayer().getUUID();
            if (!level.hasChunkAt(accessor.getPosition()) || !AccessPolicy.allowed(level,accessor.getPosition(),viewer)) return;
            tag.putLong("equipmentPos",accessor.getPosition().asLong());
            tag.putString("equipmentBlock",accessor.getBlockState().getBlock().getDescriptionId());
            tag.putString("equipmentDimension",level.dimension().toString());
            var name=net.sprocketgames.mainframe.hardware.JadeEquipmentName.read(level,accessor.getPosition(),accessor.getBlockEntity(),viewer);
            if(!name.isBlank())tag.putString("equipmentName",name);
            var summary=net.sprocketgames.mainframe.hardware.HardwareReadout.jade(level,accessor.getPosition(),viewer);
            if(summary.length>0) {
                tag.putIntArray("equipment",summary);
                return;
            }
            if (accessor.getBlockEntity() instanceof net.sprocketgames.mainframe.hardware.DriveEntity disk){
                if(net.sprocketgames.mainframe.hardware.HardwareBlocks.part(accessor.getBlockState())==net.sprocketgames.mainframe.core.HardwareSurvey.Part.DRIVE_PLATTER
                        && disk.allows(viewer) && AccessPolicy.allowed(level,accessor.getPosition(),viewer))
                    tag.putIntArray("platter",new int[]{disk.mining()?1:0,disk.usedMb()});
                return;
            }
            if (accessor.getBlockEntity() instanceof MachineEntity machine){
                if(machine.allowed(viewer))machine.writeInspection(tag);
                return;
            }
            if (accessor.getBlockEntity() instanceof GraphicsNode card) {
                tag.putIntArray("graphics_card",card.inspect(viewer));return;
            }
            if (accessor.getBlockEntity() instanceof PowerNode power) {
                if(net.sprocketgames.mainframe.hardware.HardwareBlocks.part(power.getBlockState()).powerController())
                    tag.putIntArray("supply_assembly", power.inspection(viewer));
                if (power.canReadBackupCharge(viewer))
                    tag.putIntArray("bc_backup_charge", new int[]{power.stored(), power.capacity()});
                return;
            }
            if (!(accessor.getBlockEntity() instanceof DeviceEntity device) || !device.permits(viewer)) return;
            if (device.getBlockState().hasProperty(PeripheralBlock.FACING)) {
                var target=device.getBlockPos().relative(device.getBlockState().getValue(PeripheralBlock.FACING).getOpposite());
                if (!AccessPolicy.allowed(level,target,viewer)) return;
                tag.putString("target",level.getBlockState(target).getBlock().getDescriptionId());
            }
            if (device.getBlockState().is(Mainframe.COMPUTER.get()))
                tag.putString("computer_status",net.sprocketgames.mainframe.runtime.BasicComputerSync.status(
                        device.starterPower().usage(level.getGameTime())));
            if (device.getBlockState().is(Mainframe.ACTUATOR.get())) tag.putBoolean("output",device.liveOutput());
            if (device.getBlockState().is(Mainframe.INTERFACE.get())) {
                tag.putBoolean("open",device.gateOpen());
                tag.putLong("items",device.items.lastCommitted());
                tag.putLong("fluid",device.fluids.lastCommitted());
                tag.putLong("energy",device.energy.lastCommitted());
            }
        }
    }
    private enum Tooltip implements IBlockComponentProvider {
        INSTANCE;
        @Override public Identifier getUid() { return Provider.UID; }
        @Override public void appendTooltip(ITooltip tooltip,BlockAccessor accessor,IPluginConfig config) {
            if(net.sprocketgames.mainframe.hardware.HardwareBlocks.advanced(accessor.getBlockState().getBlock()))
                net.sprocketgames.mainframe.client.ControlText.advancedComputer(tooltip::add);
            if(accessor.getBlockState().getBlock() instanceof GraphicsNode.Output){
                tooltip.add(GraphicsNode.Output.description(accessor.getBlockState()));
                return;
            }
            var tag = accessor.getServerData();
            if(tag.getLongOr("equipmentPos",Long.MIN_VALUE)!=accessor.getPosition().asLong())return;
            if(!tag.getStringOr("equipmentBlock","").equals(accessor.getBlockState().getBlock().getDescriptionId())
                    || !tag.getStringOr("equipmentDimension","").equals(accessor.getLevel().dimension().toString()))return;
            String name=tag.getStringOr("equipmentName","");
            if(!name.isBlank())tooltip.add(Component.literal(name));
            net.sprocketgames.mainframe.hardware.HardwareReadout.describeJade(tag.getIntArray("equipment").orElseGet(()->new int[0]),tooltip::add);
            var platter=tag.getIntArray("platter").orElseGet(()->new int[0]);
            if(platter.length==2)tooltip.add(Component.translatable("mainframe.jade.platter",
                    Component.translatable("mainframe.station.production."+(platter[0]==1?"mining_partition":"reporting")),
                    net.sprocketgames.mainframe.core.ComputingResources.memory(platter[1]),
                    net.sprocketgames.mainframe.core.ComputingResources.memory(net.sprocketgames.mainframe.core.SignaturePlatter.CAPACITY)));
            tag.getString("productionHost").ifPresent(host->tooltip.add(net.sprocketgames.mainframe.manufacturing.ProductionText.inspection(
                    host,tag.getIntOr("productionJobs",0),tag.getIntOr("productionWorking",0))));
            tag.getIntArray("supply_assembly").ifPresent(a -> PowerNode.describeJade(a, tooltip::add));
            tag.getIntArray("graphics_card").ifPresent(a -> net.sprocketgames.mainframe.hardware.HardwareReadout.describeGraphicsJade(a, tooltip::add));
            tag.getIntArray("bc_backup_charge").filter(charge -> charge.length == 2).ifPresent(charge ->
                    tooltip.add(Component.translatable("gui.mainframe.jade.backup_charge", charge[0], charge[1])));
            tag.getString("target").ifPresent(target -> tooltip.add(Component.translatable(
                    "gui.mainframe.jade.target",Component.translatable(target))));
            tag.getString("computer_status").ifPresent(key -> tooltip.add(Component.translatable("gui.mainframe.console."+key)));
            tag.getBoolean("output").ifPresent(on -> tooltip.add(Component.translatable("gui.mainframe.jade.output."+on)));
            tag.getBoolean("open").ifPresent(open -> tooltip.add(Component.translatable("gui.mainframe.jade.gate."+open)));
            if (tag.contains("items")) tooltip.add(Component.translatable("gui.mainframe.jade.last_transfer",
                    tag.getLongOr("items",0), tag.getLongOr("fluid",0), tag.getLongOr("energy",0)));
        }
    }
}
