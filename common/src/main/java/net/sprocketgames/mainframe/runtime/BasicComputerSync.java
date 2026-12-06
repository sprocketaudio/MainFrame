package net.sprocketgames.mainframe.runtime;

import java.util.ArrayList;
import net.sprocketgames.mainframe.core.StarterPower;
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

public final class BasicComputerSync {
    private static final String PLAYER_PERSISTED="PlayerPersisted", VISITS="MainFrameBasicHelp";

    private static net.minecraft.nbt.CompoundTag child(net.minecraft.nbt.CompoundTag parent,String key){
        if(parent.get(key) instanceof net.minecraft.nbt.CompoundTag existing)return existing;
        var tag=new net.minecraft.nbt.CompoundTag();
        parent.put(key,tag);
        return tag;
    }

    public static boolean needsHelp(net.minecraft.nbt.CompoundTag playerData,UUID computer){
        return !(playerData.get(PLAYER_PERSISTED) instanceof net.minecraft.nbt.CompoundTag saved
                && saved.get(VISITS) instanceof net.minecraft.nbt.CompoundTag visits
                && visits.contains(computer.toString()));
    }

    public static void markHelpSeen(net.minecraft.nbt.CompoundTag playerData,UUID computer){
        child(child(playerData,PLAYER_PERSISTED),VISITS).putBoolean(computer.toString(),true);
    }

    public interface Menu {
        void receive(Snapshot snapshot);
        void numbers(ServerPlayer player, Numbers edit);
        void select(ServerPlayer player, Selection selection);
    }

    public static String status(StarterPower.Usage usage){
        return !usage.powered()?"no_power":usage.working()?"working":"idle";
    }

    public record Device(UUID id,String type,String block,String name,String attachment,int input,int jobs,
                         boolean online,long position,boolean sensor,boolean output) {}

    public record Selection(int menu,boolean sensor,UUID target) implements CustomPacketPayload {
        public static final Type<Selection> TYPE=NativePeripheralConfig.type("basic_rule_device");
        public static final StreamCodec<RegistryFriendlyByteBuf,Selection> CODEC=StreamCodec.of((b,p)->{
            b.writeVarInt(p.menu);b.writeBoolean(p.sensor);b.writeUUID(p.target);
        },b->new Selection(b.readVarInt(),b.readBoolean(),b.readUUID()));
        @Override public Type<Selection> type(){return TYPE;}
    }
    private static void optionalId(RegistryFriendlyByteBuf b,UUID id){
        b.writeBoolean(id!=null);
        if(id!=null)b.writeUUID(id);
    }
    private static UUID optionalId(RegistryFriendlyByteBuf b){return b.readBoolean()?b.readUUID():null;}

    public static boolean selectable(ControlEndpoint endpoint,UUID actor,boolean sensor){
        return endpoint!=null && endpoint.inspectionVisible(actor) && (sensor
                ?endpoint.measurements(actor).stream().anyMatch(input->!input.percentage()):endpoint.canAct(actor));
    }

    public record Snapshot(int menu, UUID computer, boolean configured, boolean checking, int blockReason,
                           boolean portAvailable, int furnaces, int jobs, StarterPower.Usage usage,UUID sensor,UUID actuator,int strength,boolean keepState,boolean outputOn,List<Integer> readings,List<Device> devices) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE=NativePeripheralConfig.type("basic_status_telemetry");
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((b,p)->{
            b.writeVarInt(p.menu); b.writeUUID(p.computer); b.writeBoolean(p.configured); b.writeBoolean(p.checking);
            b.writeVarInt(p.blockReason); b.writeBoolean(p.portAvailable); b.writeVarInt(p.furnaces); b.writeVarInt(p.jobs);
            b.writeVarInt(p.usage.received());b.writeVarInt(p.usage.consumed());
            b.writeVarInt(p.usage.smelting());b.writeVarInt(p.usage.automation());b.writeBoolean(p.usage.powered());
            optionalId(b,p.sensor);optionalId(b,p.actuator);b.writeVarInt(p.strength);b.writeBoolean(p.keepState);b.writeBoolean(p.outputOn);
            b.writeCollection(p.readings,(out,input)->out.writeVarInt(input));
            b.writeCollection(p.devices,(out,d)->{
                out.writeUUID(d.id);out.writeUtf(d.type,256);out.writeUtf(d.block,256);out.writeUtf(d.name,256);out.writeUtf(d.attachment,256);
                out.writeVarInt(d.input);out.writeVarInt(d.jobs);out.writeBoolean(d.online);out.writeLong(d.position);out.writeBoolean(d.sensor);out.writeBoolean(d.output);
            });
        },b->new Snapshot(b.readVarInt(),b.readUUID(),b.readBoolean(),b.readBoolean(),b.readVarInt(),b.readBoolean(),
                b.readVarInt(),b.readVarInt(),new StarterPower.Usage(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean()),
                optionalId(b),optionalId(b),b.readVarInt(),b.readBoolean(),b.readBoolean(),List.copyOf(b.<Integer,ArrayList<Integer>>readCollection(ArrayList::new,in->in.readVarInt())),b.readCollection(ArrayList::new,in->new Device(in.readUUID(),in.readUtf(256),in.readUtf(256),
                in.readUtf(256),in.readUtf(256),in.readVarInt(),in.readVarInt(),in.readBoolean(),in.readLong(),in.readBoolean(),in.readBoolean()))));
        @Override public Type<Snapshot> type(){return TYPE;}
    }

    public record Numbers(int menu,int threshold,int margin,int strength,boolean enable) implements CustomPacketPayload {
        public static final Type<Numbers> TYPE=NativePeripheralConfig.type("basic_rule_numbers");
        public static final StreamCodec<RegistryFriendlyByteBuf,Numbers> CODEC=StreamCodec.of((b,p)->{
            b.writeVarInt(p.menu);b.writeVarInt(p.threshold);b.writeVarInt(p.margin);b.writeVarInt(p.strength);b.writeBoolean(p.enable);
        },b->new Numbers(b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean()));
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
                }).playToServer(Selection.TYPE,Selection.CODEC,(p,ctx)->{
                    if(ctx.player() instanceof ServerPlayer player && player.containerMenu.containerId==p.menu
                            && player.containerMenu instanceof Menu m)m.select(player,p);
                }));
    }

    static Snapshot snapshot(StarterNetwork network,int menu,UUID computer,UUID actor,StarterController rule,
                             boolean usable,boolean allowed,StarterPower.Usage usage){
        boolean powered=usage.powered();
        int reason=network==null || network.status()!=WiredNetwork.Status.READY?5:
                !usable && network.linked() && !powered?8:!usable || !allowed?6:0;
        boolean checking=network==null;
        var devices=new ArrayList<Device>();
        boolean portAvailable=false;
        List<Integer> readingsForRule=List.of();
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
                            var gate=(ConfiguredPort)LoadedWorld.blockEntity(world,target);
                            if(seen.add((BlockEntity)gate))devices.add(row((BlockEntity)gate,gate.deviceId(),
                                    gate.portName().displayName(),"",-1,-1,end.canAct(actor),false,false));
                        }
                    }
                    if(!seen.add(block))continue;
                    boolean chooseSensor=inputs.containsKey(id) && selectable(end,actor,true);
                    boolean chooseOutput=outputs.containsKey(id) && selectable(end,actor,false);
                    var name=end.peripheralName();
                    var readings=chooseSensor?end.measurements(actor):java.util.Set.<net.sprocketgames.mainframe.core.StarterRule.Input>of();
                    if(chooseSensor && id.equals(rule.sensor))readingsForRule=readings.stream()
                            .filter(input->!input.percentage()).map(Enum::ordinal).sorted().toList();
                    var input=id.equals(rule.sensor) && readings.contains(rule.settings.input())?rule.settings.input():
                            readings.stream().min(java.util.Comparator.comparingInt(Enum::ordinal)).orElse(null);
                    devices.add(row(block,id,name==null?"":name.displayName(block.getBlockState().getBlock().getName()).getString(),
                            attachment,input==null?-1:input.ordinal(),-1,sensor || end.canAct(actor),chooseSensor,chooseOutput));
                }
            }
        }
        if(network!=null)for(var machine:network.manufacturingMachines(actor)){
            int active=powered?machine.activeProductionJobs():0;
            devices.add(row(machine,machine.deviceId(),machine.configuredName(),"",-1,active,usable && powered,false,false));
            furnaces++;jobs+=active;
        }
        var output=rule.enabled && reason==0 && rule.status<=2 && network!=null
                ?network.endpoint(rule.actuator,false,actor):null;
        boolean outputOn=output!=null && output.inspectionSignal()>0;
        return new Snapshot(menu,computer,rule.configured(),checking,reason,portAvailable,furnaces,jobs,usage,rule.sensor,rule.actuator,rule.signalStrength,rule.keepState,outputOn,readingsForRule,List.copyOf(devices));
    }

    private static Device row(BlockEntity block,UUID id,String name,String attachment,int input,int jobs,
                              boolean online,boolean sensor,boolean output){
        var item=block.getBlockState().getBlock().asItem();
        return new Device(id,net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString(),
                block.getBlockState().getBlock().getDescriptionId(),name,attachment,input,jobs,online,block.getBlockPos().asLong(),sensor,output);
    }
}
