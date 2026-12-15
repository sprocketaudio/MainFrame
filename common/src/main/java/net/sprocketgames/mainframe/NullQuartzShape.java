package net.sprocketgames.mainframe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/** Block-resolution concentric spheres and the curved sections they can lose. */
final class NullQuartzShape {
    static final int MIN_RADIUS=4, MAX_RADIUS=7;
    enum Layer { OUTER, LINING, CAVITY }
    record Cell(int x,int y,int z,Layer layer) {}

    private static final List<List<Cell>> SPHERES=IntStream.rangeClosed(MIN_RADIUS,MAX_RADIUS)
            .mapToObj(NullQuartzShape::makeSphere).toList();

    private NullQuartzShape() {}

    static List<Cell> sphere(int radius){return SPHERES.get(radius-MIN_RADIUS);}

    static int projectionStart(int radius){return radius-(radius>=6?3:2);}

    private static List<Cell> makeSphere(int radius){
        var cells=new ArrayList<Cell>();
        for(int x=-radius;x<=radius;x++)for(int y=-radius;y<=radius;y++)for(int z=-radius;z<=radius;z++){
            int d=x*x+y*y+z*z;
            if(d>radius*radius)continue;
            var layer=d>(radius-1)*(radius-1)?Layer.OUTER:d>(radius-2)*(radius-2)?Layer.LINING:Layer.CAVITY;
            cells.add(new Cell(x,y,z,layer));
        }
        return List.copyOf(cells);
    }

    static Set<Cell> fracture(int radius,int outwardX,int outwardY,int outwardZ,double sweep,int percent){
        var cells=sphere(radius);
        // An overlapping sphere removes a curved bite, biased toward the upper shoulder of a cliffside geode.
        double x=outwardX-outwardZ*sweep, y=outwardY==0?.42:outwardY, z=outwardZ+outwardX*sweep;
        double scale=1.4*radius/Math.sqrt(x*x+y*y+z*z);
        double cutX=x*scale, cutY=y*scale, cutZ=z*scale;
        var ordered=cells.stream().sorted(Comparator.comparingDouble(cell->{
            double dx=cell.x()-cutX, dy=cell.y()-cutY, dz=cell.z()-cutZ;
            return dx*dx+dy*dy+dz*dz;
        })).toList();
        int maximum=cells.size()/3;
        int target=Math.min(maximum,cells.size()*percent/100);
        int chamber=0;
        for(int index=0;index<maximum;index++){
            if(ordered.get(index).layer()==Layer.CAVITY)chamber++;
            if(index+1>=target && chamber>=2)return Set.copyOf(ordered.subList(0,index+1));
        }
        return Set.of();
    }
}
