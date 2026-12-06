package net.sprocketgames.mainframe.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.hardware.wiring.CableRoutes;

public final class PeripheralConfig {
    private static final WeakHashMap<ServerPlayer,Session> SESSIONS=new WeakHashMap<>();
    private static final int PORT_FIELDS=new PortMenuData().getCount();

    public enum Operation { REFRESH, RENAME, READING, POLL, PORT, CLOSE, RANGE, PORT_RENAME }

    public record Request(UUID session,Operation operation,int value,String name) implements CustomPacketPayload {
        public static final Type<Request> TYPE=NativePeripheralConfig.type("peripheral_config_request");
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeEnum(p.operation);b.writeVarInt(p.value);b.writeUtf(p.name,48);
        },b->new Request(b.readUUID(),b.readEnum(Operation.class),b.readVarInt(),b.readUtf(48)));
        @Override public Type<Request> type(){return TYPE;}
    }

    public record View(UUID session,BlockPos pos,boolean open,boolean sensor,String name,String attached,
                       boolean linked,int signal,List<Integer> inputs,int input,boolean available,long reading,
                       int poll,List<Integer> port,String notice,int range,String portName) implements CustomPacketPayload {
        public static final Type<View> TYPE=NativePeripheralConfig.type("peripheral_config_view");
        public static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeBlockPos(p.pos);b.writeBoolean(p.open);b.writeBoolean(p.sensor);
            b.writeUtf(p.name,128);b.writeUtf(p.attached,256);b.writeBoolean(p.linked);b.writeVarInt(p.signal);
            b.writeCollection(p.inputs,(out,value)->out.writeVarInt(value));b.writeVarInt(p.input);
            b.writeBoolean(p.available);b.writeLong(p.reading);b.writeVarInt(p.poll);
            b.writeCollection(p.port,(out,value)->out.writeVarInt(value));b.writeUtf(p.notice,64);b.writeVarInt(p.range);b.writeUtf(p.portName,128);
        },b->new View(b.readUUID(),b.readBlockPos(),b.readBoolean(),b.readBoolean(),b.readUtf(128),b.readUtf(256),
                b.readBoolean(),b.readVarInt(),List.copyOf(b.<Integer,ArrayList<Integer>>readCollection(ArrayList::new,in->in.readVarInt())),
                b.readVarInt(),b.readBoolean(),b.readLong(),b.readVarInt(),
                List.copyOf(b.<Integer,ArrayList<Integer>>readCollection(ArrayList::new,in->in.readVarInt())),b.readUtf(64),b.readVarInt(),b.readUtf(128)));
        @Override public Type<View> type(){return TYPE;}
    }

    private static final class Session {
        final UUID token=UUID.randomUUID(),device;
        final ServerLevel world;
        final BlockPos pos;
        final boolean sensor;
        long nextRefresh,expires,lastEdit=Long.MIN_VALUE;
        int input=-1;
        Session(ServerLevel world,BlockPos pos,UUID device,boolean sensor){
            this.world=world;this.pos=pos.immutable();this.device=device;this.sensor=sensor;
            expires=world.getGameTime()+100;
        }
    }

    private PeripheralConfig(){}

    public static void install(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1")
                .playToClient(View.TYPE,View.CODEC,(p,ctx)->NativePeripheralConfig.receive(p))
                .playToServer(Request.TYPE,Request.CODEC,(p,ctx)->{
                    if(ctx.player() instanceof ServerPlayer player)handle(player,p);
                }));
    }

    public static void open(ServerPlayer player,ServerLevel world,BlockPos pos,boolean sensor){
        if(!(LoadedWorld.blockEntity(world,pos) instanceof ControlEndpoint endpoint) || endpoint.peripheralName()==null)return;
        var session=new Session(world,pos,endpoint.deviceId(),sensor);
        if(resolve(player,session)==null)return;
        SESSIONS.put(player,session);
        publish(player,session,endpoint,true,null);
    }

    private static ControlEndpoint resolve(ServerPlayer player,Session session){
        if(player.isSpectator() || player.level()!=session.world || session.world.getGameTime()>session.expires
                || player.distanceToSqr(session.pos.getCenter())>Math.pow(player.blockInteractionRange()+1,2)
                || !AccessPolicy.allowed(session.world,session.pos,player.getUUID())
                || !(LoadedWorld.blockEntity(session.world,session.pos) instanceof ControlEndpoint end)
                || end.peripheralName()==null || !session.device.equals(end.deviceId())
                || !AccessPolicy.teammate(end.ownerId(),player.getUUID()))return null;
        return end;
    }

    private static void handle(ServerPlayer player,Request request){
        var session=SESSIONS.get(player);
        if(session==null || !session.token.equals(request.session))return;
        if(request.operation==Operation.CLOSE){SESSIONS.remove(player);return;}
        var endpoint=resolve(player,session);
        if(endpoint==null){
            SESSIONS.remove(player);
            publish(player,session,null,false,"device_inaccessible");
            return;
        }
        long tick=session.world.getGameTime();
        if(request.operation==Operation.REFRESH){
            if(tick<session.nextRefresh)return;
            session.nextRefresh=tick+8;
        }else{
            if(tick==session.lastEdit)return;
            session.lastEdit=tick;
        }
        session.expires=tick+100;
        var block=(BlockEntity)endpoint;
        var actor=player.getUUID();
        String notice=null;
        var target=target(block);
        switch(request.operation){
            case RENAME -> {
                if(!AccessPolicy.mayBuild(player,session.world,session.pos))notice="device_inaccessible";
                else if(!endpoint.peripheralName().rename(request.name,block::setChanged))notice="invalid_device_name";
            }
            case RANGE -> notice=PeripheralSettings.updateRange(endpoint,player,request.value);
            case PORT_RENAME -> notice=PeripheralSettings.renamePort(endpoint,player,null,request.name);
            case READING -> {
                if(session.sensor && request.value>=0 && request.value<StarterRule.Input.values().length)
                    session.input=request.value;
            }
            case POLL -> {
                var network=session.sensor?AdvancedNetwork.atPeripheral(session.world,session.pos,actor,true):null;
                notice=PeripheralSettings.updatePolling(network,endpoint,player,request.value);
            }
            case PORT -> {
                var port=port(session,endpoint,actor,target);
                if(port==null || !AccessPolicy.mayBuild(player,session.world,session.pos)
                        || !AccessPolicy.mayBuild(player,session.world,target)
                        )notice="bindings";
                else if(request.value==PortMenuData.RELEASE){
                    var network=AdvancedNetwork.atPeripheral(session.world,session.pos,actor,false);
                    if(network==null || !RoutedControl.authority(network,session.device,actor).isEmpty())notice="active_port";
                    else if(!PortEditor.edit(port,request.value,player.getMainHandItem(),actor,()->{}))notice="bindings";
                }else if(!(request.name.isEmpty()
                        ? PortEditor.edit(port,request.value,player.getMainHandItem(),actor,()->{})
                        : PortEditor.setLimit(port,request.value,request.name)))notice="bindings";
            }
            default -> { }
        }
        publish(player,session,endpoint,false,notice);
    }

    private static BlockPos target(BlockEntity device){
        return device.getBlockPos().relative(device.getBlockState().getValue(BlockStateProperties.FACING).getOpposite());
    }

    private static boolean link(Session session,ControlEndpoint endpoint,UUID actor){
        if(!endpoint.inspectionVisible(actor))return false;
        for(var side:Direction.values()){
            var link=CableRoutes.link(session.world,session.pos,side,actor,CableRoutes.Domain.NETWORK);
            if(link!=null && link.status()==WiredNetwork.Status.READY)return true;
        }
        return false;
    }

    private static ConfiguredPort port(Session session,ControlEndpoint endpoint,UUID actor,BlockPos target){
        return !session.sensor && LoadedWorld.loaded(session.world,target) && endpoint.inspectionVisible(actor)
                && endpoint.canAct(actor) && endpoint.profileSupport(actor)>0 && link(session,endpoint,actor)
                ?PortProbe.at(session.world,target,actor):null;
    }

    private static void publish(ServerPlayer player,Session session,ControlEndpoint endpoint,boolean open,String notice){
        if(endpoint==null){
            PacketDistributor.sendToPlayer(player,new View(session.token,session.pos,false,session.sensor,"","",false,-1,
                    List.of(),-1,false,0,0,List.of(),notice,0,""));
            return;
        }
        var actor=player.getUUID();
        var block=(BlockEntity)endpoint;
        var target=target(block);
        var network=AdvancedNetwork.atPeripheral(session.world,session.pos,actor,session.sensor);
        boolean visible=endpoint.inspectionVisible(actor);
        String attached=visible && LoadedWorld.loaded(session.world,target) && !session.world.getBlockState(target).isAir()
                ?session.world.getBlockState(target).getBlock().getDescriptionId():"";
        String name=network!=null?network.deviceName(endpoint,actor):
                endpoint.peripheralName().displayName(block.getBlockState().getBlock().getName()).getString();
        var inputs=session.sensor && visible?endpoint.measurements(actor).stream().map(Enum::ordinal).sorted().toList():List.<Integer>of();
        if(!inputs.contains(session.input))session.input=inputs.isEmpty()?-1:inputs.getFirst();
        var reading=session.input<0?StarterRule.Reading.missing():
                endpoint.readMeasurement(actor,StarterRule.Input.values()[session.input]);
        var data=new PortMenuData();
        var gate=port(session,endpoint,actor,target);
        if(gate!=null)data.snapshot(gate.limits(),session.world.getGameTime(),false,gate.supportsChemicals(),
                (family,id)->NativePeripheralConfig.resourceId(family,id));
        var namedPort=PeripheralSettings.attachedPort(endpoint,actor);
        var fields=new ArrayList<Integer>(PORT_FIELDS);
        if(gate!=null)for(int i=0;i<PORT_FIELDS;i++)fields.add(data.get(i));
        PacketDistributor.sendToPlayer(player,new View(session.token,session.pos,open,session.sensor,name,attached,link(session,endpoint,actor),
                !session.sensor && visible?endpoint.inspectionSignal():-1,inputs,session.input,reading.available(),reading.value(),
                network==null || !session.sensor?0:network.configuredPoll(session.device,actor),List.copyOf(fields),notice==null?"":notice,
                PeripheralSettings.range(endpoint),namedPort==null?"":namedPort.portName().displayName()));
    }
}
