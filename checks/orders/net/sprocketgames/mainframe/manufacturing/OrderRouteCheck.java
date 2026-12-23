package net.sprocketgames.mainframe.manufacturing;

import com.google.gson.JsonParser;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.manufacturing.OrderRoutes.Rank;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.Row;

/** Run in an unmodified dedicated-server fixture after recipes and item tags have loaded. */
public final class OrderRouteCheck {
    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
    private static Row single(String input,String output){
        return new Row("industrial_press","pressing","",0,output,1,"",0,100,"test:"+output.split(":")[1],
                List.of(new FabricationRecipes.Ingredient(List.of(input),1)));
    }
    public static void run(ServerLevel world){
        var rows=ProductionCatalogue.orderRecipes(world,null);
        var policy=new OrderRoutes(world,rows);
        var wafer=rows.stream().filter(r->r.output().equals("mainframe:silicon_wafer")).findFirst().orElseThrow();
        var paper=rows.stream().filter(r->r.output().equals("minecraft:paper")).findFirst().orElseThrow();
        var salvage=single("minecraft:golden_pickaxe","minecraft:gold_nugget");
        check(!policy.external(wafer.output()) && policy.rank(wafer)==Rank.NORMAL,"Expected manufactured Logic Wafers");
        check(policy.external(paper.output()) && policy.rank(paper)==Rank.NORMAL,"Paper should be supplied by default");
        check(policy.external("minecraft:copper_ingot") && policy.external("mainframe:silverspar"),"Unexpected raw material job");
        check(new OrderRoutes(world,List.of(salvage)).rank(salvage)==Rank.MANUAL_ONLY,"Equipment recycling should require a choice");

        var forward=single("minecraft:iron_nugget","minecraft:iron_ingot");
        var reverse=single("minecraft:iron_ingot","minecraft:iron_nugget");
        var overrides=OrderRoutes.parse(JsonParser.parseString("""
                {"rules":[
                    {"output":"#mainframe:manufacturing_intermediates","rank":"manual_only"},
                    {"machine":"industrial_press","stage":"pressing","recipe":"mainframe:press/logic_wafer",
                     "input":"mainframe:circuit_board","rank":"preferred"},
                    {"output":"minecraft:paper","rank":"preferred"},
                    {"machine":"induction_furnace","rank":"normal"},
                    {"input":"minecraft:iron_ingot","rank":"preferred"}
                ],"supply_manually":["mainframe:silicon_wafer"]}
                """).getAsJsonObject());
        var trace=rows.stream().filter(r->r.output().equals("mainframe:circuit_trace")).findFirst().orElseThrow();
        var scrap=new Row("industrial_press","pressing","",0,"minecraft:paper",1,"",0,100,
                "test:recycling/books",List.of(new FabricationRecipes.Ingredient(List.of("minecraft:book"),1)));
        var custom=new OrderRoutes(world,List.of(wafer,paper,salvage,forward,reverse,trace,scrap),List.of(overrides));
        check(custom.rank(scrap)==Rank.MANUAL_ONLY,"Preferred rule enabled automatic book recycling");
        check(custom.rank(wafer)==Rank.PREFERRED && custom.external(wafer.output()),"Explicit supply override lost");
        check(custom.rank(trace)==Rank.MANUAL_ONLY && custom.external(trace.output()),"Tag selector not applied");
        check(custom.rank(paper)==Rank.PREFERRED && custom.external(paper.output()),"Preferred bypassed eligibility tag");
        check(custom.rank(salvage)==Rank.MANUAL_ONLY && custom.rank(forward)==Rank.MANUAL_ONLY
                && custom.rank(reverse)==Rank.MANUAL_ONLY,"Automatic expansion selected unsafe conversion");
        System.out.println("PASS manufacturing intermediate tags, route precedence, manual supply, equipment and reversible recipes");
    }
}
