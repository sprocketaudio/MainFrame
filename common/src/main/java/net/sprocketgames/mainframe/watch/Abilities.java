package net.sprocketgames.mainframe.watch;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.*;
import net.sprocketgames.mainframe.terminal.*;
import static net.sprocketgames.mainframe.watch.Ability.*;

public final class Abilities {
    private Abilities(){}
    record Pad(UUID id,String name){}
    record Destination(UUID id) implements CustomPacketPayload {
        static final Type<Destination> TYPE=StationPlatform.type("recall_destination");
        public Type<Destination> type(){return TYPE;}
    }
    record Pads(List<Pad> choices,String selected) implements CustomPacketPayload {
        static final Type<Pads> TYPE=StationPlatform.type("recall_pads");
        public Type<Pads> type(){return TYPE;}
    }
    static Pads pads=new Pads(List.of(),"");
    static void choose(UUID id){NativeAbility.send(new Destination(id));}
    private static List<CpuEntity> destinations(ServerPlayer p,CpuEntity cpu){
        var network=AdvancedNetwork.forCpu(cpu);
        if(network==null)return List.of();
        return network.recallPads(p.getUUID()).stream().filter(pad->pad.getLevel()==cpu.getLevel())
                .sorted(Comparator.comparing(CpuEntity::deviceId)).limit(256).toList();
    }
    private static void preferences(ServerPlayer p,Destination request){
        try(var access=AccessPolicy.interaction(p)){
            var item=Watches.equipped(p);
            var cpu=item.isEmpty()?null:link(p,item).cpu;
            var choices=new ArrayList<Pad>();
            if(cpu!=null){
                var network=AdvancedNetwork.forCpu(cpu);
                for(var pad:destinations(p,cpu)){
                    String name=network.deviceName(pad,p.getUUID());
                    choices.add(new Pad(pad.deviceId(),name.substring(0,Math.min(96,name.length()))));
                    if(pad.deviceId().equals(request.id))item.set(Watches.PAD.get(),request.id.toString());
                }
            }
            PacketDistributor.sendToPlayer(p,new Pads(choices,item.getOrDefault(Watches.PAD.get(),"")));
        }
    }
    record Use(int slot,int serial,Ability expected) implements CustomPacketPayload {
        static final Type<Use> TYPE=StationPlatform.type("watch_use");
        public Type<Use> type(){return TYPE;}
    }
    record Slot(Ability ability,String status,int ticks,boolean active){}
    record State(boolean worn,List<Slot> slots) implements CustomPacketPayload {
        static final Type<State> TYPE=StationPlatform.type("watch_abilities");
        public Type<State> type(){return TYPE;}
        void write(RegistryFriendlyByteBuf b){
            b.writeBoolean(worn);
            for(var s:slots){
                b.writeBoolean(s.ability!=null);
                if(s.ability!=null)b.writeEnum(s.ability);
                b.writeUtf(s.status,32);b.writeVarInt(s.ticks);b.writeBoolean(s.active);
            }
        }
        static State read(RegistryFriendlyByteBuf b){
            if(!b.readBoolean())return EMPTY;
            List<Slot> slots=new ArrayList<>(3);
            for(int i=0;i<3;i++)slots.add(new Slot(b.readBoolean()?b.readEnum(Ability.class):null,b.readUtf(32),b.readVarInt(),b.readBoolean()));
            return new State(true,slots);
        }
    }
    private static final State EMPTY=new State(false,List.of());
    private static State view=EMPTY;
    private static int serial;
    static void clear(){view=EMPTY;serial=0;}
    static boolean worn(){return view.worn;}
    static Ability slot(int i){return worn()?view.slots.get(i).ability:null;}
    static int remaining(int i){return worn()?view.slots.get(i).ticks:0;}
    static boolean active(int i){return worn() && view.slots.get(i).active;}
    static String status(int i){return worn()?view.slots.get(i).status:"Empty";}
    static void activate(int i){
        if(slot(i)!=null)NativeAbility.send(new Use(i,++serial,slot(i)));
    }
    static Vec3 preview(Player p,Ability a){
        if(p==null)return null;
        var hit=AbilityAim.aim(p,a);
        return hit==null?null:hit.point();
    }

    private record Running(int slot,ItemStack watch,long end,int started,CpuEntity cpu){}
    private static final class Session {
        final EnumMap<Ability,Running> running=new EnumMap<>(Ability.class);
        int last,attempt=-20;
        State sent=EMPTY;
    }
    private static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    /** Live server sessions only. Combine wearers by ability without exposing player identities. */
    public static Map<Ability,Integer> activeCounts(CpuEntity cpu){
        var counts=new EnumMap<Ability,Integer>(Ability.class);
        for(var session:sessions.values())session.running.forEach((ability,run)->{
            if(run.cpu==cpu)counts.merge(ability,1,Integer::sum);
        });
        return counts;
    }
    static boolean reaching(ServerPlayer p){
        var s=sessions.get(p);
        return s!=null && s.running.containsKey(EXTENDED_REACH);
    }
    /** Retain the normal menu radius unless a powered reach augment is in use. */
    public static boolean menuRange(Player player,BlockPos pos){
        if(player.distanceToSqr(pos.getCenter())<=64)return true;
        if(!(player instanceof ServerPlayer p) || !reaching(p) || !p.level().hasChunkAt(pos))return false;
        var hit=p.pick(p.blockInteractionRange(),1,false);
        return hit instanceof net.minecraft.world.phys.BlockHitResult block
                && hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK && pos.equals(block.getBlockPos());
    }
    static void install(IEventBus bus){
        Lockdown.install(bus);
        bus.addListener((RegisterPayloadHandlersEvent e)->{
            var registrar=e.registrar("2");
            registrar.playToServer(Destination.TYPE,StreamCodec.of((b,msg)->b.writeUUID(msg.id),b->new Destination(b.readUUID())),
                    (msg,c)->{if(c.player() instanceof ServerPlayer p)preferences(p,msg);});
            registrar.playToClient(Pads.TYPE,StreamCodec.of((b,msg)->{
                b.writeUtf(msg.selected,36);b.writeVarInt(msg.choices.size());
                for(var pad:msg.choices){b.writeUUID(pad.id);b.writeUtf(pad.name,96);}
            },b->{
                String selected=b.readUtf(36);
                int count=b.readVarInt();
                if(count<0 || count>256)throw new IllegalArgumentException("Recall Pad count");
                var list=new ArrayList<Pad>();
                for(int i=0;i<count;i++)list.add(new Pad(b.readUUID(),b.readUtf(96)));
                return new Pads(list,selected);
            }),(msg,c)->pads=msg);
            registrar.playToClient(State.TYPE,StreamCodec.of((b,msg)->msg.write(b),State::read),(msg,c)->view=msg);
            registrar.playToServer(Use.TYPE,StreamCodec.of((b,msg)->{
                b.writeByte(msg.slot);b.writeVarInt(msg.serial);b.writeEnum(msg.expected);
            },b->new Use(b.readByte(),b.readVarInt(),b.readEnum(Ability.class))),
                    (msg,c)->{if(c.player() instanceof ServerPlayer p)use(p,msg);});
        });
        var events=NeoForge.EVENT_BUS;
        events.addListener((PlayerTickEvent.Post e)->{if(e.getEntity() instanceof ServerPlayer p)tick(p);});
        events.addListener((PlayerEvent.PlayerLoggedOutEvent e)->cleanup(e.getEntity()));
        events.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p){
                if(sessions.containsKey(p))PacketDistributor.sendToPlayer(p,EMPTY);
                cleanup(p);
            }
        });
    }
    private static void cleanup(Player player){
        if(player instanceof ServerPlayer p){
            var s=sessions.remove(p);
            if(s!=null)for(var a:s.running.keySet())modifiers(p,a,false);
        }
    }
    private static long now(ServerPlayer p){return ((ServerLevel)p.level()).getServer().overworld().getGameTime();}
    private static String key(Ability a){return "mainframe_watch_"+a.id();}
    private static int cooldown(ServerPlayer p,Ability a){
        return (int)Math.clamp(NativeAbility.time(p,key(a))-now(p),0L,1728000L);
    }
    private record Link(CpuEntity cpu,String failure){
        Link(String failure){this(null,failure);}
        String check(Ability a,int energy,boolean buy){
            if(!a.allowed())return "Disabled";
            if(failure!=null)return failure;
            return switch(PowerSystem.burst(cpu,a.minimumMips(),a.workload(),energy,buy)){
                case OFFLINE->"Offline";
                case RATING->"Low MIPS";
                case CPU->"CPU busy";
                case POWER->"No power";
                case READY->"Ready";
            };
        }
    }
    private static Link link(ServerPlayer p,ItemStack item){
        if(Watches.battery(item)<=0)return new Link("Battery empty");
        var cpu=WirelessPairing.paired(p,item);
        if(cpu==null)return new Link(WirelessPairing.bound(item)?"Offline":"Unpaired");
        var net=AdvancedNetwork.forCpu(cpu);
        if(net==null || cpu.advanced()!=null || cpu.formation()==null)return new Link("Offline");
        if(!AccessPolicy.canUse(cpu.ownerId(),p.getUUID()) || !CpuLifecycle.structureAllowed(cpu,p.getUUID()))return new Link("No access");
        return switch(net.wirelessSignal(p)){
            case CONNECTED->new Link(cpu,null);
            case DENIED->new Link("No access");
            case OFFLINE->new Link("Offline");
            case OUT_OF_RANGE->new Link("Out of range");
        };
    }
    private static void send(ServerPlayer p,Session s,ItemStack watch,Link link){
        List<Slot> slots=new ArrayList<>(3);
        for(int i=0;i<3;i++){
            Ability a=Augments.at(watch,i);
            if(a==null){slots.add(new Slot(null,"Empty",0,false));continue;}
            var run=s.running.get(a);
            int left=run!=null?(int)Math.max(0,run.end-now(p)):cooldown(p,a);
            String state=run!=null?"Active":left>0?"Cooling down":link.check(a,a.energy(),false);
            slots.add(new Slot(a,state,left,run!=null));
        }
        var state=new State(true,slots);
        if(!state.equals(s.sent)){
            PacketDistributor.sendToPlayer(p,state);
            s.sent=state;
        }
    }
    private static void tick(ServerPlayer p){
        var s=sessions.get(p);
        if(s==null && p.tickCount%5!=0)return;
        var watch=Watches.equipped(p);
        if(watch.isEmpty()){
            if(s!=null){
                if(s.sent.worn)PacketDistributor.sendToPlayer(p,EMPTY);
                for(var a:s.running.keySet())modifiers(p,a,false);
                s.running.clear();s.sent=EMPTY;
            }
            return;
        }
        if(s==null){s=new Session();sessions.put(p,s);}
        if(s.running.isEmpty() && p.tickCount%5!=0 && s.sent.worn)return;
        if(s.running.isEmpty() && !watch.has(Augments.CONTENTS.get())){
            send(p,s,watch,new Link("Empty"));return;
        }
        try(var access=AccessPolicy.interaction(p)){
            var connection=link(p,watch);
            boolean changed=false;
            for(var a:List.of(TEMPORAL_ACCELERATION,EXTENDED_REACH)){
                var run=s.running.get(a);
                if(run==null || run.started==p.level().getServer().getTickCount())continue;
                boolean ended=run.end>0 && now(p)>=run.end;
                String state=ended || run.watch!=watch || Augments.at(watch,run.slot)!=a?"Ended":connection.check(a,a.energy(),true);
                if(!state.equals("Ready")){
                    stop(p,s,a);
                    if(!state.equals("Ended"))fail(p,state);
                    changed=true;
                }else if(a==TEMPORAL_ACCELERATION && p.tickCount%3==0)
                    WatchEffects.emit(p,a,p.position(),p.position(),4);
            }
            if(changed || p.tickCount%5==0 || !s.sent.worn)send(p,s,watch,connection);
        }
    }
    private static void use(ServerPlayer p,Use msg){
        if(msg.slot<0 || msg.slot>=3 || p.isSleeping())return;
        var s=sessions.get(p);
        if(s==null || msg.serial<=s.last)return;
        s.last=msg.serial;
        var item=Watches.equipped(p);
        var a=msg.expected;
        if(item.isEmpty() || Augments.at(item,msg.slot)!=a)return;
        if(a==EXTENDED_REACH && s.running.containsKey(a)){
            stop(p,s,a);s.sent=EMPTY;s.attempt=p.tickCount;return;
        }
        if(p.tickCount-s.attempt<3)return;
        s.attempt=p.tickCount;
        if(s.running.containsKey(a) || cooldown(p,a)>0){fail(p,"Cooling down");return;}
        try(var access=AccessPolicy.interaction(p)){
            var link=link(p,item);
            String result=perform(p,s,msg,item,link,-1);
            if(result!=null)fail(p,result);
            send(p,s,item,link);
        }
    }
    static WatchReading.Diagnostics diagnostics(ServerPlayer p,ItemStack item,long stored,CpuEntity cpu){
        // WatchLink just validated pairing, structure and wireless signal in this inspection.
        var session=sessions.get(p);
        var connection=Watches.battery(item)<=0?new Link("Battery empty"):
                cpu.advanced()!=null || cpu.formation()==null?new Link("Offline"):
                !AccessPolicy.canUse(cpu.ownerId(),p.getUUID())?new Link("No access"):new Link(cpu,null);
        int[] checks=new int[3];
        for(int i=0;i<3;i++){
            var ability=Augments.at(item,i);
            if(ability==null)continue;
            // This tick's reservation has already been paid. Buying it twice would report a false deficit.
            if(session!=null && session.running.containsKey(ability)){
                checks[i]=ability.energy()<<4;
                continue;
            }
            if(cooldown(p,ability)>0)continue;
            var reason=WatchReading.Check.of(perform(p,session,new Use(i,0,ability),item,connection,stored));
            int amount=switch(reason){
                case RATING -> ability.minimumMips();
                case BUSY -> ability.workload();
                default -> 0;
            };
            checks[i]=reason.ordinal() | (amount<<4);
        }
        return new WatchReading.Diagnostics(checks[0],checks[1],checks[2]);
    }

    // A non-negative reserve selects the read-only wrist check. Never post gameplay events in a preview.
    private static String perform(ServerPlayer p,Session s,Use msg,ItemStack item,Link link,long reserve){
        boolean preview=reserve>=0;
        var a=msg.expected;
        int cost=a.energy();
        if(a==RECOVERY && p.getHealth()>=p.getMaxHealth())return "Full health";
        String ready=link.check(a,cost,false);
        if(!ready.equals("Ready"))return preview && ready.equals("No power") && reserve<cost?"Low energy":ready;
        var world=(ServerLevel)p.level();
        var dest=world;
        Vec3 from=p.position(),to=from;
        AbilityAim.Hit aim=null;
        if(a==BLINK || a==DISCHARGE){
            aim=AbilityAim.aim(p,a);
            if(aim==null)return a==BLINK?"No safe landing":"No target";
            to=aim.point();
            if(a==BLINK)cost+=(int)Math.ceil(from.distanceTo(to))*a.perBlock();
            else{
                var target=aim.target();
                if(target.isAlliedTo(p) || !AccessPolicy.allowed(world,target.blockPosition(),p.getUUID())
                        || target instanceof Player other && (!Ability.pvp.get() || !NativeAbility.pvp(world) || !p.canHarmPlayer(other))
                        || !preview && NeoForge.EVENT_BUS.post(new AttackEntityEvent(p,target)).isCanceled())return "No access";
            }
        }
        if(a==RECALL){
            dest=(ServerLevel)link.cpu.getLevel();
            if(dest!=world && (!Ability.dimensions.get() || !link.cpu.formation().quantumCommunications()))return "Out of range";
            if(!Ability.combat.get() && (p.getLastHurtByMob()!=null && p.tickCount-p.getLastHurtByMobTimestamp()<200
                    || p.getLastHurtMob()!=null && p.tickCount-p.getLastHurtMobTimestamp()<200))return "In combat";
            var pads=destinations(p,link.cpu);
            String preference=item.getOrDefault(Watches.PAD.get(),"");
            var chosen=pads.size()==1 || preference.isEmpty()?pads.stream().findFirst()
                    :pads.stream().filter(pad->pad.deviceId().toString().equals(preference)).findFirst();
            to=AbilityAim.recall(p,dest,link.cpu,chosen.orElse(null));
            if(to==null)return "No safe landing";
        }
        if(a==BLINK || a==RECALL){
            if(!preview && !NativeAbility.permitted(p,dest,to) || !AbilityAim.safe(p,dest,to))return "No safe landing";
        }
        if(Watches.equipped(p)!=item || Augments.at(item,msg.slot)!=a)return "No access";
        if(preview){
            var result=link.check(a,cost,false);
            return result.equals("No power") && reserve<cost?"Low energy":result;
        }
        String admitted=link.check(a,cost,true);
        if(!admitted.equals("Ready"))return admitted;
        switch(a){
            case BLINK,RECALL->{
                if(dest!=world)WatchEffects.emit(p,a,from,from,2);
                if(!NativeAbility.move(p,dest,to))return "No safe landing";
                p.setDeltaMovement(Vec3.ZERO);
                p.resetFallDistance();
            }
            case DISCHARGE->{
                var source=p.damageSources().source(ResourceKey.create(Registries.DAMAGE_TYPE,NativeAbility.id("discharge")),p);
                if(NativeAbility.hurt(world,aim.target(),source,Ability.damage.get().floatValue()))
                    Lockdown.apply(p,aim.target());
            }
            case RECOVERY->p.heal(Ability.health.get().floatValue());
            case TEMPORAL_ACCELERATION,EXTENDED_REACH->{
                s.running.put(a,new Running(msg.slot,item,a==EXTENDED_REACH?0:now(p)+20L*a.duration(),p.level().getServer().getTickCount(),link.cpu));
                modifiers(p,a,true);
            }
        }
        NativeAbility.data(p).putLong(key(a),now(p)+a.cooldown()*20L);
        WatchEffects.emit(p,a,from,to,dest==world?0:3);
        sound(p,switch(a){
            case BLINK->SoundEvents.ENDERMAN_TELEPORT;
            case RECALL->SoundEvents.RESPAWN_ANCHOR_DEPLETE.value();
            case RECOVERY->SoundEvents.BEACON_ACTIVATE;
            case DISCHARGE->SoundEvents.LIGHTNING_BOLT_IMPACT;
            case TEMPORAL_ACCELERATION->SoundEvents.CONDUIT_ACTIVATE;
            case EXTENDED_REACH->SoundEvents.AMETHYST_BLOCK_CHIME;
        },1.35f);
        return null;
    }
    private static void sound(ServerPlayer p,SoundEvent event,float pitch){
        p.level().playSound(null,p.getX(),p.getY(),p.getZ(),event,SoundSource.PLAYERS,.38f,pitch);
    }
    private static void fail(ServerPlayer p,String state){
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                SoundEvents.NOTE_BLOCK_HAT,SoundSource.PLAYERS,p.getX(),p.getY(),p.getZ(),.18f,.7f,0));
        PlayerFeedback.actionBar(p,"mainframe.watch.failure."+state.toLowerCase(Locale.ROOT).replace(' ','_'));
    }
    private static void stop(ServerPlayer p,Session s,Ability a){
        var run=s.running.remove(a);
        modifiers(p,a,false);
        WatchEffects.emit(p,a,p.position(),p.position(),1);
        sound(p,a==EXTENDED_REACH?SoundEvents.AMETHYST_BLOCK_CHIME:SoundEvents.CONDUIT_DEACTIVATE,.85f);
    }
    private static void modifiers(ServerPlayer p,Ability a,boolean enable){
        if(a==EXTENDED_REACH)apply(p,Attributes.BLOCK_INTERACTION_RANGE,"reach",enable,a.range(),true);
        if(a==TEMPORAL_ACCELERATION){
            apply(p,Attributes.MOVEMENT_SPEED,"movement",enable,Ability.movement.get(),false);
            apply(p,Attributes.ATTACK_SPEED,"attack",enable,Ability.attack.get(),false);
            apply(p,Attributes.BLOCK_BREAK_SPEED,"mining",enable,Ability.mining.get(),false);
        }
    }
    private static void apply(ServerPlayer p,Holder<Attribute> attr,String name,boolean enable,double amount,boolean total){
        var instance=p.getAttribute(attr);
        if(instance==null)return;
        var id=NativeAbility.id("framebit/"+name);
        instance.removeModifier(id);
        if(!enable)return;
        double bonus=total?amount-instance.getValue():amount;
        if(bonus>0)instance.addTransientModifier(new AttributeModifier(id,bonus,total?
                AttributeModifier.Operation.ADD_VALUE:AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
}
