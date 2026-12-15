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
import net.minecraft.world.item.ItemStack;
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
    private static final int SESSION_TICKS=2400;

    public enum Operation { REFRESH, RENAME, READING, POLL, PORT, CLOSE, RANGE, PORT_RENAME, OPEN_PORT, READING_RESOURCE, MONITOR }

    public record Request(UUID session,Operation operation,int value,String name) implements CustomPacketPayload {
        public static final Type<Request> TYPE=NativePeripheralConfig.type("peripheral_config_request");
        public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeEnum(p.operation);b.writeVarInt(p.value);b.writeUtf(p.name,256);
        },b->new Request(b.readUUID(),b.readEnum(Operation.class),b.readVarInt(),b.readUtf(256)));
        @Override public Type<Request> type(){return TYPE;}
    }

    public record View(UUID session,BlockPos pos,boolean open,boolean sensor,String name,String attached,
                       boolean linked,int signal,List<Integer> inputs,int input,boolean available,long reading,
                       int poll,List<Integer> port,String notice,int range,String portName,boolean resourceInterface,boolean remote,
                       String readingResource,int monitor,boolean nativeTarget) implements CustomPacketPayload {
        public static final Type<View> TYPE=NativePeripheralConfig.type("peripheral_config_view");
        public static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeBlockPos(p.pos);b.writeBoolean(p.open);b.writeBoolean(p.sensor);
            b.writeUtf(p.name,128);b.writeUtf(p.attached,256);b.writeBoolean(p.linked);b.writeVarInt(p.signal);
            b.writeCollection(p.inputs,(out,value)->out.writeVarInt(value));b.writeVarInt(p.input);
            b.writeBoolean(p.available);b.writeLong(p.reading);b.writeVarInt(p.poll);
            b.writeCollection(p.port,(out,value)->out.writeVarInt(value));b.writeUtf(p.notice,64);b.writeVarInt(p.range);b.writeUtf(p.portName,128);
            b.writeBoolean(p.resourceInterface);b.writeBoolean(p.remote);
            b.writeUtf(p.readingResource,256);b.writeVarInt(p.monitor);b.writeBoolean(p.nativeTarget);
        },b->new View(b.readUUID(),b.readBlockPos(),b.readBoolean(),b.readBoolean(),b.readUtf(128),b.readUtf(256),
                b.readBoolean(),b.readVarInt(),List.copyOf(b.<Integer,ArrayList<Integer>>readCollection(ArrayList::new,in->in.readVarInt())),
                b.readVarInt(),b.readBoolean(),b.readLong(),b.readVarInt(),
                List.copyOf(b.<Integer,ArrayList<Integer>>readCollection(ArrayList::new,in->in.readVarInt())),b.readUtf(64),b.readVarInt(),b.readUtf(128),b.readBoolean(),b.readBoolean(),b.readUtf(256),b.readVarInt(),b.readBoolean()));
        @Override public Type<View> type(){return TYPE;}
    }

    private static final class Session {
        final UUID token=UUID.randomUUID(),device;
        final ServerLevel world;
        final BlockPos pos;
        final boolean sensor;
        boolean resourceInterface;
        Session parent;
        java.util.function.Predicate<ServerPlayer> remote;
        long nextRefresh,expires,lastEdit=Long.MIN_VALUE;
        int input=-1;
        String readingResource="";
        Session(ServerLevel world,BlockPos pos,UUID device,boolean sensor){
            this.world=world;this.pos=pos.immutable();this.device=device;this.sensor=sensor;
            expires=world.getGameTime()+SESSION_TICKS;
        }
    }

    private PeripheralConfig(){}

    public static void install(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("3")
                .playToClient(View.TYPE,View.CODEC,(p,ctx)->NativePeripheralConfig.receive(p))
                .playToServer(Request.TYPE,Request.CODEC,(p,ctx)->{
                    if(ctx.player() instanceof ServerPlayer player)handle(player,p);
                }));
    }

    public static void open(ServerPlayer player,ServerLevel world,BlockPos pos,boolean sensor){
        openDevice(player,world,pos,sensor,null);
    }
    public static void openDevice(ServerPlayer player,ServerLevel world,BlockPos pos,boolean sensor,
                                  java.util.function.Predicate<ServerPlayer> remote){
        try(var interaction=AccessPolicy.interaction(player)){
            if(!(LoadedWorld.blockEntity(world,pos) instanceof ControlEndpoint endpoint) || endpoint.peripheralName()==null)return;
            var session=new Session(world,pos,endpoint.deviceId(),sensor);
            session.remote=remote;
            if(resolve(player,session)==null){
                if(remote==null && canView(player,session))PlayerFeedback.accessDenied(player);
                return;
            }
            SESSIONS.put(player,session);
            publish(player,session,endpoint,true,null);
        }
    }
    public static void openInterface(ServerPlayer player,ServerLevel world,BlockPos pos,
                                     java.util.function.Predicate<ServerPlayer> remote){
        try(var interaction=AccessPolicy.interaction(player)){
            openInterface(player,world,pos,remote,null);
        }
    }
    private static void openInterface(ServerPlayer player,ServerLevel world,BlockPos pos,
                                      java.util.function.Predicate<ServerPlayer> remote,Session parent){
        var port=PortProbe.at(world,pos,player.getUUID());
        if(port==null)return;
        var session=new Session(world,pos,port.deviceId(),false);
        session.resourceInterface=true;
        session.remote=remote;
        session.parent=parent;
        if(!canView(player,session))return;
        SESSIONS.put(player,session);
        publishInterface(player,session,port,true,"");
    }

    private static boolean canView(ServerPlayer player,Session session){
        return !player.isSpectator() && session.world.getGameTime()<=session.expires
                && (session.remote!=null?session.remote.test(player):player.level()==session.world &&
                    player.distanceToSqr(session.pos.getCenter())<=Math.pow(player.blockInteractionRange()+1,2));
    }

    private static ControlEndpoint resolve(ServerPlayer player,Session session){
        if(!canView(player,session)
                || !AccessPolicy.allowed(session.world,session.pos,player.getUUID())
                || !(LoadedWorld.blockEntity(session.world,session.pos) instanceof ControlEndpoint end)
                || end.peripheralName()==null || !session.device.equals(end.deviceId())
                || !AccessPolicy.canUse(end.ownerId(),player.getUUID()))return null;
        return end;
    }

    private static void handle(ServerPlayer player,Request request){
        try(var interaction=AccessPolicy.interaction(player)){
            var session=SESSIONS.get(player);
            if(session==null || !session.token.equals(request.session))return;
            if(request.operation==Operation.CLOSE){
                if(session.parent==null)SESSIONS.remove(player);
                else {
                    session.parent.expires=session.parent.world.getGameTime()+SESSION_TICKS;
                    SESSIONS.put(player,session.parent);
                }
                return;
            }
            if(session.resourceInterface){handleInterface(player,session,request);return;}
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
            session.expires=tick+SESSION_TICKS;
            var block=(BlockEntity)endpoint;
            var actor=player.getUUID();
            String notice=null;
            var target=target(block);
            switch(request.operation){
                case OPEN_PORT -> {
                    var attached=PeripheralSettings.attachedPort(endpoint,actor);
                    if(attached instanceof BlockEntity portBlock){
                        openInterface(player,session.world,portBlock.getBlockPos(),
                                viewer->resolve(viewer,session)!=null && PeripheralSettings.attachedPort(endpoint,viewer.getUUID())==attached,session);
                        return;
                    }
                }
                case RENAME -> {
                    if(!AccessPolicy.mayBuild(player,session.world,session.pos))notice="device_inaccessible";
                    else if(!endpoint.peripheralName().rename(request.name,block::setChanged))notice="invalid_device_name";
                }
                case RANGE -> notice=PeripheralSettings.updateRange(endpoint,player,request.value);
                case PORT_RENAME -> notice=PeripheralSettings.renamePort(endpoint,player,null,request.name);
                case MONITOR -> {
                    if(!session.sensor || !AccessPolicy.mayBuild(player,session.world,session.pos))notice="device_inaccessible";
                    else if(request.value==-1)endpoint.monitoredInput(null);
                    else if(request.value>=0 && request.value<StarterRule.Input.values().length){
                        var input=StarterRule.Input.values()[request.value];
                        if(input.automaticFault()!=null && endpoint.measurements(actor).contains(input))endpoint.monitoredInput(input);
                    }
                }
                case READING -> {
                    if(session.sensor && request.value>=0 && request.value<StarterRule.Input.values().length
                            && endpoint.measurements(actor).contains(StarterRule.Input.values()[request.value])){
                        session.input=request.value;
                        session.readingResource="";
                    }
                }
                case READING_RESOURCE -> {
                    if(session.sensor && session.input>=0){
                        var input=StarterRule.Input.values()[session.input];
                        if(input.selectable() && endpoint.measurements(actor).contains(input)
                                && net.sprocketgames.mainframe.terminal.StationPlatform.resourceExists(input,request.name))
                            session.readingResource=request.name;
                    }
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
    }

    static BlockPos target(BlockEntity device){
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
                    List.of(),-1,false,0,0,List.of(),notice,0,"",false,session.remote!=null,"",-1,false));
            return;
        }
        var actor=player.getUUID();
        var block=(BlockEntity)endpoint;
        var target=target(block);
        var network=AdvancedNetwork.atPeripheral(session.world,session.pos,actor,session.sensor);
        boolean visible=endpoint.inspectionVisible(actor);
        boolean nativeTarget=visible && LoadedWorld.loaded(session.world,target)
                && net.sprocketgames.mainframe.hardware.InstrumentTargets.managed(session.world.getBlockState(target));
        if(!session.sensor && visible){
            target=net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.controlTarget(session.world,target,actor);
            visible=target!=null;
        }
        String attached=visible && LoadedWorld.loaded(session.world,target) && !session.world.getBlockState(target).isAir()
                ?session.world.getBlockState(target).getBlock().getDescriptionId():"";
        String name=network!=null?network.deviceName(endpoint,actor):
                endpoint.peripheralName().displayName(block.getBlockState().getBlock().getName()).getString();
        var inputs=session.sensor && visible?endpoint.measurements(actor).stream().map(Enum::ordinal).sorted().toList():List.<Integer>of();
        if(!inputs.contains(session.input)){
            session.input=inputs.isEmpty()?-1:inputs.getFirst();
            session.readingResource="";
        }
        var reading=session.input<0?StarterRule.Reading.missing():
                endpoint.readMeasurement(actor,StarterRule.Input.values()[session.input],session.readingResource);
        var namedPort=PeripheralSettings.attachedPort(endpoint,actor);
        int control=!session.sensor && visible?(namedPort==null?endpoint.inspectionSignal():namedPort.inspectionOpen()?1:0):-1;
        PacketDistributor.sendToPlayer(player,new View(session.token,session.pos,open,session.sensor,name,attached,link(session,endpoint,actor),
                control,inputs,session.input,reading.available(),reading.value(),
                network==null || !session.sensor?0:network.configuredPoll(session.device,actor),List.of(),notice==null?"":notice,
                PeripheralSettings.range(endpoint),namedPort==null?"":namedPort.portName().displayName(),false,session.remote!=null,session.readingResource,
                endpoint.monitoredInput()==null?-1:endpoint.monitoredInput().ordinal(),nativeTarget));
    }

    private static void handleInterface(ServerPlayer player,Session session,Request request){
        var actor=player.getUUID();
        var port=canView(player,session)?PortProbe.at(session.world,session.pos,actor):null;
        if(port==null || !session.device.equals(port.deviceId())){
            publishInterface(player,session,null,false,"device_inaccessible");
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
        session.expires=tick+SESSION_TICKS;
        if(session.parent!=null)session.parent.expires=tick+SESSION_TICKS;
        var block=(BlockEntity)port;
        String notice="";
        if(request.operation==Operation.RENAME || request.operation==Operation.PORT){
            if(!AccessPolicy.mayBuild(player,session.world,session.pos)
                    || !AccessPolicy.mayBuild(player,session.world,target(block)))notice="device_inaccessible";
            else if(request.operation==Operation.RENAME){
                if(!port.portName().rename(request.name,block::setChanged))notice="invalid_device_name";
            }else if(request.value==PortMenuData.RELEASE && !mayRelease(player,session,port))notice="active_port";
            else if(!(request.name.isEmpty()?PortEditor.edit(port,request.value,ItemStack.EMPTY,actor,()->{})
                    :PortMenuData.validButton(request.value) && request.value!=PortMenuData.RELEASE &&
                    (PortMenuData.operation(request.value)==0?PortEditor.selectFilter(port,request.value,request.name)
                            :PortEditor.setLimit(port,request.value,request.name))))notice="bindings";
        }
        publishInterface(player,session,port,false,notice);
    }

    private static boolean mayRelease(ServerPlayer player,Session session,ConfiguredPort port){
        var facing=BlockStateProperties.FACING;
        for(var face:Direction.values()){
            var pos=session.pos.relative(face);
            if(!LoadedWorld.loaded(session.world,pos))return false;
            var state=session.world.getBlockState(pos);
            if(!state.hasProperty(facing) || state.getValue(facing)!=face ||
                    !net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("mainframe:actuator"))continue;
            if(!AccessPolicy.mayBuild(player,session.world,pos)
                    || !(LoadedWorld.blockEntity(session.world,pos) instanceof ControlEndpoint endpoint))return false;
            var network=AdvancedNetwork.atPeripheral(session.world,pos,player.getUUID(),false);
            if(network==null || !RoutedControl.authority(network,endpoint.deviceId(),player.getUUID()).isEmpty())return false;
        }
        return true;
    }

    private static void publishInterface(ServerPlayer player,Session session,ConfiguredPort port,boolean open,String notice){
        var block=(BlockEntity)port;
        var destination=block==null?null:target(block);
        boolean attached=destination!=null && LoadedWorld.loaded(session.world,destination)
                && !session.world.getBlockState(destination).isAir();
        var fields=new ArrayList<Integer>(PORT_FIELDS);
        if(port!=null){
            var data=new PortMenuData();
            data.snapshot(port.limits(),session.world.getGameTime(),true,port.supportsChemicals(),NativePeripheralConfig::resourceId);
            for(int i=0;i<PORT_FIELDS;i++)fields.add(data.get(i));
        }
        PacketDistributor.sendToPlayer(player,new View(session.token,session.pos,open,false,
                port==null?"":port.portName().displayName(),
                attached?session.world.getBlockState(destination).getBlock().getDescriptionId():"",attached,
                port==null?-1:port.inspectionOpen()?1:0,List.of(),-1,false,0,0,List.copyOf(fields),notice,0,"",true,session.remote!=null,"",-1,false));
    }
}
