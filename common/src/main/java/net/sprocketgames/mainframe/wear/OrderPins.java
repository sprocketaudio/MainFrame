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

import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.terminal.StationRoom;

/** The player's pin is a reference, never a cached inventory or an access grant. */
public final class OrderPins {
    private static final String KEY="mf_field_order";
    private static final com.google.gson.Gson JSON=new com.google.gson.Gson();
    static final String APP="machine_diagnostics";
    static final Set<String> OPTIONS=Set.of("pinned_order","order_machines","order_right");
    record Pin(String dimension,long pos,UUID computer,String order,String machine){}
    record Input(String item,int count,int sourceStep){}
    record Job(int number,String name,String output,String status,List<Input> needs){}
    record Location(String name,long pos){}
    record Panel(String product,int quantity,int percent,List<Job> jobs,int total,
                 String dimension,List<Long> required,Location located,Display display){}
    private static final Panel OFFLINE=new Panel("",0,0,List.of(),0,"",List.of(),null,null);
    private final Orders.Session session=new Orders.Session();
    private Panel last;
    private int refresh;
    private String saved;
    private Pins pins=new Pins();
    record Summary(String id,String output,int quantity,String status,boolean selected){}
    record Display(int index,int count,String pinned,int quantity,String machine,int blockerIndex,boolean restricted){}

    static final class Pins {
        final List<Pin> items=new ArrayList<>();
        int selected;
        Pin current(){return items.isEmpty()?null:items.get(selected);}
        int index(String order){
            for(int i=0;i<items.size();i++)if(items.get(i).order.equals(order))return i;
            return -1;
        }
        void remove(int index){
            items.remove(index);
            if(index<selected)selected--;
            if(selected>=items.size())selected=0;
        }
        void cycle(int amount){
            if(!items.isEmpty())selected=Math.floorMod(selected+amount,items.size());
        }
        void put(Pin pin){
            int index=index(pin.order);
            if(index<0){index=items.size();items.add(pin);}
            else items.set(index,pin);
            selected=index;
        }
    }

    static Pins read(String data){
        var result=new Pins();
        if(data.isEmpty() || data.length()>131072)return result;
        try{
            var parsed=JSON.fromJson(data,Pins.class);
            if(parsed!=null && parsed.items.isEmpty()){
                var single=JSON.fromJson(data,Pin.class);
                if(single!=null && single.order!=null && single.computer!=null && single.dimension!=null && single.machine!=null)
                    result.put(single);
            }
            if(parsed!=null && parsed.items!=null){
                for(var pin:parsed.items){
                    if(pin!=null && pin.dimension!=null && pin.computer!=null && pin.order!=null && pin.machine!=null
                            && result.index(pin.order)<0)result.items.add(pin);
                }
                if(parsed.selected>=0 && parsed.selected<result.items.size())result.selected=parsed.selected;
            }
        }catch(com.google.gson.JsonParseException ignored){}
        return result;
    }

    private static Pins load(ServerPlayer player){
        return read(NativeVisor.data(player.getPersistentData(),KEY));
    }
    private static void save(ServerPlayer player,Pins pins){
        var selected=pins.current();
        StationRoom.syncOrderMarker(player,selected==null?"":selected.order,selected==null?"":selected.machine);
        if(pins.items.isEmpty())player.getPersistentData().remove(KEY);
        else player.getPersistentData().putString(KEY,JSON.toJson(pins));
    }

    public static boolean pinned(ServerPlayer player,CpuEntity cpu,String order){
        var pins=load(player);
        int index=pins.index(order);
        return index>=0 && cpu.computerId().equals(pins.items.get(index).computer);
    }

    static void change(ServerPlayer player,String action,String order){
        var pins=load(player);
        int index=pins.index(order);
        if(action.equals("next"))pins.cycle(1);
        else if(action.equals("previous"))pins.cycle(-1);
        else if(action.equals("select") && index>=0)pins.selected=index;
        else if(action.equals("unpin") && index>=0)pins.remove(index);
        else if(action.equals("unpin") && order.isEmpty() && pins.current()!=null)pins.remove(pins.selected);
        else return;
        save(player,pins);
    }

    public static String pin(ServerPlayer player,CpuEntity cpu,String order,String machine){
        var pins=load(player);
        int index=pins.index(order);
        if(machine.isEmpty() && index>=0){
            pins.remove(index);
            save(player,pins);
            return "";
        }
        if(Visors.battery(Visors.equipped(player))==0 || !(cpu.getLevel() instanceof ServerLevel level))return "unavailable";
        try(var scope=AccessPolicy.inspection(player)){
            var detail=Orders.active(cpu,player,order);
            if(detail==null || !machine.isEmpty() && detail.jobs().stream().noneMatch(job->
                    machine.equals(job.machine()) && !job.dimension().isEmpty() && !job.status().equals("disconnected")))return "unavailable";
            var target=new Pin(StationPlatform.dimension(level),cpu.getBlockPos().asLong(),cpu.computerId(),order,machine);
            pins.put(target);
            if(JSON.toJson(pins).length()>131072)return "unavailable";
            save(player,pins);
            return "";
        }
    }

    private static CpuEntity computer(ServerPlayer player,Pin pin){
        for(var world:((ServerLevel)player.level()).getServer().getAllLevels()){
            if(!StationPlatform.dimension(world).equals(pin.dimension))continue;
            if(LoadedWorld.blockEntity(world,BlockPos.of(pin.pos)) instanceof CpuEntity cpu
                    && cpu.computerId().equals(pin.computer))return cpu;
            break;
        }
        return null;
    }

    private static void prune(ServerPlayer player,Pins pins){
        int before=pins.items.size();
        for(int i=before-1;i>=0;i--){
            var pin=pins.items.get(i);
            var cpu=computer(player,pin);
            if(cpu!=null && Orders.finished(cpu,pin.order))pins.remove(i);
        }
        if(before!=pins.items.size())save(player,pins);
    }

    static void menu(ServerPlayer player){
        var pins=load(player);
        var summaries=new ArrayList<Summary>();
        try(var scope=AccessPolicy.inspection(player)){
            prune(player,pins);
            for(var pin:pins.items){
                var cpu=computer(player,pin);
                var detail=cpu==null?null:Orders.active(cpu,player,pin.order);
                summaries.add(detail==null?new Summary(pin.order,"",0,"unavailable",pin==pins.current()):
                        new Summary(pin.order,detail.item(),detail.quantity(),detail.status(),pin==pins.current()));
            }
        }
        String encoded=JSON.toJson(summaries);
        if(encoded.length()<=40000)WearPacket.send(player,"held_order",encoded);
    }

    void update(ServerPlayer player,FieldNotes.View view){
        String data=NativeVisor.data(player.getPersistentData(),KEY);
        if(!data.equals(saved)){
            saved=data;
            pins=read(data);
        }
        Panel panel=null;
        boolean outlines=!view.off().contains("order_machines");
        if(!pins.items.isEmpty()){
            try(var scope=AccessPolicy.inspection(player)){
                prune(player,pins);
                if(pins.current()!=null && view.battery()>0 && (outlines || !view.off().contains("pinned_order")))
                    panel=resolve(player,outlines);
            }
        }
        if(Objects.equals(panel,last)){
            if(panel!=null && player.tickCount>=refresh){
                WearPacket.send(player,"order_alive","");
                refresh=player.tickCount+40;
            }
            return;
        }
        String encoded=panel==null?"":JSON.toJson(panel);
        if(encoded.length()>35000)encoded=JSON.toJson(OFFLINE);
        WearPacket.send(player,"order",encoded);
        last=panel;
        refresh=player.tickCount+40;
    }

    private Panel resolve(ServerPlayer player,boolean outlines){
        var target=pins.current();
        var cpu=computer(player,target);
        var tracking=cpu==null?null:Orders.tracking(cpu,player,target.order,session);
        boolean selected=tracking!=null && tracking.displayed()==tracking.pinned();
        StationRoom.syncOrderMarker(player,selected?target.order:"",selected?target.machine:"");
        if(tracking==null)return OFFLINE;
        var pinned=tracking.pinned();
        var displayed=tracking.displayed();
        int blockerIndex=displayed==null || selected?0:pins.index(displayed.id())+1;
        var display=new Display(pins.selected+1,pins.items.size(),pinned.item(),pinned.quantity(),
                tracking.machine(),blockerIndex,tracking.restricted());
        if(displayed==null)return new Panel(pinned.item(),pinned.quantity(),pinned.percent(),List.of(),0,"",List.of(),null,display);
        String dimension=StationPlatform.dimension((ServerLevel)player.level());
        var hit=player.pick(player.blockInteractionRange(),1,false);
        BlockPos focus=hit instanceof BlockHitResult block && hit.getType()==HitResult.Type.BLOCK?block.getBlockPos():null;
        String location=displayed==pinned?target.machine:"";
        return summarise(displayed,location,dimension,focus,outlines,display);
    }
    static Panel summarise(Orders.Detail detail,String located,String dimension,BlockPos focus){
        return summarise(detail,located,dimension,focus,true,null);
    }

    private static Panel summarise(Orders.Detail detail,String located,String dimension,BlockPos focus,boolean outlines,Display display){
        // OrderPlan stores dependencies first and retains completed jobs in their original positions.
        var numbers=new HashMap<String,Integer>();
        var required=new LinkedHashSet<Long>();
        String focusedMachine=null;
        Location location=null;
        int total=0;
        var plan=detail.jobs();
        for(int i=0;i<plan.size();i++){
            var job=plan.get(i);
            if(job.status().equals("complete"))continue;
            numbers.put(job.item(),i+1);
            total++;
            if(job.machine().isEmpty() || !dimension.equals(job.dimension()) || job.status().equals("disconnected"))continue;
            if(outlines)required.add(job.pos());
            if(focus!=null && job.pos()==focus.asLong())focusedMachine=job.machine();
            if(job.machine().equals(located))location=new Location(job.name(),job.pos());
        }
        var jobs=new ArrayList<Job>();
        for(int i=0;i<plan.size();i++){
            var job=plan.get(i);
            if(job.status().equals("complete") || focusedMachine!=null && !focusedMachine.equals(job.machine()))continue;
            var inputs=new ArrayList<Input>();
            for(var need:job.needs()){
                int source=need.source().isEmpty()?0:numbers.getOrDefault(need.item(),0);
                inputs.add(new Input(need.item(),need.required(),source));
            }
            String status=job.status();
            if(job.dimension().isEmpty())status="disconnected";
            if(status.equals("awaiting_materials") || status.equals("awaiting_components") || status.equals("awaiting_transfer"))
                status="ready";
            jobs.add(new Job(i+1,job.dimension().isEmpty()?"":job.name(),job.item(),status,inputs));
        }
        return new Panel(detail.item(),detail.quantity(),detail.percent(),jobs,total,dimension,List.copyOf(required),location,display);
    }
}
