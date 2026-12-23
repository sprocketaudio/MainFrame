package net.sprocketgames.mainframe.wear;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.terminal.StationPlatform;

record WearPacket(String op,String value) implements CustomPacketPayload {
    static final Type<WearPacket> ACTION=StationPlatform.type("visor_action"),DATA=StationPlatform.type("visor_data");
    static StreamCodec<RegistryFriendlyByteBuf,WearPacket> codec(int max){
        return StreamCodec.of((b,p)->{b.writeUtf(p.op,20);b.writeUtf(p.value,max);},b->new WearPacket(b.readUtf(20),b.readUtf(max)));
    }
    public Type<WearPacket> type(){return op.startsWith("#")?DATA:ACTION;}
    static void send(ServerPlayer p,String key,String value){PacketDistributor.sendToPlayer(p,new WearPacket("#"+key,value));}
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar("1")
                .playToServer(ACTION,codec(160),(p,c)->{if(c.player() instanceof ServerPlayer player)FieldNotes.request(player,p);})
                .playToClient(DATA,codec(40000),(p,c)->VisorClient.receive(p)));
    }
}
