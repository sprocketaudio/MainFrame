package net.sprocketgames.mainframe.manufacturing;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.sprocketgames.mainframe.hardware.MaterialResearch;
import net.sprocketgames.mainframe.hardware.MaterialRouteView;

public final class MaterialRouteSync {
    private static final int BATCH = 16;
    private static final Gson JSON = new Gson();
    private static final HashMap<UUID,MaterialResearch.ViewStamp> sent = new HashMap<>();
    private static MaterialRouteView visible = MaterialRouteView.EMPTY;
    private static List<MaterialRouteView.Family> families;
    private static List<MaterialRouteView.Route> routes;
    private static List<net.sprocketgames.mainframe.hardware.BiologicalCatalogue.Display> biology;
    private static Consumer<MaterialRouteView> listener = view -> {};

    private MaterialRouteSync(){}

    static void install(){
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementEarnEvent event)->{
            if(event.getEntity() instanceof ServerPlayer player)
                MaterialResearch.advancement(player,event.getAdvancement().id().toString(),true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post event) -> {
            if(event.getEntity() instanceof ServerPlayer player && (player.tickCount + player.getId()) % 20 == 0)
                send(player);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event)->{
            if(event.getEntity() instanceof ServerPlayer player){
                net.sprocketgames.mainframe.hardware.MainframeMilestones.deliverPending(player);
                net.sprocketgames.mainframe.hardware.ProductionTracking.deliverPending(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {sent.remove(event.getEntity().getUUID());ProductionCatalogue.forget(event.getEntity().getUUID());});
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent event) -> {sent.clear();ProductionCatalogue.reset();});
    }

    public static void resend(ServerPlayer player){
        sent.remove(player.getUUID());
        ProductionCatalogue.forget(player.getUUID());
        send(player);
    }

    private static void send(ServerPlayer player){
        var world = player.level().getServer().overworld();
        var id = player.getUUID();
        var stamp = MaterialResearch.viewStamp(world,id);
        var previous=sent.put(id,stamp);
        if(stamp.equals(previous))return;
        if(previous==null || previous.catalogue()!=stamp.catalogue() || !previous.scope().equals(stamp.scope()))
            MaterialResearch.reconcileInventory(player);
        MaterialResearch.reconcileCompletion(world,id);
        MaterialResearch.reconcileAdvancements(player);
        sent.put(id,MaterialResearch.viewStamp(world,id));
        var view = MaterialRouteView.read(world,id);
        ProductionCatalogue.sync(player,world);
        for(int index=0; index<view.families().size(); index+=BATCH){
            int end = Math.min(index+BATCH,view.families().size());
            send(player,index==0,false,new MaterialRouteView(view.families().subList(index,end),List.of()));
        }
        for(int index=0;index<view.biology().size();){
            int end=Math.min(index+BATCH,view.biology().size());
            String json;
            while(true){
                json=JSON.toJson(new MaterialRouteView(List.of(),List.of(),view.biology().subList(index,end)));
                if(json.length()<=32767 || end==index+1)break;
                end--;
            }
            PacketDistributor.sendToPlayer(player,new Page(index==0 && view.families().isEmpty(),false,json));
            index=end;
        }
        for(int index=0;;){
            int end=Math.min(index+BATCH,view.routes().size());
            String json=routePage(view,index,end);
            while(json.length()>32767 && end>index+1)json=routePage(view,index,--end);
            PacketDistributor.sendToPlayer(player,new Page(index==0 && view.families().isEmpty() && view.biology().isEmpty(),
                    end==view.routes().size(),json));
            if(end==view.routes().size())break;
            index=end;
        }
    }

    private static String routePage(MaterialRouteView view,int start,int end){
        return JSON.toJson(new MaterialRouteView(List.of(),view.routes().subList(start,end)));
    }

    private static void send(ServerPlayer player,boolean first,boolean last,MaterialRouteView view){
        PacketDistributor.sendToPlayer(player,new Page(first,last,JSON.toJson(view)));
    }

    public static MaterialRouteView view(){return visible;}

    public static void listen(Consumer<MaterialRouteView> next){
        listener = next;
        listener.accept(visible);
    }

    static void clearClient(){
        biology=null;
        families = null;
        routes = null;
        visible = MaterialRouteView.EMPTY;
        listener.accept(visible);
    }

    static void receive(Page page){
        if(page.first){
            biology=new ArrayList<>();
            families = new ArrayList<>();
            routes = new ArrayList<>();
        }
        if(routes==null)return;
        try{
            var data = JSON.fromJson(page.json,MaterialRouteView.class);
            if(data==null || data.families().size()+data.routes().size()+data.biology().size()>BATCH
                    || biology.size()+data.biology().size()>8192
                    || families.size()+data.families().size()>8192 || routes.size()+data.routes().size()>8192){
                clearClient();
                return;
            }
            families.addAll(data.families());
            biology.addAll(data.biology());
            routes.addAll(data.routes());
            if(page.last){
                visible = new MaterialRouteView(List.copyOf(families),List.copyOf(routes),List.copyOf(biology));
                biology=null;
                families = null;
                routes = null;
                listener.accept(visible);
            }
        }catch(com.google.gson.JsonParseException | NullPointerException invalid){
            clearClient();
        }
    }


    record Page(boolean first,boolean last,String json) implements CustomPacketPayload {
        static final Type<Page> TYPE = NativeMachine.materialRouteType();
        static final StreamCodec<RegistryFriendlyByteBuf,Page> CODEC = StreamCodec.of((buf,page) -> {
            buf.writeBoolean(page.first);
            buf.writeBoolean(page.last);
            buf.writeUtf(page.json,32767);
        },buf -> new Page(buf.readBoolean(),buf.readBoolean(),buf.readUtf(32767)));
        @Override public Type<Page> type(){return TYPE;}
    }
}
