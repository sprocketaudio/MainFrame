package net.sprocketgames.mainframe.core;

import java.util.*;
import static net.sprocketgames.mainframe.core.OrderPlan.*;

/** Run with assertions independent of a Minecraft registry. */
public final class OrderPlanTest {
    private static Input input(String item,int count){return new Input(item,count,List.of(item),false);}
    private static Route make(String machine,int yield,Input... inputs){
        return new Route("recipe",machine,yield,List.of(inputs));
    }
    private static final class Factory implements OrderPlan.Factory {
        final Map<String,Route> recipes=new HashMap<>();
        public Route select(String item){return recipes.get(item);}
    }
    private static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        var f=new Factory();
        f.recipes.put("frame",make("press1",1,input("plate",2),input("chip",1)));
        f.recipes.put("chip",make("laser",2,input("plate",1),new Input("metal",3,List.of("iron","copper"),false)));
        f.recipes.put("plate",make("press2",4,input("ingot",1)));
        f.recipes.put("ingot",make("furnace",1,input("plate",1)));
        var steps=plan("frame",3,f);
        check(steps.size()==4 && steps.getFirst().item.equals("ingot") && steps.getFirst().dependencies.isEmpty());
        check(steps.get(1).requested==8 && steps.get(1).total==8 && steps.getFirst().total==2);
        check(steps.get(2).total==4 && steps.getLast().total==3);
        f.recipes.remove("plate");
        check(plan("frame",3,f).size()==2);
        f.recipes.put("plate",make("press2",4,input("metal",1)));
        check(plan("plate",6,f).getFirst().total==8);
        check(plan("plate",1_000_000,f).size()==1);
        try{plan("plate",Integer.MAX_VALUE,f);throw new AssertionError();}catch(ArithmeticException expected){}
        try{plan("frame",Integer.MAX_VALUE,f);throw new AssertionError();}catch(ArithmeticException expected){}
    }
}
