package net.sprocketgames.mainframe.watch;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.terminal.StationPlatform;

public final class WatchService {
    private WatchService(){}
    record Inspect(boolean raised) implements CustomPacketPayload {
        static final Type<Inspect> TYPE=StationPlatform.type("watch_inspect");
        public Type<Inspect> type(){return TYPE;}
    }
    record Pose(int entity,boolean worn,boolean powered,boolean raised) implements CustomPacketPayload {
        static final Type<Pose> TYPE=StationPlatform.type("watch_pose");
        public Type<Pose> type(){return TYPE;}
    }
    record Display(int charge,boolean boot,WatchReading data) implements CustomPacketPayload {
        static final Type<Display> TYPE=StationPlatform.type("watch_display");
        public Type<Display> type(){return TYPE;}
        void write(RegistryFriendlyByteBuf b){
            b.writeVarInt(charge);b.writeBoolean(boot);
            b.writeUtf(data.status(),24);b.writeUtf(data.name().substring(0,Math.min(128,data.name().length())),128);
            b.writeVarInt(data.rating());b.writeVarInt(data.free());
            b.writeVarLong(data.stored());b.writeVarLong(data.capacity());b.writeVarInt(data.deliverable());
            b.writeBoolean(data.throttled());b.writeByte(data.signal());
            var checks=data.diagnostics();
            b.writeVarInt(checks.first());b.writeVarInt(checks.second());b.writeVarInt(checks.third());
        }
        static Display read(RegistryFriendlyByteBuf b){
            return new Display(b.readVarInt(),b.readBoolean(),new WatchReading(b.readUtf(24),b.readUtf(128),
                    b.readVarInt(),b.readVarInt(),b.readVarLong(),b.readVarLong(),b.readVarInt(),
                    b.readBoolean(),b.readUnsignedByte(),new WatchReading.Diagnostics(b.readVarInt(),b.readVarInt(),b.readVarInt())));
        }
    }
    private static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    private static final class Session {
        Pose last;
        int until,nextSample,drain;
        Display lastDisplay;
    }
    public static void install(IEventBus bus){
        Watches.install(bus);
        Abilities.install(bus);
        WatchEffects.install(bus);
        net.sprocketgames.mainframe.terminal.PairingMenu.install(bus);
        bus.addListener((RegisterPayloadHandlersEvent e)->{
            var r=e.registrar("1");
            r.playToServer(Inspect.TYPE,StreamCodec.of((b,p)->b.writeBoolean(p.raised),b->new Inspect(b.readBoolean())),
                    (msg,ctx)->{
                        if(ctx.player() instanceof ServerPlayer player){
                            var s=sessions.get(player);
                            if(s!=null){
                                if(!msg.raised || s.until<=player.tickCount)s.lastDisplay=null;
                                s.until=msg.raised?player.tickCount+70:0;
                            }
                        }
                    });
            r.playToClient(Pose.TYPE,StreamCodec.of((b,p)->{
                b.writeVarInt(p.entity);b.writeBoolean(p.worn);b.writeBoolean(p.powered);b.writeBoolean(p.raised);
            },b->new Pose(b.readVarInt(),b.readBoolean(),b.readBoolean(),b.readBoolean())),(p,c)->WatchClient.pose(p));
            r.playToClient(Display.TYPE,StreamCodec.of((b,p)->p.write(b),Display::read),(p,c)->WatchClient.display(p));
        });
        var events=NeoForge.EVENT_BUS;
        events.addListener((PlayerTickEvent.Post e)->{if(e.getEntity() instanceof ServerPlayer p)tick(p);});
        events.addListener((PlayerEvent.StartTracking e)->{
            if(e.getEntity() instanceof ServerPlayer viewer && e.getTarget() instanceof ServerPlayer target){
                var s=sessions.get(target);
                if(s!=null && s.last!=null)PacketDistributor.sendToPlayer(viewer,s.last);
            }
        });
        events.addListener((PlayerEvent.PlayerLoggedOutEvent e)->sessions.remove(e.getEntity()));
        events.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->sessions.remove(e.getEntity()));
    }
    private static void tick(ServerPlayer player){
        var s=sessions.get(player);
        if(s==null && player.tickCount%4!=0)return;
        ItemStack item=Watches.equipped(player);
        if(item.isEmpty()){
            if(s!=null){
                sessions.remove(player);
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,new Pose(player.getId(),false,false,false));
            }
            return;
        }
        if(s==null){s=new Session();sessions.put(player,s);}
        int tick=player.tickCount;
        if(player.isUsingItem() || player.isSleeping())s.until=0;
        boolean raised=s.until>tick;
        if(Watches.battery(item)>0 && (s.drain+=raised?4:1)>=100){
            s.drain-=100;
            Watches.consume(item,1);
        }
        int charge=Watches.battery(item);
        var pose=new Pose(player.getId(),true,charge>0,raised);
        if(!pose.equals(s.last)){
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,pose);
            s.last=pose;
        }
        if(!raised || tick<s.nextSample)return;
        s.nextSample=tick+10;
        boolean boot=charge>0 && StationPlatform.text(item,"mf_watch_started").isEmpty();
        if(boot)CustomData.update(DataComponents.CUSTOM_DATA,item,tag->tag.putString("mf_watch_started","1"));
        var data=charge>0?WatchLink.read(player,item):WatchReading.offline("empty");
        var display=new Display(charge,boot,data);
        if(!display.equals(s.lastDisplay)){
            PacketDistributor.sendToPlayer(player,display);
            s.lastDisplay=display;
        }
    }
}
