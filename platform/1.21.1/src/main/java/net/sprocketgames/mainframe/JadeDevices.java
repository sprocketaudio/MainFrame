package net.sprocketgames.mainframe;

import net.sprocketgames.mainframe.hardware.InstrumentTargets;
import net.sprocketgames.mainframe.hardware.wiring.TrayReadout;
import net.minecraft.nbt.CompoundTag;
import net.sprocketgames.mainframe.hardware.power.ChargeReadout;
import net.sprocketgames.mainframe.hardware.HardwareReadout;
import snownee.jade.api.view.ClientViewGroup;
import snownee.jade.api.view.EnergyView;
import snownee.jade.api.view.ViewGroup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.manufacturing.MachineEntity;
import net.sprocketgames.mainframe.manufacturing.MachineBlock;
import net.sprocketgames.mainframe.hardware.CpuControlBlock;
import net.sprocketgames.mainframe.hardware.power.PowerNode;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.power.SupplyBlock;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class JadeDevices implements IWailaPlugin {
    private enum ComputerCharge implements snownee.jade.api.view.IServerExtensionProvider<CompoundTag>,
            snownee.jade.api.view.IClientExtensionProvider<CompoundTag, EnergyView> {
        INSTANCE;
        @Override public ResourceLocation getUid() {
            return ResourceLocation.fromNamespaceAndPath("mainframe","computer_charge");
        }
        @Override public java.util.List<ViewGroup<CompoundTag>> getGroups(snownee.jade.api.Accessor<?> accessor) {
            if(!(accessor instanceof BlockAccessor block) || !(block.getLevel() instanceof ServerLevel level)
                    || !(block.getPlayer() instanceof ServerPlayer player) || !level.hasChunkAt(block.getPosition()))return null;
            var entity=block.getBlockEntity();
            if(entity==null || entity.isRemoved())return null;
            if(entity instanceof CpuEntity && !net.sprocketgames.mainframe.software.Dock.isDock(block.getBlockState()))return null;
            if(!AccessPolicy.allowed(level,block.getPosition(),player.getUUID()))return java.util.List.of();
            int[] data;
            if(entity instanceof DeviceEntity device){
                if(device.role()!=DeviceBlock.Role.COMPUTER || !AccessPolicy.canUse(device.ownerId(),player.getUUID()))return java.util.List.of();
                data=new int[]{device.starterPower().stored(),net.sprocketgames.mainframe.core.StarterPower.CAPACITY};
            }else data=ChargeReadout.read(entity,player);
            if(data==null || data[1]<=0)return java.util.List.of();
            var charge=EnergyView.of(data[0],data[1]);
            return java.util.List.of(new ViewGroup<>(java.util.List.of(charge)));
        }
        @Override public java.util.List<ClientViewGroup<EnergyView>> getClientGroups(snownee.jade.api.Accessor<?> accessor,
                java.util.List<ViewGroup<CompoundTag>> groups) {
            var result=ClientViewGroup.map(groups,tag -> EnergyView.read(tag,"FE"),null);
            if(!result.isEmpty() && accessor instanceof BlockAccessor block){
                if(block.getBlockEntity() instanceof CpuEntity)result.getFirst().title=Component.translatable("mainframe.jade.visor");
                if(block.getBlockEntity() instanceof PowerNode && net.sprocketgames.mainframe.hardware.HardwareBlocks.part(block.getBlockState()).powerController())
                    result.getFirst().title=Component.translatable("mainframe.jade.cabinet");
            }
            return result;
        }
    }

    @Override public void register(IWailaCommonRegistration registration) {
        registration.registerEnergyStorage(ComputerCharge.INSTANCE,DeviceEntity.class);
        for(var type:ChargeReadout.types())registration.registerEnergyStorage(ComputerCharge.INSTANCE,type);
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
        registration.registerBlockDataProvider(Provider.INSTANCE, DeviceEntity.class);
        registration.registerBlockDataProvider(Provider.INSTANCE, CpuEntity.class);
        registration.registerBlockDataProvider(Provider.INSTANCE, PowerNode.class);
        registration.registerBlockDataProvider(Provider.INSTANCE, GraphicsNode.class);
    }
    @Override public void registerClient(IWailaClientRegistration registration) {
        registration.registerEnergyStorageClient(ComputerCharge.INSTANCE);
        registration.registerBlockComponent(Provider.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.communicationsBlockClass());
        registration.registerBlockComponent(GeneratorInfo.INSTANCE,net.sprocketgames.mainframe.hardware.power.GeneratorDiagnostics.blockClass());
        registration.registerBlockComponent(TrayInfo.INSTANCE,TrayReadout.blockClass());
        registration.registerBlockComponent(ThermalInfo.INSTANCE,net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.blockClass());
        registration.registerBlockComponent(ThermalInfo.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.conductorClass());
        registration.registerBlockComponent(ThermalInfo.INSTANCE,net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.finClass());
        registration.registerBlockComponent(Provider.INSTANCE,MachineBlock.class);
        registration.registerBlockComponent(Provider.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.driveBlockClass());
        registration.registerBlockComponent(Cooling.INSTANCE,net.sprocketgames.mainframe.hardware.power.ReservoirBlock.class);
        registration.registerBlockComponent(Cooling.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.coolantPipeClass());
        registration.registerBlockComponent(Cooling.INSTANCE,net.sprocketgames.mainframe.hardware.HardwareBlocks.coolantPortClass());
        registration.registerBlockComponent(Cooling.INSTANCE,net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.blockClass());
        registration.registerBlockComponent(Discovery.INSTANCE,net.minecraft.world.level.block.Block.class);
        registration.registerBlockComponent(Provider.INSTANCE, DeviceBlock.class);
        registration.registerBlockComponent(Provider.INSTANCE, CpuControlBlock.class);
        registration.registerBlockComponent(Provider.INSTANCE, SupplyBlock.class);
        registration.registerBlockComponent(Provider.INSTANCE, GraphicsNode.Controller.class);
        registration.registerBlockComponent(Provider.INSTANCE, GraphicsNode.Output.class);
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
    private enum TrayInfo implements ViewerData,IBlockComponentProvider {
        INSTANCE;
        private static final ResourceLocation UID=ResourceLocation.fromNamespaceAndPath("mainframe","cable_tray_status");
        public ResourceLocation getUid(){return UID;}
        public void inspect(CompoundTag tag,BlockAccessor access){
            if(access.getLevel() instanceof ServerLevel level){
                tag.putLong("trayPos",access.getPosition().asLong());
                tag.putIntArray("tray",TrayReadout.inspect(level,access.getPosition(),access.getPlayer()));
            }
        }
        public void appendTooltip(ITooltip tip,BlockAccessor access,IPluginConfig config){
            var data=access.getServerData();
            if(!data.contains("trayPos") || data.getLong("trayPos")!=access.getPosition().asLong())return;
            TrayReadout.describe(data.getIntArray("tray"),access.getSide(),tip::add);
        }
    }
    private enum ThermalInfo implements ViewerData,IBlockComponentProvider {
        INSTANCE;
        private static final ResourceLocation UID=ResourceLocation.fromNamespaceAndPath("mainframe","thermal_station_status");
        public ResourceLocation getUid(){return UID;}
        public void inspect(CompoundTag tag,BlockAccessor access){
            if(access.getLevel() instanceof ServerLevel level){
                var values=net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.inspect(level,access.getPosition(),access.getPlayer().getUUID());
                if(values.length>0){tag.putLong("stationPos",access.getPosition().asLong());tag.putLongArray("station",values);}
            }
        }
        public void appendTooltip(ITooltip tip,BlockAccessor access,IPluginConfig config){
            var data=access.getServerData();
            if(!data.contains("stationPos") || data.getLong("stationPos")!=access.getPosition().asLong())return;
            net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.lines(data.getLongArray("station")).forEach(tip::add);
        }
    }
    private enum GeneratorInfo implements ViewerData, IBlockComponentProvider {
        INSTANCE;
        private static final ResourceLocation UID=ResourceLocation.fromNamespaceAndPath("mainframe","generator_status");
        public ResourceLocation getUid(){return UID;}
        public void inspect(CompoundTag tag,BlockAccessor access){
            if(access.getLevel() instanceof ServerLevel level){tag.putLong("generatorPos",access.getPosition().asLong());tag.putLongArray("generator",net.sprocketgames.mainframe.hardware.power.GeneratorDiagnostics.inspect(level,access.getPosition(),access.getPlayer().getUUID()));}
        }
        public void appendTooltip(ITooltip tip,BlockAccessor access,IPluginConfig config){
            if(access.getServerData().getLong("generatorPos")!=access.getPosition().asLong())return;
            long[] data=access.getServerData().getLongArray("generator");
            net.sprocketgames.mainframe.hardware.power.GeneratorDiagnostics.describe(data,tip::add);
        }
    }
    private enum Cooling implements ViewerData,IBlockComponentProvider {
        INSTANCE;
        private static final ResourceLocation UID=ResourceLocation.fromNamespaceAndPath("mainframe","cooling");
        public ResourceLocation getUid(){return UID;}
        public void inspect(CompoundTag tag,BlockAccessor access){
            if(access.getLevel() instanceof ServerLevel w){
                var values=net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.reservoirPanel(w,access.getPosition(),access.getPlayer().getUUID());
                if(values.length>0){tag.putLong("coolingPos",access.getPosition().asLong());tag.putLongArray("cooling",values);}
            }
        }
        public void appendTooltip(ITooltip tip,BlockAccessor access,IPluginConfig config){
            var data=access.getServerData();
            if(data.getLong("coolingPos")!=access.getPosition().asLong())return;
            long[] v=data.getLongArray("cooling");if(v.length==0)return;
            net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.coolingLines(v).forEach(tip::add);
        }
    }
    private enum Discovery implements ViewerData,IBlockComponentProvider {
        INSTANCE;
        private static final ResourceLocation UID=ResourceLocation.fromNamespaceAndPath("mainframe","attachment_hint");
        public ResourceLocation getUid(){return UID;}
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
            if(!MachineMeasurements.canAccessMachine(level,pos,actor))return;
            var values=InstrumentTargets.managed(level.getBlockState(pos))?new int[]{-3}:
                    sensor?DeviceEntity.inspectFace(level,pos,hit.getDirection(),actor).stream().sorted().mapToInt(Enum::ordinal).toArray():
                    new int[]{net.sprocketgames.mainframe.runtime.PortProbe.at(level,pos,actor)!=null?-2:-1};
            if(values.length==0)return;
            tag.putLong("bc_hint_pos",pos.asLong());tag.putInt("bc_hint_face",hit.getDirection().ordinal());
            tag.putIntArray("bc_hint",values);
        }
        public void appendTooltip(ITooltip tooltip,BlockAccessor access,IPluginConfig config){
            var tag=access.getServerData();
            var hints=tag.getIntArray("bc_hint");
            if(hints.length==0 || tag.getLong("bc_hint_pos")!=access.getPosition().asLong() ||
                    tag.getInt("bc_hint_face")!=access.getSide().ordinal())return;
            var held=held(access);
            if(hints[0]==-3){
                if(held.is(Mainframe.SENSOR.get().asItem()) || held.is(Mainframe.ACTUATOR.get().asItem()))
                    tooltip.add(Component.translatable("mainframe.jade.managed"));
            }else if(hints[0]<0){
                if(held.is(Mainframe.ACTUATOR.get().asItem()))
                    tooltip.add(Component.translatable(hints[0]==-2?"mainframe.jade.gate":"mainframe.jade.redstone"));
            }else if(held.is(Mainframe.SENSOR.get().asItem())){
                tooltip.add(Component.translatable("mainframe.jade.readings"));
                for(int i=0;i<Math.min(3,hints.length);i++)tooltip.add(Component.translatable("gui.mainframe.input."+hints[i]));
                if(hints.length>3)tooltip.add(Component.translatable("mainframe.help.more_readings",hints.length-3));
            }
        }
    }
    private enum Provider implements ViewerData, IBlockComponentProvider {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.fromNamespaceAndPath(Mainframe.ID, "device"); }
        @Override public void inspect(CompoundTag data, BlockAccessor access) {
            if (!(access.getPlayer() instanceof ServerPlayer actor) || !(access.getLevel() instanceof ServerLevel level)
                    || !AccessPolicy.allowed(level, access.getPosition(), actor.getUUID())) return;
            if (!level.hasChunkAt(access.getPosition()) || !AccessPolicy.allowed(level,access.getPosition(),actor.getUUID())) return;
            data.putLong("equipmentPos",access.getPosition().asLong());
            data.putString("equipmentBlock",access.getBlockState().getBlock().getDescriptionId());
            data.putString("equipmentDimension",level.dimension().toString());
            var name=net.sprocketgames.mainframe.hardware.JadeEquipmentName.read(level,access.getPosition(),access.getBlockEntity(),actor.getUUID());
            if(!name.isBlank())data.putString("equipmentName",name);
            var summary=net.sprocketgames.mainframe.hardware.HardwareReadout.jade(level,access.getPosition(),actor.getUUID());
            if(summary.length>0) {
                data.putIntArray("equipment",summary);
                return;
            }
            if (access.getBlockEntity() instanceof net.sprocketgames.mainframe.hardware.DriveEntity disk){
                if(net.sprocketgames.mainframe.hardware.HardwareBlocks.part(access.getBlockState())==net.sprocketgames.mainframe.core.HardwareSurvey.Part.DRIVE_PLATTER
                        && disk.allows(actor.getUUID()) && AccessPolicy.allowed(level,access.getPosition(),actor.getUUID()))
                    data.putIntArray("platter",new int[]{disk.biological()?2:disk.mining()?1:0,disk.usedMb()});
                return;
            }
            if (access.getBlockEntity() instanceof MachineEntity machine){
                if(machine.allowed(actor.getUUID()))machine.writeInspection(data);
                return;
            }
            if (access.getBlockEntity() instanceof GraphicsNode card) {
                data.putIntArray("graphics_card",card.inspect(actor.getUUID()));return;
            }
            if (access.getBlockEntity() instanceof PowerNode power) {
                if(net.sprocketgames.mainframe.hardware.HardwareBlocks.part(power.getBlockState()).powerController())
                    data.putIntArray("supply_assembly", power.inspection(actor.getUUID()));
                return;
            }
            if (!(access.getBlockEntity() instanceof DeviceEntity device)
                    || !AccessPolicy.canUse(device.ownerId(), actor.getUUID())) return;
            if(device.role()==DeviceBlock.Role.COMPUTER || !level.hasChunkAt(device.target())
                    || !AccessPolicy.allowed(level,device.target(),actor.getUUID()))return;
            if(device.role()==DeviceBlock.Role.ACTUATOR){
                data.putBoolean("output",device.output());
                if(level.getBlockEntity(device.target()) instanceof DeviceEntity target && target.role()==DeviceBlock.Role.INTERFACE)
                    data.putBoolean("transferControl",true);
            }
            net.sprocketgames.mainframe.runtime.PeripheralIndicator.writeSample(device,actor.getUUID(),data);
            data.putString("bc_target",level.getBlockState(device.target()).getBlock().getDescriptionId());
            if(device.role()==DeviceBlock.Role.INTERFACE){
                data.putBoolean("open",device.accepts());
                data.putLong("items",device.lastCommittedTransfer(net.sprocketgames.mainframe.core.PortLimits.Family.ITEM));
                data.putLong("fluid",device.lastCommittedTransfer(net.sprocketgames.mainframe.core.PortLimits.Family.FLUID));
                data.putLong("energy",device.lastCommittedTransfer(net.sprocketgames.mainframe.core.PortLimits.Family.ENERGY));
            }
        }
        @Override public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if(accessor.getBlockState().getBlock() instanceof GraphicsNode.Output){
                if(!GraphicsNode.Output.joined(accessor.getBlockState()))
                    tooltip.add(Component.translatable("mainframe.jade.no_card").withColor(0xffc774));
                return;
            }
            var tag = accessor.getServerData();
            if(!tag.contains("equipmentPos") || tag.getLong("equipmentPos")!=accessor.getPosition().asLong())return;
            if(!tag.getString("equipmentBlock").equals(accessor.getBlockState().getBlock().getDescriptionId())
                    || !tag.getString("equipmentDimension").equals(accessor.getLevel().dimension().toString()))return;
            String name=tag.getString("equipmentName");
            if(!name.isBlank())tooltip.add(Component.literal(name));
            net.sprocketgames.mainframe.hardware.HardwareReadout.describeJade(tag.getIntArray("equipment"),tooltip::add);
            var platter=tag.getIntArray("platter");
            HardwareReadout.platter(platter,tooltip::add);
            if(tag.contains("productionHost"))net.sprocketgames.mainframe.manufacturing.ProductionText.inspection(
                    tag.getString("productionHost"),tag.getInt("productionJobs"),tag.getInt("productionWorking"),tag.getBoolean("productionFull"),tooltip::add);
            ChargeReadout.describeJade(tag.getIntArray("supply_assembly"), tooltip::add);
            net.sprocketgames.mainframe.hardware.HardwareReadout.describeGraphicsJade(tag.getIntArray("graphics_card"), tooltip::add);
            if (tag.contains("bc_target")) tooltip.add(Component.translatable("gui.mainframe.jade.target",Component.translatable(tag.getString("bc_target"))));

            if(tag.contains("output"))tooltip.add(Component.translatable(
                    (tag.contains("transferControl")?"mainframe.jade.control.":"gui.mainframe.jade.output.")+tag.getBoolean("output")));
            if(tag.contains("open"))tooltip.add(Component.translatable("gui.mainframe.jade.gate."+tag.getBoolean("open")));
            HardwareReadout.sensor(tag.getLongArray("sensorSample"),tooltip::add);
            if(tag.contains("items"))HardwareReadout.transfers(tag.getLong("items"),tag.getLong("fluid"),tag.getLong("energy"),tooltip::add);
        }
    }
}
