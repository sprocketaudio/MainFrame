package net.sprocketgames.mainframe.core;

import java.util.function.Function;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;

/** Find a complete chamber from a functional block in a wall or roof panel. */
public final class SimulationShell {
    private SimulationShell() {}
    public static final int MAX_SIDE=20, MAX_HEIGHT=12;
    public enum Cell { FRAME, GLASS, FLOOR, CONTROLLER, PORT, HATCH, AIR, OTHER, UNAVAILABLE }
    public enum Fault { NONE, UNAVAILABLE, FLOOR, FRAME, HEIGHT, GLASS, OBSTRUCTION, CONTROLLER, PORT, HATCH }
    public record Result(Fault fault,Pos site,Pos origin,Pos controller,Pos port,Pos hatch,int width,int depth,int height) {
        public boolean formed(){return fault==Fault.NONE;}
    }

    private static Result fail(Cell cell,Fault fault,Pos site){
        return new Result(cell==Cell.UNAVAILABLE?Fault.UNAVAILABLE:fault,site,null,null,null,null,0,0,0);
    }

    public static Result inspect(Pos start,Function<Pos,Cell> read){
        Cell seed=read.apply(start);
        if(seed!=Cell.CONTROLLER && seed!=Cell.PORT)return fail(seed,Fault.CONTROLLER,start);
        // A panel is directly over the floor or one step outside it.
        var tried=new java.util.HashSet<Pos>();
        Result failure=null;
        Result found=null;
        for(int dy=1;dy<=MAX_HEIGHT+1;dy++){
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                if(dx!=0 && dz!=0)continue;
                var tile=new Pos(start.x()+dx,start.y()-dy,start.z()+dz);
                var cell=read.apply(tile);
                if(cell==Cell.UNAVAILABLE && failure==null)failure=fail(cell,Fault.FLOOR,tile);
                if(cell!=Cell.FLOOR || tried.contains(tile))continue;
                var result=survey(start,tile,read,tried);
                if(result.formed()){
                    if(found!=null)return fail(Cell.OTHER,Fault.PORT,start);
                    found=result;
                }else if(failure==null || failure.fault()==Fault.UNAVAILABLE)failure=result;
            }
            if(found!=null)return found;
        }
        return failure==null?fail(Cell.OTHER,Fault.FLOOR,start):failure;
    }

    private static Result survey(Pos start,Pos tile,Function<Pos,Cell> read,java.util.Set<Pos> tried){
        int[] edges=new int[6];
        for(int face=2;face<6;face++){
            Pos p=tile;
            for(int step=1;step<=MAX_SIDE;step++){
                p=p.relative(face);
                var cell=read.apply(p);
                if(cell==Cell.FRAME){edges[face]=step;break;}
                if(cell!=Cell.FLOOR)return fail(cell,Fault.FLOOR,p);
            }
            if(edges[face]==0)return fail(Cell.OTHER,Fault.FRAME,p);
        }
        int w=edges[4]+edges[5]-1,d=edges[2]+edges[3]-1;
        if(w>MAX_SIDE || d>MAX_SIDE)return fail(Cell.OTHER,Fault.FLOOR,tile);
        var origin=new Pos(tile.x()-edges[4]+1,tile.y()+1,tile.z()-edges[2]+1);
        if(!tried.add(origin.relative(0)))return fail(Cell.OTHER,Fault.FLOOR,tile);
        int height=0;
        Pos above=tile;
        for(int step=1;step<=MAX_HEIGHT+1;step++){
            above=above.relative(1);
            Cell cell=read.apply(above);
            if(cell==Cell.GLASS || cell==Cell.PORT || cell==Cell.HATCH || cell==Cell.CONTROLLER){height=step-1;break;}
            if(cell!=Cell.AIR)return fail(cell,Fault.OBSTRUCTION,above);
        }
        if(height==0)return fail(Cell.OTHER,Fault.HEIGHT,above);
        Pos hatch=null,port=null,controller=null;
        for(int y=-1;y<=height;y++)for(int z=-1;z<=d;z++)for(int x=-1;x<=w;x++){
            Pos p=new Pos(origin.x()+x,origin.y()+y,origin.z()+z);
            int faces=(x==-1 || x==w?1:0)+(z==-1 || z==d?1:0)+(y==-1 || y==height?1:0);
            Cell cell=read.apply(p);
            if(y==-1){
                if(cell!=(faces>=2?Cell.FRAME:Cell.FLOOR))return fail(cell,Fault.FLOOR,p);
            }else if(faces==0){
                if(cell!=Cell.AIR)return fail(cell,Fault.OBSTRUCTION,p);
            }else if(faces>=2){
                if(cell!=Cell.FRAME)return fail(cell,Fault.FRAME,p);
            }else if(cell==Cell.CONTROLLER){
                if(controller!=null)return fail(cell,Fault.CONTROLLER,p);
                controller=p;
            }else if(cell==Cell.PORT){
                if(port!=null)return fail(cell,Fault.PORT,p);
                port=p;
            }else if(cell==Cell.HATCH){
                if(hatch!=null)return fail(cell,Fault.HATCH,p);
                hatch=p;
            }else if(cell!=Cell.GLASS)return fail(cell,Fault.GLASS,p);
        }
        if(controller==null)return fail(Cell.OTHER,Fault.CONTROLLER,start);
        if(port==null || !start.equals(port) && !start.equals(controller))return fail(Cell.OTHER,Fault.PORT,start);
        if(hatch==null)return fail(Cell.OTHER,Fault.HATCH,start);
        return new Result(Fault.NONE,null,origin,controller,port,hatch,w,d,height);
    }
}
