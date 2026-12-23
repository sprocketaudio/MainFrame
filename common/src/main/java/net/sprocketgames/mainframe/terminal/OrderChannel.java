package net.sprocketgames.mainframe.terminal;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.manufacturing.Orders;

/** The preview and the last acknowledged snapshot belong to one authorised desktop session. */
final class OrderChannel {
    private static final Gson JSON=new Gson();
    private static final int MAX_BYTES=1000000;
    private final Orders.Session orders=new Orders.Session();
    private Orders.Frame previous;
    private int tick,requests;

    record Request(UUID ticket,int sequence,Orders.Command command) implements CustomPacketPayload {
        static final Type<Request> TYPE=StationPlatform.type("order_action");
        static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of((b,r)->{
            b.writeUUID(r.ticket);b.writeInt(r.sequence);
            var c=r.command;
            b.writeUtf(c.action(),64);b.writeUtf(c.id(),512);b.writeUtf(c.value(),1024);b.writeInt(c.number());
        },b->new Request(b.readUUID(),b.readInt(),new Orders.Command(b.readUtf(64),b.readUtf(512),b.readUtf(1024),b.readInt())));
        public Type<Request> type(){return TYPE;}
    }
    record Update(UUID ticket,int sequence,String error,byte[] frame) implements CustomPacketPayload {
        static final Type<Update> TYPE=StationPlatform.type("order_view");
        static final StreamCodec<RegistryFriendlyByteBuf,Update> CODEC=StreamCodec.of((b,r)->{
            b.writeUUID(r.ticket);b.writeInt(r.sequence);b.writeUtf(r.error,64);b.writeByteArray(r.frame);
        },b->new Update(b.readUUID(),b.readInt(),b.readUtf(64),b.readByteArray(MAX_BYTES)));
        public Type<Update> type(){return TYPE;}
        Orders.Frame data(){return frame.length==0?null:JSON.fromJson(new String(frame,StandardCharsets.UTF_8),Orders.Frame.class);}
    }
    static void install(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1")
                .playToServer(Request.TYPE,Request.CODEC,(r,c)->{
                    if(c.player() instanceof ServerPlayer player)StationRoom.orders(player,r);
                })
                .playToClient(Update.TYPE,Update.CODEC,(r,c)->StationClient.receiveOrders(r)));
    }

    void handle(ServerPlayer player,Request request){
        if(tick!=player.tickCount){tick=player.tickCount;requests=0;}
        if(++requests>4)return;
        var network=StationRoom.softwareNetwork(player);
        var command=request.command;
        String error="disconnected";
        Orders.Frame frame=null;
        boolean refresh=command.action().equals("refresh");
        if(network!=null){
            var cpu=network.cpu();
            error=refresh || command.action().equals("open")?"":Orders.edit(cpu,player,orders,command);
            frame=Orders.view(cpu,player,orders);
            if(refresh && frame!=null && frame.equals(previous))return;
        }
        byte[] data=frame==null?new byte[0]:JSON.toJson(frame).getBytes(StandardCharsets.UTF_8);
        if(data.length>MAX_BYTES){
            frame=null;data=new byte[0];error="too_large";
        }
        previous=frame;
        PacketDistributor.sendToPlayer(player,new Update(request.ticket,request.sequence,error,data));
    }
}
