package net.sprocketgames.mainframe.wear;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.sprocketgames.mainframe.manufacturing.Orders;

/** Snapshot rules for the visor's built-in order overlay, independent of the renderer. */
public final class OrderPinsTest {
    private static final String WORLD="minecraft:overworld";
    private static Orders.Job job(String id,int x,String world,String status,List<Orders.Need> needs){
        return job(id,x,world,status,needs,"mainframe:circuit_trace");
    }
    private static Orders.Job job(String id,int x,String world,String status,List<Orders.Need> needs,String output){
        return new Orders.Job(output,"press/circuit_trace",id,"Workshop",
                new BlockPos(x,75,8).asLong(),8,8,0,40,status,List.of(),needs,List.of(),List.of(),world,false,null);
    }

    private static Orders.Detail order(List<Orders.Job> jobs){
        return new Orders.Detail("a","mainframe:graphics_processor",16,0,36,"awaiting_materials",-1,jobs,false,true);
    }

    private static void check(boolean passed,String reason){
        if(!passed)throw new AssertionError(reason);
    }

    public static void main(String[] args){
        var computer=java.util.UUID.randomUUID();
        var pins=new OrderPins.Pins();
        var first=new OrderPins.Pin(WORLD,1,computer,"a","");
        var second=new OrderPins.Pin(WORLD,1,computer,"b","");
        var third=new OrderPins.Pin(WORLD,1,computer,"c","");
        pins.put(first);
        pins.put(second);
        pins.put(third);
        pins.cycle(1);
        check(pins.current().equals(first),"wrap to first");
        pins.cycle(-1);
        check(pins.current().equals(third),"wrap to last");
        pins.cycle(-1);
        var json=new com.google.gson.Gson();
        pins=OrderPins.read(json.toJson(pins));
        check(pins.items.equals(List.of(first,second,third)) && pins.current().equals(second),"reconnect and duplicate outputs");
        pins.remove(1);
        check(pins.current().equals(third),"completed selection advances");
        pins.remove(1);
        check(pins.current().equals(first),"cancelled last selection wraps");
        pins.remove(0);
        check(pins.current()==null,"last pin removed");
        check(OrderPins.read(json.toJson(first)).current().equals(first),"existing single pin");
        var metal=new Orders.Need("minecraft:iron_ingot",9,"","",List.of());
        var trace=new Orders.Need("mainframe:circuit_trace",4,"first","Workshop",List.of());
        var supplied=new Orders.Need("minecraft:copper_ingot",3,"","",List.of());
        var plan=new ArrayList<>(List.of(
                job("first",1,WORLD,"awaiting_materials",List.of(metal)),
                job("first",1,WORLD,"awaiting_materials",List.of(supplied),"mainframe:logic_wafer"),
                job("second",2,WORLD,"awaiting_materials",List.of(trace),"mainframe:graphics_processor"),
                job("third",3,"","disconnected",List.of(metal),"mainframe:storage")));
        var full=OrderPins.summarise(order(plan),"second",WORLD,null);
        check(full.percent()==36 && full.quantity()==16,"order progress");
        check(full.jobs().size()==4 && full.jobs().get(0).status().equals("ready")
                && full.jobs().get(1).status().equals("ready"),"independent jobs ready together");
        check(full.jobs().get(2).needs().getFirst().sourceStep()==1,"component dependency");
        check(full.jobs().get(3).name().isEmpty(),"no inaccessible machine details");
        check(full.required().size()==2 && full.located().pos()==plan.get(2).pos(),"distinct outlines and explicit location");
        var focused=OrderPins.summarise(order(plan),"second",WORLD,new BlockPos(1,75,8));
        check(focused.jobs().size()==2 && focused.total()==4,"focus shows both jobs and counts the rest");
        check(OrderPins.summarise(order(plan),"second","minecraft:the_nether",new BlockPos(1,75,8))
                .jobs().size()==4,"ignore focus in another dimension");
        plan.set(0,job("first",1,WORLD,"complete",List.of(metal)));
        var next=OrderPins.summarise(order(plan),"second",WORLD,null);
        check(next.total()==3 && next.jobs().getFirst().number()==2 && next.jobs().get(1).number()==3
                && next.jobs().get(1).needs().getFirst().sourceStep()==0
                && next.jobs().get(1).needs().getFirst().count()==4,"completion keeps numbers and counts, but hides the completed source");
        check(next.required().size()==2,"shared machine still needed");
        plan.set(1,job("first",1,WORLD,"complete",List.of(supplied),"mainframe:logic_wafer"));
        check(OrderPins.summarise(order(plan),"second",WORLD,null).required().size()==1,"last job removes outline");
        var rows=List.of(List.of(1,2),List.of(1,2,3),List.of(1,2));
        check(OrderHud.visibleJobs(rows,3,50)==1 && OrderHud.visibleJobs(rows,3,51)==2
                && OrderHud.visibleJobs(rows,3,62)==3,"reserve overflow row and step gaps without splitting a job");
        check(OrderHud.visibleJobs(rows,6,62)==2,"reserve count for other machines while focused");
        System.out.println("PASS order HUD numbering, dependencies, focus, outlines and whole-job layout");
    }
}
