package net.sprocketgames.mainframe.wear;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.manufacturing.Orders;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.terminal.StationRoom;

/** The player's pin is a reference, never a cached inventory or an access grant. */
public final class OrderPins {
    private static final String KEY="mf_field_order";
    static final String APP="machine_diagnostics";
    private record Pin(String dimension,long pos,long terminal,UUID computer,String order,String machine){}
    record Input(String item,long count,String from,boolean transfer){}
    record Stop(String name,String dimension,long pos,String status,boolean located,List<Input> needs,int more){}
    record Panel(String product,int quantity,int percent,String status,List<Stop> stops,int more){}
    private static final Panel OFFLINE=new Panel("",0,0,"disconnected",List.of(),0);

    private final Orders.Session session=new Orders.Session();
    private Pin target;
    private Panel last;
    private int refresh;
    private String saved;

    private static Pin read(String data){
        if(data.isEmpty() || data.length()>2048)return null;
        try{
            var pin=FieldNotes.JSON.fromJson(data,Pin.class);
            if(pin==null || pin.dimension==null || pin.computer==null || pin.order==null || pin.machine==null)return null;
            return pin;
        }
        catch(com.google.gson.JsonParseException ex){return null;}
    }

    public static boolean pinned(ServerPlayer player,CpuEntity cpu,String order){
        var pin=read(NativeVisor.data(player.getPersistentData(),KEY));
        return pin!=null && cpu.computerId().equals(pin.computer) && order.equals(pin.order);
    }

    static void clear(ServerPlayer player){
        player.getPersistentData().remove(KEY);
    }

    public static String pin(ServerPlayer player,CpuEntity cpu,String order,String machine){
        if(machine.isEmpty() && pinned(player,cpu,order)){
            clear(player);
            return "";
        }
        if(!Visors.active(player,APP) || !(cpu.getLevel() instanceof ServerLevel level))return "unavailable";
        try(var scope=AccessPolicy.inspection(player)){
            var terminal=StationRoom.visorTerminal(player,cpu);
            if(!accessible(player,cpu,terminal))return "unavailable";
            var detail=Orders.active(cpu,player,order);
            if(detail==null || !machine.isEmpty() && detail.jobs().stream().noneMatch(job->
                    machine.equals(job.machine()) && !job.dimension().isEmpty() && !job.status().equals("disconnected")))return "unavailable";
            var target=new Pin(StationPlatform.dimension(level),cpu.getBlockPos().asLong(),terminal.asLong(),
                    cpu.computerId(),order,machine);
            player.getPersistentData().putString(KEY,FieldNotes.JSON.toJson(target));
            return "";
        }
    }

    private static boolean accessible(ServerPlayer player,CpuEntity cpu,BlockPos terminal){
        var network=AdvancedNetwork.forViewer(cpu,player.getUUID());
        if(network==null || !network.orderAccess(player.getUUID()))return false;
        if(cpu.getLevel()==player.level()){
            ServerLevel level=(ServerLevel)player.level();
            if(player.distanceToSqr(cpu.getBlockPos().getCenter())<=64)return true;
            if(player.distanceToSqr(terminal.getCenter())<=64 && LoadedWorld.loaded(level,terminal)
                    && AdvancedNetwork.atTerminal(level,terminal,player.getUUID())==network)return true;
        }
        return network.nearManufacturingMachine(player) || StationRoom.visorRemote(player,cpu);
    }

    void update(ServerPlayer player,FieldNotes.View view){
        String data=NativeVisor.data(player.getPersistentData(),KEY);
        if(!data.equals(saved)){
            saved=data;
            target=read(data);
        }
        Panel panel=null;
        if(target!=null && view.apps().contains(APP)){
            if(view.running().contains(APP) && !view.hidden().contains(APP) && !view.off().contains("pinned_order")){
                try(var scope=AccessPolicy.inspection(player)){
                    panel=resolve(player);
                }
            }else panel=OFFLINE;
        }
        if(Objects.equals(panel,last)){
            if(panel!=null && player.tickCount>=refresh){
                WearPacket.send(player,"order_alive","");
                refresh=player.tickCount+40;
            }
            return;
        }
        String encoded=panel==null?"":FieldNotes.JSON.toJson(panel);
        if(encoded.length()>35000)encoded=FieldNotes.JSON.toJson(OFFLINE);
        WearPacket.send(player,"order",encoded);
        last=panel;
        refresh=player.tickCount+40;
    }

    private Panel resolve(ServerPlayer player){
        for(var world:((ServerLevel)player.level()).getServer().getAllLevels()){
            if(!StationPlatform.dimension(world).equals(target.dimension))continue;
            if(!(LoadedWorld.blockEntity(world,BlockPos.of(target.pos)) instanceof CpuEntity cpu)
                    || !cpu.computerId().equals(target.computer)
                    || !accessible(player,cpu,BlockPos.of(target.terminal)))return OFFLINE;
            if(Orders.finished(cpu,target.order)){
                clear(player);
                return null;
            }
            var detail=Orders.active(cpu,player,target.order,session);
            if(detail==null)return OFFLINE;
            var hit=player.pick(player.blockInteractionRange(),1,false);
            BlockPos focus=hit instanceof BlockHitResult block && hit.getType()==HitResult.Type.BLOCK?block.getBlockPos():null;
            return summarise(detail,target.machine,StationPlatform.dimension((ServerLevel)player.level()),focus);
        }
        return OFFLINE;
    }

    private record Ingredient(String item,String source,String from){}
    private static int severity(String status){
        return switch(status){
            case "processing","ready","available","complete" -> 0;
            case "queued","awaiting_components" -> 1;
            case "awaiting_materials","awaiting_transfer" -> 2;
            default -> 3;
        };
    }

    // The HUD receives only a small destination list. Inspecting a machine brings it to the front.
    static Panel summarise(Orders.Detail detail,String located,String dimension,BlockPos focus){
        var groups=new LinkedHashMap<String,List<Orders.Job>>();
        var priorities=new HashMap<String,Integer>();
        for(var job:detail.jobs()){
            String id=job.machine();
            boolean selected=!located.isEmpty() && located.equals(id);
            boolean looking=focus!=null && dimension.equals(job.dimension()) && job.pos()==focus.asLong();
            if(job.status().equals("complete") && !selected && !looking)continue;
            groups.computeIfAbsent(id,k->new ArrayList<>()).add(job);
            priorities.merge(id,looking?5:selected?4:severity(job.status()),Math::max);
        }
        var ids=groups.keySet().stream().sorted(Comparator.comparingInt(id->-priorities.get(id))).limit(5).toList();
        List<Stop> stops=new ArrayList<>();
        for(var id:ids){
            var jobs=groups.get(id);
            var machine=jobs.stream().max(Comparator.comparingInt(job->severity(job.status()))).orElseThrow();
            if(machine.dimension().isEmpty()){
                stops.add(new Stop("","",0,"disconnected",false,List.of(),0));
                continue;
            }
            var inputs=new LinkedHashMap<Ingredient,Long>();
            for(var job:jobs)for(var need:job.needs()){
                var key=new Ingredient(need.item(),need.source(),need.from());
                inputs.merge(key,(long)need.required(),Long::sum);
            }
            var needs=inputs.entrySet().stream().limit(6).map(e->
                    new Input(e.getKey().item,e.getValue(),e.getKey().from,!e.getKey().source.isEmpty())).toList();
            stops.add(new Stop(machine.name(),machine.dimension(),machine.pos(),machine.status(),
                    !located.isEmpty() && located.equals(id),needs,inputs.size()-needs.size()));
        }
        return new Panel(detail.item(),detail.quantity(),detail.percent(),detail.status(),stops,groups.size()-stops.size());
    }
}
