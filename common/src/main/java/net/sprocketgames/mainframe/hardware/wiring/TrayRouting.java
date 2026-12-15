package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A saved centre marks one tray visit. Only the two exposed ends of a run need slots. */
final class TrayRouting {
    static final int CAPACITY=16, SLOTS=4;
    private static final int ALL=(1<<SLOTS)-1;
    private static final double DEPTH=.265625, OFFSET=.0625;
    static final TrayRouting EMPTY=new TrayRouting();
    private final BitSet centres=new BitSet();
    // Four bits per face. The installed lead is the reservation, including after a reload.
    private final Map<BlockPos,Integer> ports=new HashMap<>();

    static int count(WireMap wires,BlockPos pos){
        int count=0;
        for(var lead:wires.leadsAt(pos)){
            if(lead.path()==null)continue;
            int code=lead.path().guides.getOrDefault(pos,0);
            if(code>=4 && code<=6)count++;
        }
        return count;
    }

    static int occupied(WireMap wires,BlockPos pos,Direction face){
        int mask=0;
        for(var lead:wires.leadsAt(pos)){
            if(lead.path()!=null)mask|=lead.path().tray.ports.getOrDefault(pos,0);
        }
        return (mask >>> (face.ordinal()*SLOTS)) & ALL;
    }

    static Vec3 mouth(Vec3 origin,Direction face,int slot){
        double u=(slot&1)==0?-OFFSET:OFFSET, v=(slot&2)==0?-OFFSET:OFFSET;
        var plane=switch(face.getAxis()){
            case X -> new Vec3(0,v,u);
            case Y -> new Vec3(u,0,v);
            case Z -> new Vec3(u,v,0);
        };
        return origin.add(plane).add(PortGeometry.normal(face).scale(DEPTH));
    }

    // Prefer the nearest quadrant. If an exposed cable blocks that approach, try the next one.
    static List<Vec3> choices(Level world,Vec3 origin,Direction face,Vec3 other){
        var pos=BlockPos.containing(origin);
        int mask=world instanceof ServerLevel server?occupied(NativeWireData.at(server),pos,face):0;
        var choices=new ArrayList<Vec3>(SLOTS);
        for(int i=0;i<SLOTS;i++)if((mask & 1<<i)==0)choices.add(mouth(origin,face,i));
        choices.sort(Comparator.comparingDouble(other::distanceToSqr));
        return choices;
    }

    // Keep the hidden centre-to-mouth marker out of the collision solver. Its
    // two original vertices identify the opening and slot when the lead reloads.
    static List<Vec3> approach(List<Vec3> leg,boolean entering){
        return entering?leg.subList(0,leg.size()-1):leg.subList(1,leg.size());
    }

    static List<Vec3> withCentre(List<Vec3> exposed,Vec3 centre,boolean entering){
        var leg=new ArrayList<>(exposed);
        if(entering)leg.add(centre);else leg.addFirst(centre);
        return leg;
    }

    static TrayRouting of(List<Vec3> points,Map<BlockPos,Integer> guides){
        if(guides.isEmpty() || guides.values().stream().noneMatch(code->code>=4 && code<=6))return EMPTY;
        var layout=new TrayRouting();
        for(int i=0;i<points.size();i++){
            var p=points.get(i);
            var pos=BlockPos.containing(p);
            int code=guides.getOrDefault(pos,0);
            if(code>=4 && code<=6 && p.distanceToSqr(GuidedRoute.centre(pos,Direction.UP,code))<1e-10)
                layout.centres.set(i);
        }
        for(int i=layout.centres.nextSetBit(0);i>=0;i=layout.centres.nextSetBit(i+1)){
            var centre=points.get(i);
            var pos=BlockPos.containing(centre);
            for(int step=-1;step<=1;step+=2){
                int j=i+step;
                if(j<0 || j>=points.size() || layout.centres.get(j))continue;
                var marker=points.get(j);
                var face=GuidedRoute.towards(centre,marker);
                // Older saves used three diagonal lanes. Retain their exact paths and
                // reserve the corresponding quadrants without rewriting saved geometry.
                int slot=switch(guides.get(pos)){case 5->0;case 6->3;default->1;};
                for(int s=0;s<SLOTS;s++)if(mouth(centre,face,s).distanceToSqr(marker)<1e-10)slot=s;
                layout.ports.merge(pos,1<<(SLOTS*face.ordinal()+slot),(a,b)->a|b);
            }
        }
        return layout;
    }

    String validate(Level world){
        for(var entry:ports.entrySet()){
            var pos=entry.getKey();
            for(var face:Direction.values()){
                int slots=entry.getValue() >>> (SLOTS*face.ordinal()) & ALL;
                if(slots==0)continue;
                var next=pos.relative(face);
                if(!CableTerrain.loaded(world,next))return "unavailable_route";
                if(world.getBlockState(next).getBlock() instanceof CableFittings.Tray)return "tray_path";
                if(world instanceof ServerLevel server){
                    int used=occupied(NativeWireData.at(server),pos,face);
                    if((used&slots)!=0)return used==ALL?"tray_opening_full":"tray_slot_busy";
                }
            }
        }
        return "";
    }

    // The logical route may use a whole tray. An exposed approach must still clear
    // the casing, even if the player aimed through the opposite side of that tray.
    private static final VoxelShape[] SHELLS=new VoxelShape[64];
    VoxelShape shell(BlockPos pos,Map<BlockPos,Integer> guides){
        int code=guides.getOrDefault(pos,0);
        if(code<4 || code>6)return Shapes.empty();
        int mask=externalFaces(pos);
        if(SHELLS[mask]!=null)return SHELLS[mask];
        var shell=CableFittings.Tray.shape(0);
        for(var face:Direction.values()){
            if((mask & 1<<face.ordinal())==0)continue;
            var throat=Shapes.box(face==Direction.WEST?0:.375,face==Direction.DOWN?0:.375,face==Direction.NORTH?0:.375,
                    face==Direction.EAST?1:.625,face==Direction.UP?1:.625,face==Direction.SOUTH?1:.625);
            shell=Shapes.join(shell,throat,BooleanOp.ONLY_FIRST);
        }
        return SHELLS[mask]=shell;
    }

    int externalFaces(BlockPos pos){
        int slots=ports.getOrDefault(pos,0);
        int mask=0;
        for(var face:Direction.values())if(((slots >>> (face.ordinal()*SLOTS)) & ALL)!=0)mask|=1<<face.ordinal();
        return mask;
    }

    Set<BlockPos> exposedTrays(){return ports.keySet();}

    List<List<Vec3>> visible(List<Vec3> points){
        return this==EMPTY?List.of():runs(points,true);
    }

    boolean hidden(int segment){
        return centres.get(segment) || centres.get(segment+1);
    }

    /** Split before meshing or checking exposed wires. Never join the ends across a hidden run. */
    List<List<Vec3>> runs(List<Vec3> points,boolean bends){
        if(centres.isEmpty())return List.of(points);
        var runs=new ArrayList<List<Vec3>>();
        for(int first=centres.nextClearBit(0);first<points.size();){
            int end=centres.nextSetBit(first);
            if(end<0)end=points.size();
            var run=new ArrayList<>(points.subList(first,end));
            if(bends){
                if(first>0)turn(run.reversed(),points,first-1,-1);
                if(end<points.size())turn(run,points,end,1);
            }
            if(run.size()>1)runs.add(List.copyOf(run));
            first=centres.nextClearBit(end);
        }
        return runs;
    }

    // Only the visible jacket turns. The saved centreline still determines cost and clearance.
    private void turn(List<Vec3> run,List<Vec3> points,int i,int step){
        var centre=points.get(i);
        var start=run.getLast();
        var offset=start.subtract(centre);
        var normal=PortGeometry.normal(GuidedRoute.towards(centre,start));
        int j=i+step;
        if(Math.abs(offset.dot(normal)-DEPTH)>1e-6 || j<0 || j>=points.size()){
            run.add(centre); // Original diagonal lanes or an unfinished preview.
            return;
        }
        var next=points.get(j);
        var onward=PortGeometry.normal(GuidedRoute.towards(centre,next));
        if(!centres.get(j)){
            // Both mouths belong to this tray. Draw matching halves of one curve.
            var pivot=centre.add(offset.subtract(normal.scale(DEPTH)))
                    .lerp(next.subtract(onward.scale(DEPTH)),.5);
            curve(run,start.lerp(pivot,.5),start.lerp(next,.5).lerp(pivot,.5));
        }else if(normal.dot(onward)<0){
            run.add(start.add(onward.scale(DEPTH+TrayBundle.EDGE)));
        }else{
            // Put the inside pair nearer the mouth, leaving space for passing cables behind it.
            double along=offset.dot(onward);
            var pivot=start.add(normal.scale((along>0?.125:.04)-DEPTH));
            curve(run,pivot,pivot.add(onward.scale(.20-along)));
            run.add(pivot.add(onward.scale(TrayBundle.EDGE-along)));
        }
    }

    static void curve(List<Vec3> run,Vec3 pivot,Vec3 end){
        var start=run.getLast();
        for(int k=1;k<=4;k++){
            double t=k/4d;
            run.add(start.lerp(pivot,t).lerp(pivot.lerp(end,t),t));
        }
    }
}
