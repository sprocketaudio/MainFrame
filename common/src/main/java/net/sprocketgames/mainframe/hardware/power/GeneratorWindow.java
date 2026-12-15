package net.sprocketgames.mainframe.hardware.power;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

public final class GeneratorWindow {
    public record View(BlockPos pos,int action,int status,double capacity,int generation,int output,int reserve,int maximum,double hot,double cold) implements CustomPacketPayload {
        static final Type<View> TYPE=StationPlatform.type("generator_window");
        static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=StreamCodec.of((b,p)->{b.writeBlockPos(p.pos);b.writeVarInt(p.action);b.writeVarInt(p.status);b.writeDouble(p.capacity);b.writeVarInt(p.generation);b.writeVarInt(p.output);b.writeVarInt(p.reserve);b.writeVarInt(p.maximum);b.writeDouble(p.hot);b.writeDouble(p.cold);},b->new View(b.readBlockPos(),b.readVarInt(),b.readVarInt(),b.readDouble(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readDouble(),b.readDouble()));
        public Type<View> type(){return TYPE;}
    }
    public record Close(BlockPos pos) implements CustomPacketPayload {
        static final Type<Close> TYPE=StationPlatform.type("generator_window_close");
        static final StreamCodec<RegistryFriendlyByteBuf,Close> CODEC=StreamCodec.of((b,p)->b.writeBlockPos(p.pos),b->new Close(b.readBlockPos()));
        public Type<Close> type(){return TYPE;}
    }
    private record Watch(GeneratorNode node,View previous){}
    private static final Map<UUID,Watch> WATCHERS=new HashMap<>();
    private GeneratorWindow(){}
    static void install(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(View.TYPE,View.CODEC,(p,c)->NativeGeneratorWindow.receive(p)).playToServer(Close.TYPE,Close.CODEC,(p,c)->{var player=c.player();var w=WATCHERS.get(player.getUUID());if(w!=null && w.node.getBlockPos().equals(p.pos))WATCHERS.remove(player.getUUID());}));
        NeoForge.EVENT_BUS.addListener(GeneratorWindow::tick);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->WATCHERS.clear());
    }
    static void open(ServerLevel world,ServerPlayer player,GeneratorNode node){
        if(!allowed(player,node))return;
        var view=snapshot(world,node,0);WATCHERS.put(player.getUUID(),new Watch(node,view));PacketDistributor.sendToPlayer(player,view);
    }
    private static boolean allowed(ServerPlayer player,GeneratorNode node){
        var pos=node.getBlockPos();return !node.isRemoved() && player.level()==node.getLevel() && player.level() instanceof ServerLevel world && world.hasChunkAt(pos) && world.getBlockEntity(pos)==node && !player.isSpectator() && player.distanceToSqr(pos.getCenter())<=Math.pow(player.blockInteractionRange()+1,2) && AccessPolicy.allowed(world,pos,player.getUUID());
    }
    private static View snapshot(ServerLevel world,GeneratorNode node,int action){var d=node.diagnostics(world);return new View(node.getBlockPos(),action,d.status().ordinal(),d.capacity(),d.generation(),d.output(),d.reserve(),d.reserveCapacity(),d.hot(),d.cold());}
    private static void tick(ServerTickEvent.Post event){
        if(WATCHERS.isEmpty() || event.getServer().getTickCount()%10!=0)return;
        var it=WATCHERS.entrySet().iterator();while(it.hasNext()){var entry=it.next();var p=event.getServer().getPlayerList().getPlayer(entry.getKey());var w=entry.getValue();
            try(var interaction=AccessPolicy.interaction(p)){
                if(p==null || !allowed(p,w.node)){if(p!=null)PacketDistributor.sendToPlayer(p,new View(w.node.getBlockPos(),2,0,0,0,0,0,0,0,0));it.remove();continue;}
                var v=snapshot((ServerLevel)p.level(),w.node,1);if(!v.equals(w.previous)){entry.setValue(new Watch(w.node,v));PacketDistributor.sendToPlayer(p,v);}
            }
        }
    }
}
