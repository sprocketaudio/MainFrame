package net.sprocketgames.mainframe.audio;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.audio.MachineMix.Voice;
import net.sprocketgames.mainframe.hardware.ComputerAudio;
import net.sprocketgames.mainframe.hardware.power.ThermalAudio;
import net.sprocketgames.mainframe.terminal.StationPlatform;

/** Low-rate, nearby meter readings only. Manufacturing already replicates its visual state. */
final class MachineActivity {
    private static final int MAX_SOURCES=24, PERIOD=5, REFRESH=40;
    private static final CustomPacketPayload.Type<Snapshot> TYPE=StationPlatform.type("machine_activity");
    record Reading(Voice voice,int percent) {}
    record Snapshot(String dimension,Map<BlockPos,Reading> readings) implements CustomPacketPayload {
        static final StreamCodec<FriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((buf,p)->{
            buf.writeUtf(p.dimension);
            buf.writeVarInt(p.readings.size());
            p.readings.forEach((pos,r)->{
                buf.writeBlockPos(pos);
                buf.writeEnum(r.voice);
                buf.writeByte(r.percent);
            });
        },buf->{
            String dimension=buf.readUtf();
            int count=buf.readVarInt();
            if(count<0 || count>MAX_SOURCES)throw new IllegalArgumentException("Invalid machinery meter count");
            var readings=new HashMap<BlockPos,Reading>();
            for(int i=0;i<count;i++){
                var pos=buf.readBlockPos();
                var voice=buf.readEnum(Voice.class);
                int percent=buf.readUnsignedByte();
                if((voice!=Voice.BOILER && voice!=Voice.ARRAY && voice!=Voice.COMPUTER) || percent>100)
                    throw new IllegalArgumentException("Invalid machinery reading");
                readings.put(pos,new Reading(voice,percent));
            }
            return new Snapshot(dimension,Map.copyOf(readings));
        });
        public Type<Snapshot> type(){return TYPE;}
    }
    private record Sent(int tick,Snapshot packet) {}
    private static final Map<ServerPlayer,Sent> sent=new WeakHashMap<>();
    private static WeakReference<Level> receivedLevel=new WeakReference<>(null);
    private static long receivedTick;
    private static Map<BlockPos,Reading> received=Map.of();

    static void install(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1")
                .playToClient(TYPE,Snapshot.CODEC,(packet,ctx)->{
                    var level=ctx.player().level();
                    if(!StationPlatform.clientDimension(level).equals(packet.dimension))return;
                    receivedLevel=new WeakReference<>(level);
                    receivedTick=level.getGameTime();
                    received=packet.readings;
                }));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(ServerTickEvent.Post event)->{
            for(var player:event.getServer().getPlayerList().getPlayers()){
                if((player.tickCount+player.getId())%PERIOD==0)sample(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event)->sent.clear());
    }

    static Map<BlockPos,Reading> readings(Level world){
        return receivedLevel.get()==world && world.getGameTime()-receivedTick<REFRESH*2?received:Map.of();
    }

    static void nearby(Level level,Vec3 listener,int radius,Consumer<BlockEntity> visit){
        var origin=BlockPos.containing(listener);
        for(int x=(origin.getX()-radius)>>4;x<=(origin.getX()+radius)>>4;x++){
            for(int z=(origin.getZ()-radius)>>4;z<=(origin.getZ()+radius)>>4;z++){
                var chunk=level.getChunkSource().getChunkNow(x,z);
                if(chunk==null)continue;
                for(var entity:chunk.getBlockEntities().values()){
                    if(!entity.isRemoved() && entity.getBlockPos().distToCenterSqr(listener)<=radius*radius)visit.accept(entity);
                }
            }
        }
    }

    private static void sample(ServerPlayer player){
        var listener=player.getEyePosition();
        var world=player.level();
        var readings=new HashMap<BlockPos,Reading>();
        nearby(world,listener,16,entity->{
            var voice=ThermalAudio.anchor(entity);
            if(voice==null && ComputerAudio.anchor(entity))voice=Voice.COMPUTER;
            if(voice==null || entity.getBlockPos().distToCenterSqr(listener)>Math.pow(voice.range+2,2))return;
            int value=voice==Voice.COMPUTER?ComputerAudio.activity(entity):ThermalAudio.activity(entity);
            if(value>0)readings.put(entity.getBlockPos(),new Reading(voice,Math.max(1,5*((value+2)/5))));
        });
        if(readings.size()>MAX_SOURCES){
            var sorted=new ArrayList<>(readings.keySet());
            sorted.sort(Comparator.comparingDouble(pos->pos.distToCenterSqr(listener)));
            sorted.subList(MAX_SOURCES,sorted.size()).forEach(readings::remove);
        }
        var last=sent.get(player);
        if(readings.isEmpty() && last==null)return;
        var packet=new Snapshot(StationPlatform.clientDimension(world),Map.copyOf(readings));
        if(last!=null && last.packet.equals(packet) && player.tickCount-last.tick<REFRESH)return;
        PacketDistributor.sendToPlayer(player,packet);
        if(readings.isEmpty())sent.remove(player);
        else sent.put(player,new Sent(player.tickCount,packet));
    }

    private MachineActivity(){}
}
