package net.sprocketgames.mainframe.watch;

import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.terminal.StationPlatform;

/** Send a single visual cue per burst. Observers generate their own fragments. */
public final class WatchEffects {
    private WatchEffects(){}
    record Burst(int player,Ability ability,Vec3 from,Vec3 to,int phase) implements CustomPacketPayload {
        static final Type<Burst> TYPE=StationPlatform.type("watch_burst");
        public Type<Burst> type(){return TYPE;}
        void write(RegistryFriendlyByteBuf b){
            b.writeVarInt(player);b.writeEnum(ability);
            b.writeDouble(from.x).writeDouble(from.y).writeDouble(from.z);
            b.writeDouble(to.x).writeDouble(to.y).writeDouble(to.z);
            b.writeByte(phase);
        }
        static Vec3 vector(RegistryFriendlyByteBuf b){return new Vec3(b.readDouble(),b.readDouble(),b.readDouble());}
        static Burst read(RegistryFriendlyByteBuf b){
            return new Burst(b.readVarInt(),b.readEnum(Ability.class),vector(b),vector(b),b.readByte());
        }
    }

    public static void emit(ServerPlayer p,Ability ability,Vec3 from,Vec3 to,int phase){
        var level=(ServerLevel)p.level();
        if(ability==Ability.RECALL){
            // Avoid broadcasting the paired computer location to departure observers.
            if(phase!=3)near(level,new Burst(p.getId(),ability,from,from,2));
            if(phase!=2)near(level,new Burst(p.getId(),ability,to,to,3));
            return;
        }
        var burst=new Burst(p.getId(),ability,from,to,phase);
        if(ability==Ability.BLINK){
            for(var observer:level.players()){
                if(observer==p || observer.position().distanceToSqr(from)<4096 || observer.position().distanceToSqr(to)<4096)
                    PacketDistributor.sendToPlayer(observer,burst);
            }
        }else near(level,burst);
    }
    static final int LOCKDOWN=6;
    static void lockdown(net.minecraft.world.entity.LivingEntity target){
        var pos=target.position();
        near((ServerLevel)target.level(),new Burst(target.getId(),Ability.DISCHARGE,pos,pos,LOCKDOWN));
    }

    private static void near(ServerLevel level,Burst burst){
        var a=burst.from;
        PacketDistributor.sendToPlayersNear(level,null,a.x,a.y,a.z,burst.phase==4?32:64,burst);
    }

    private record Mining(BlockPos pos,int start){}
    private static final WeakHashMap<ServerPlayer,Mining> mining=new WeakHashMap<>();
    private static final WeakHashMap<ServerPlayer,Integer> pulses=new WeakHashMap<>();

    private static boolean interact(ServerPlayer p,BlockPos pos){
        if(!Abilities.reaching(p) || !p.level().hasChunkAt(pos))return false;
        double range=p.blockInteractionRange();
        if(!(p.pick(range,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || !hit.getBlockPos().equals(pos))return false;
        if(p.getEyePosition().distanceToSqr(hit.getLocation())<=(p.isCreative()?25:20.25))return false;
        if(pulses.getOrDefault(p,-10)+3<=p.tickCount){
            pulses.put(p,p.tickCount);
            emit(p,Ability.EXTENDED_REACH,p.position(),hit.getLocation(),5);
        }
        return true;
    }
    public static void install(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("2").playToClient(Burst.TYPE,
                StreamCodec.of((b,msg)->msg.write(b),Burst::read),(msg,c)->Fragments.receive(msg)));
        var events=NeoForge.EVENT_BUS;
        events.addListener(EventPriority.LOWEST,true,(PlayerInteractEvent.RightClickBlock e)->{
            if(e.isCanceled() && !e.getCancellationResult().consumesAction())return;
            if(e.getEntity() instanceof ServerPlayer p)interact(p,e.getPos());
        });
        events.addListener(EventPriority.LOWEST,(PlayerInteractEvent.LeftClickBlock e)->{
            if(!(e.getEntity() instanceof ServerPlayer p))return;
            mining.remove(p);
            if(e.getAction()==PlayerInteractEvent.LeftClickBlock.Action.START && interact(p,e.getPos()) && !p.isCreative())
                mining.put(p,new Mining(e.getPos().immutable(),p.tickCount));
        });
        events.addListener((PlayerTickEvent.Post e)->{
            if(!(e.getEntity() instanceof ServerPlayer p) || mining.isEmpty())return;
            var m=mining.get(p);
            if(m!=null && (p.tickCount-m.start)%5==0 && (p.tickCount-m.start>=1200 || !interact(p,m.pos)))mining.remove(p);
        });
    }
}
