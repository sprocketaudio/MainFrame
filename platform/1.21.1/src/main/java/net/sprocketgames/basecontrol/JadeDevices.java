package net.sprocketgames.basecontrol;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;
import net.sprocketgames.basecontrol.hardware.CpuEntity;
import net.sprocketgames.basecontrol.hardware.CpuControlBlock;
import net.sprocketgames.basecontrol.hardware.power.PowerNode;
import net.sprocketgames.basecontrol.hardware.power.SupplyBlock;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class JadeDevices implements IWailaPlugin {
    @Override public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(Discovery.INSTANCE,net.minecraft.world.level.block.Block.class);
        registration.registerBlockDataProvider(Provider.INSTANCE, DeviceEntity.class);
        registration.registerBlockDataProvider(Provider.INSTANCE, CpuEntity.class);
        registration.registerBlockDataProvider(Provider.INSTANCE, PowerNode.class);
    }
    @Override public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(Discovery.INSTANCE,net.minecraft.world.level.block.Block.class);
        registration.registerBlockComponent(Provider.INSTANCE, DeviceBlock.class);
        registration.registerBlockComponent(Provider.INSTANCE, CpuControlBlock.class);
        registration.registerBlockComponent(Provider.INSTANCE, SupplyBlock.class);
    }
    private enum Discovery implements IServerDataProvider<BlockAccessor>,IBlockComponentProvider {
        INSTANCE;
        private static final ResourceLocation UID=ResourceLocation.fromNamespaceAndPath("basecontrol","attachment_hint");
        public ResourceLocation getUid(){return UID;}
        private static net.minecraft.world.item.ItemStack held(BlockAccessor access){
            var main=access.getPlayer().getMainHandItem();
            return main.is(BaseControl.SENSOR.get().asItem()) || main.is(BaseControl.ACTUATOR.get().asItem())
                    ?main:access.getPlayer().getOffhandItem();
        }
        @Override public boolean shouldRequestData(BlockAccessor access){
            return held(access).is(BaseControl.SENSOR.get().asItem()) || held(access).is(BaseControl.ACTUATOR.get().asItem());
        }
        public void appendServerData(CompoundTag tag,BlockAccessor access){
            var player=access.getPlayer();
            boolean sensor=held(access).is(BaseControl.SENSOR.get().asItem());
            if(!sensor && !held(access).is(BaseControl.ACTUATOR.get().asItem()))return;
            if(!(access.getLevel() instanceof ServerLevel level) || player.level()!=level ||
                    !(player.pick(player.blockInteractionRange(),1,false) instanceof net.minecraft.world.phys.BlockHitResult hit) ||
                    hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK || !hit.getBlockPos().equals(access.getPosition()) ||
                    hit.getDirection()!=access.getSide())return;
            var pos=hit.getBlockPos();var actor=player.getUUID();
            if(!level.hasChunkAt(pos) || !AccessPolicy.allowed(level,pos,actor) || level.isEmptyBlock(pos))return;
            if(level.getBlockEntity(pos) instanceof net.sprocketgames.basecontrol.runtime.WiredDevice device &&
                    !AccessPolicy.teammate(device.ownerId(),actor))return;
            if(!MachineMeasurements.canAccessMachine(level,pos,actor))return;
            var values=sensor?DeviceEntity.inspectFace(level,pos,hit.getDirection(),actor).stream().sorted().mapToInt(Enum::ordinal).toArray():
                    new int[]{net.sprocketgames.basecontrol.runtime.PortProbe.at(level,pos,actor)!=null?-2:-1};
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
            if(hints[0]<0){
                if(held.is(BaseControl.ACTUATOR.get().asItem()))
                    tooltip.add(Component.translatable(hints[0]==-2?"basecontrol.help.jade_gate":"basecontrol.help.jade_redstone"));
            }else if(held.is(BaseControl.SENSOR.get().asItem())){
                for(int i=0;i<Math.min(3,hints.length);i++)tooltip.add(Component.translatable("gui.basecontrol.input."+hints[i]));
                if(hints.length>3)tooltip.add(Component.translatable("basecontrol.help.more_readings",hints.length-3));
            }
        }
    }
    private enum Provider implements IServerDataProvider<BlockAccessor>, IBlockComponentProvider {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.fromNamespaceAndPath(BaseControl.ID, "device"); }
        @Override public void appendServerData(CompoundTag data, BlockAccessor access) {
            if (!(access.getPlayer() instanceof ServerPlayer actor) || !(access.getLevel() instanceof ServerLevel level)
                    || !AccessPolicy.allowed(level, access.getPosition(), actor.getUUID())) return;
            if (access.getBlockEntity() instanceof PowerNode power) {
                if (power.canReadBackupCharge(actor.getUUID()))
                    data.putIntArray("bc_backup_charge", new int[]{power.stored(), power.capacity()});
                return;
            }
            if (access.getBlockEntity() instanceof CpuEntity cpu) {
                if (!AccessPolicy.teammate(cpu.ownerId(),actor.getUUID())) return;
                var result=net.sprocketgames.basecontrol.hardware.CpuLifecycle.report(cpu,actor.getUUID());
                if (result!=null) {
                    data.putString("bc_cpu",result.status().name().toLowerCase(java.util.Locale.ROOT));
                    data.putIntArray("bc_modules",new int[]{result.powerControllers().size(),result.networkControllers().size(),result.graphicsControllers().size()});
                    data.putInt("bc_width",result.width()); data.putInt("bc_slots",result.ruleSlots());
                    if (result.location()!=null) {
                        var at=result.location();
                        if (AccessPolicy.allowed(level,new net.minecraft.core.BlockPos(at.x(),at.y(),at.z()),actor.getUUID()))
                            data.putIntArray("bc_fault_pos",new int[]{at.x(),at.y(),at.z()});
                    }
                }
                return;
            }
            if (!(access.getBlockEntity() instanceof DeviceEntity device)
                    || !AccessPolicy.teammate(device.ownerId(), actor.getUUID())) return;
            if (device.role() != DeviceBlock.Role.COMPUTER && !AccessPolicy.allowed(level, device.target(), actor.getUUID())) return;
            String detail = switch (device.role()) {
                case COMPUTER -> "status."+device.rule.status;
                case ACTUATOR -> "jade.output."+device.output();
                case INTERFACE -> "jade.gate."+device.accepts();
                default -> "";
            };
            if (!detail.isEmpty()) data.putString("basecontrol_detail", detail);
            if (device.role()==DeviceBlock.Role.SENSOR || device.role()==DeviceBlock.Role.ACTUATOR)
                data.putString("bc_target",level.getBlockState(device.target()).getBlock().getDescriptionId());
        }
        @Override public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            var tag = accessor.getServerData();
            int[] charge = tag.getIntArray("bc_backup_charge");
            if (charge.length == 2)
                tooltip.add(Component.translatable("gui.basecontrol.jade.backup_charge", charge[0], charge[1]));
            if (tag.contains("basecontrol_detail")) tooltip.add(Component.translatable("gui.basecontrol."+tag.getString("basecontrol_detail")));
            if (tag.contains("bc_target")) tooltip.add(Component.translatable("gui.basecontrol.jade.target",Component.translatable(tag.getString("bc_target"))));
            if (tag.getString("bc_cpu").equals("formed")) {
                tooltip.add(Component.translatable("gui.basecontrol.jade.cpu",tag.getInt("bc_width"),tag.getInt("bc_slots")));
                var modules=tag.getIntArray("bc_modules");
                if(modules.length==3)tooltip.add(Component.translatable("basecontrol.hardware.modules",modules[0],modules[1],modules[2]));
            } else if (tag.contains("bc_cpu")) {
                int[] p=tag.getIntArray("bc_fault_pos");
                if (p.length==3) tooltip.add(Component.translatable("basecontrol.hardware."+tag.getString("bc_cpu"),p[0],p[1],p[2]));
                else tooltip.add(Component.translatable("gui.basecontrol.status.4"));
            }
        }
    }
}
