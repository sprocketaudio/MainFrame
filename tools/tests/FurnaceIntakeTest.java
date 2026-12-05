package net.sprocketgames.mainframe.manufacturing;

import java.util.List;
import java.util.Set;

public final class FurnaceIntakeTest {
    private static void check(boolean condition,String text){
        if(!condition)throw new AssertionError(text);
    }

    public static void main(String[] args) {
        var outputs=List.of("iron_ingot","iron_nugget","gold_ingot");
        var iron=Set.of("iron_ingot","iron_nugget");
        var newRow=FurnaceIntake.choose(List.of(),outputs,iron::contains,0,64,64,true);
        check(newRow!=null && newRow.slot()==0 && newRow.output().equals("iron_ingot"),"automated intake must create a row in an empty furnace");
        check(newRow.accepted(1)==1 && newRow.accepted(100)==64 && newRow.accepted(-1)==0,"intake accepts only the bounded requested count");
        var partial=new FurnaceIntake.Buffer(4,"iron_ingot",3,true);
        var existing=FurnaceIntake.choose(List.of(partial),outputs,iron::contains,6,64,1,true);
        check(existing!=null && existing.slot()==4 && existing.accepted(8)==3,"an existing row accepts a partial stack even at the row limit");
        var full=new FurnaceIntake.Buffer(4,"iron_ingot",0,true);
        check(FurnaceIntake.choose(List.of(full),outputs,iron::contains,6,64,64,true)==null,
                "a full matching row must preserve the source items without creating an alternate recipe");
        var paused=new FurnaceIntake.Buffer(4,"iron_ingot",10,false);
        check(FurnaceIntake.choose(List.of(paused),outputs,iron::contains,6,64,64,true)==null,
                "automated intake respects a paused job");
        check(FurnaceIntake.choose(List.of(paused),outputs,iron::contains,6,64,64,false).slot()==4,
                "players can add materials to a paused job");
        check(FurnaceIntake.choose(List.of(partial),outputs,"gold_ingot"::equals,6,64,1,false)==null,
                "intake respects the row limit for a new output");
        check(FurnaceIntake.choose(List.of(),outputs,out->false,0,64,64,false)==null,
                "inputs without a matching recipe stay with their source");
        check(FurnaceIntake.choose(List.of(),outputs,iron::contains,-1,64,64,false)==null,
                "intake respects exhaustion of physical buffers");
        System.out.println("PASS furnace intake selection, partial stacks and capacity limits");
    }
}
