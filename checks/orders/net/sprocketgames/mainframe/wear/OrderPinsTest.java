package net.sprocketgames.mainframe.wear;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.sprocketgames.mainframe.manufacturing.Orders;

/** Snapshot rules for the Machine Diagnostics order overlay, independent of the renderer. */
public final class OrderPinsTest {
    private static final String WORLD="minecraft:overworld";
    private static Orders.Job job(String id,int x,String world,String status,List<Orders.Need> needs){
        return new Orders.Job("mainframe:circuit_trace","press/circuit_trace",id,"Workshop",
                new BlockPos(x,75,8).asLong(),8,8,0,40,status,List.of(),needs,List.of(),List.of(),world,false,null);
    }

    private static Orders.Detail order(List<Orders.Job> jobs){
        return new Orders.Detail("a","mainframe:graphics_processor",16,0,36,"awaiting_materials",-1,jobs,false,true);
    }

    private static void check(boolean passed,String reason){
        if(!passed)throw new AssertionError(reason);
    }

    public static void main(String[] args){
        var metal=new Orders.Need("minecraft:iron_ingot",9,"","",List.of());
        var trace=new Orders.Need("mainframe:circuit_trace",4,"first","Workshop",List.of());
        var supplied=new Orders.Need("minecraft:copper_ingot",3,"","",List.of());
        var jobs=new ArrayList<>(List.of(
                job("first",1,WORLD,"awaiting_materials",List.of(metal,supplied)),
                job("first",1,WORLD,"awaiting_materials",List.of(metal)),
                job("second",2,WORLD,"awaiting_transfer",List.of(trace)),
                job("third",3,"","disconnected",List.of(metal)),
                job("fourth",4,WORLD,"complete",List.of())));
        var hud=OrderPins.summarise(order(jobs),"second",WORLD,new BlockPos(1,75,8));
        check(hud.percent()==36 && hud.quantity()==16,"order progress");
        check(hud.stops().size()==3,"group by identity even with duplicate names");
        var first=hud.stops().getFirst();
        check(first.pos()==jobs.getFirst().pos() && first.needs().size()==2 && first.needs().getFirst().count()==18 && first.needs().getLast().count()==3,
                "inspected destination first and full batch quantities counted");
        var second=hud.stops().get(1);
        var component=second.needs().getFirst();
        check(second.located() && component.transfer() && component.from().equals("Workshop") && component.count()==4,
                "identify the machine making the component");
        var hidden=hud.stops().get(2);
        check(hidden.pos()==0 && hidden.name().isEmpty() && hidden.needs().isEmpty(),"no inaccessible machine details");
        check(OrderPins.summarise(order(jobs),"second","minecraft:the_nether",new BlockPos(1,75,8))
                .stops().getFirst().located(),"ignore crosshair in another dimension");
        for(int i=5;i<=20;i++)jobs.add(job("extra"+i,i,WORLD,"output_full",List.of()));
        var bounded=OrderPins.summarise(order(jobs),"second",WORLD,null);
        check(bounded.stops().size()==5 && bounded.more()==14 && bounded.stops().getFirst().located(),
                "bounded destinations retain requested location");
        System.out.println("PASS order HUD grouping, priorities, batch totals, component source, permissions and limits");
    }
}
