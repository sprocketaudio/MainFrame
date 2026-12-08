package net.sprocketgames.mainframe.core;

import java.util.HashMap;
import java.util.Map;
import net.sprocketgames.mainframe.core.HardwareSurvey.*;

public final class PeripheralCuboidCheck {
    private static final Cell AIR=new Cell(Part.OTHER);
    private static HardwareSurvey.Result survey(Map<Pos,Cell> world){
        var survey=new HardwareSurvey(new Pos(0,1,1),p->world.getOrDefault(p,AIR),65536,128);
        while(survey.status()==Status.INSPECTING)survey.advance(256);
        return survey.result();
    }
    private static void check(boolean valid,boolean storage,boolean outside){
        Map<Pos,Cell> blocks=new HashMap<>();
        for(int x=0;x<3;x++)for(int y=0;y<3;y++)for(int z=0;z<3;z++)blocks.put(new Pos(x,y,z),new Cell(Part.HARDWARE_CASING));
        blocks.put(new Pos(0,1,1),new Cell(Part.CPU_CONTROL));
        blocks.put(new Pos(1,0,1),new Cell(Part.PROCESSOR));
        blocks.put(new Pos(0,0,0),new Cell(Part.HARDWARE_CONNECTOR));
        blocks.put(new Pos(-1,0,0),new Cell(Part.CIRCUIT_TRACE,0,1));
        blocks.put(new Pos(-2,0,0),new Cell(Part.HARDWARE_CONNECTOR));
        blocks.put(new Pos(-3,0,0),new Cell(storage?Part.DRIVE_CONTROLLER:Part.COMMUNICATIONS_ARRAY));
        blocks.put(new Pos(-3,1,0),new Cell(storage?Part.DRIVE_PLATTER:Part.ANTENNA_ELEMENT));
        if(valid)blocks.put(new Pos(-2,1,0),new Cell(storage?Part.DRIVE_PLATTER:Part.ANTENNA_ELEMENT));
        if(outside){
            blocks.put(new Pos(-4,0,0),new Cell(storage?Part.DRIVE_PLATTER:Part.ANTENNA_ELEMENT));
            blocks.put(new Pos(-4,1,0),new Cell(storage?Part.DRIVE_PLATTER:Part.ANTENNA_ELEMENT));
        }
        for(int x=-4;x<3;x++)for(int z=0;z<3;z++)blocks.put(new Pos(x,-1,z),new Cell(Part.MOTHERBOARD_TILE));
        var result=survey(blocks);
        if(result.status()!=Status.FORMED)throw new AssertionError(result);
        var category=storage?Category.STORAGE:Category.COMMUNICATIONS;
        boolean mounted=storage?!result.drives().isEmpty():!result.communications().isEmpty();
        if(mounted!=valid)throw new AssertionError("Incorrect cuboid result: "+result);
        if(valid && storage && result.platters().size()!=2)throw new AssertionError("Connector counted as platter");
        if(!valid && !result.inspection().warnings().containsKey(category))throw new AssertionError("Missing shape warning");
    }
    public static void main(String[] args){
        for(boolean storage:new boolean[]{true,false}){check(true,storage,false);check(false,storage,false);check(false,storage,true);}
        System.out.println("Drive and communications connector cuboids validated");
    }
}
