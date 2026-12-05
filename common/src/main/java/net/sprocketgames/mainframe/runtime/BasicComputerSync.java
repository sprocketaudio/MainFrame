package net.sprocketgames.mainframe.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.terminal.StationPlatform;

public final class BasicComputerSync {
    public interface Menu {
        void receive(Snapshot snapshot);
        void numbers(ServerPlayer player, Numbers edit);
    }

    public record Device(String type, String block, String name, String attachment, int input, int jobs, boolean online) {}

    public record Snapshot(int menu, UUID computer, boolean configured, boolean checking, int blockReason,
                           boolean portAvailable, int furnaces, int jobs, List<Device> devices) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE=StationPlatform.type("basic_status");
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((b,p)->{
            b.writeVarInt(p.menu); b.writeUUID(p.computer); b.writeBoolean(p.configured); b.writeBoolean(p.checking);
            b.writeVarInt(p.blockReason); b.writeBoolean(p.portAvailable); b.writeVarInt(p.furnaces); b.writeVarInt(p.jobs);
            b.writeCollection(p.devices,(out,d)->{
                out.writeUtf(d.type,256);out.writeUtf(d.block,256);out.writeUtf(d.name,256);out.writeUtf(d.attachment,256);
                out.writeVarInt(d.input);out.writeVarInt(d.jobs);out.writeBoolean(d.online);
            });
        },b->new Snapshot(b.readVarInt(),b.readUUID(),b.readBoolean(),b.readBoolean(),b.readVarInt(),b.readBoolean(),
                b.readVarInt(),b.readVarInt(),b.readCollection(ArrayList::new,in->new Device(in.readUtf(256),in.readUtf(256),
                in.readUtf(256),in.readUtf(256),in.readVarInt(),in.readVarInt(),in.readBoolean()))));
        @Override public Type<Snapshot> type(){return TYPE;}
    }

    public record Numbers(int menu,int threshold,int margin,boolean enable) implements CustomPacketPayload {
        public static final Type<Numbers> TYPE=StationPlatform.type("basic_rule_numbers");
        public static final StreamCodec<RegistryFriendlyByteBuf,Numbers> CODEC=StreamCodec.of((b,p)->{
            b.writeVarInt(p.menu);b.writeVarInt(p.threshold);b.writeVarInt(p.margin);b.writeBoolean(p.enable);
        },b->new Numbers(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean()));
        @Override public Type<Numbers> type(){return TYPE;}
    }

    public static void install(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1")
                .playToClient(Snapshot.TYPE,Snapshot.CODEC,(p,ctx)->{
                    var menu=ctx.player().containerMenu;
                    if(menu.containerId==p.menu && menu instanceof Menu m)m.receive(p);
                }).playToServer(Numbers.TYPE,Numbers.CODEC,(p,ctx)->{
                    if(ctx.player() instanceof ServerPlayer player && player.containerMenu.containerId==p.menu
                            && player.containerMenu instanceof Menu m)m.numbers(player,p);
                }));
    }

    static Snapshot snapshot(StarterNetwork network,int menu,UUID computer,UUID actor,StarterController rule,
                             boolean usable,boolean allowed,boolean powered){
        int reason=network==null || network.status()!=WiredNetwork.Status.READY?5:
                !usable && network.linked() && !powered?8:!usable || !allowed?6:0;
        boolean checking=network==null;
        var devices=new ArrayList<Device>();
        boolean portAvailable=false;
        int furnaces=0,jobs=0;
        if(usable && network!=null){
            var inputs=network.choices(actor,true);
            var outputs=network.choices(actor,false);
            if(reason==0){
                var sensor=network.endpoint(rule.sensor,true,actor);
                if(rule.sensor==null)reason=1;
                else if(!inputs.containsKey(rule.sensor) || sensor==null)reason=3;
                else if(rule.actuator==null)reason=2;
                else if(!outputs.containsKey(rule.actuator) || network.endpoint(rule.actuator,false,actor)==null)reason=4;
                else if(!sensor.measurements(actor).contains(rule.settings.input()))reason=7;
            }
            var seen=new java.util.HashSet<BlockEntity>();
            for(boolean sensor: new boolean[]{true,false}){
                for(var id:(sensor?inputs:outputs).keySet()){
                    var end=network.endpoint(id,sensor,actor);
                    if(!(end instanceof BlockEntity block) || !end.inspectionVisible(actor))continue;
                    var target=block.getBlockState().getOptionalValue(BlockStateProperties.FACING)
                            .map(face->block.getBlockPos().relative(face.getOpposite())).orElse(null);
                    String attachment="";
                    if(target!=null && block.getLevel() instanceof net.minecraft.server.level.ServerLevel world
                            && LoadedWorld.loaded(world,target) && AccessPolicy.allowed(world,target,actor)){
                        var state=world.getBlockState(target);
                        if(!state.isAir())attachment=state.getBlock().getDescriptionId();
                        if(!sensor && LoadedWorld.blockEntity(world,target) instanceof ConfiguredPort && end.profileSupport(actor)>0){
                            portAvailable=true;
                            if(seen.add(LoadedWorld.blockEntity(world,target))) devices.add(new Device(
                                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(state.getBlock().asItem()).toString(),
                                    attachment,"","",-1,-1,end.canAct(actor)));
                        }
                    }
                    if(seen.add(block))devices.add(row(block,"",attachment,
                            sensor && id.equals(rule.sensor) && end.measurements(actor).contains(rule.settings.input())?rule.settings.input().ordinal():-1,
                            -1,sensor || end.canAct(actor)));
                }
            }
        }
        if(network!=null)for(var machine:network.furnaces(actor)){
            int active=powered?machine.activeProductionJobs():0;
            devices.add(row(machine,machine.configuredName(),"",-1,active,usable && powered));
            furnaces++;jobs+=active;
        }
        return new Snapshot(menu,computer,rule.configured(),checking,reason,portAvailable,furnaces,jobs,List.copyOf(devices));
    }

    private static Device row(BlockEntity block,String name,String attachment,int input,int jobs,boolean online){
        var item=block.getBlockState().getBlock().asItem();
        return new Device(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString(),
                block.getBlockState().getBlock().getDescriptionId(),name,attachment,input,jobs,online);
    }
}
