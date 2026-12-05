package net.sprocketgames.mainframe.hardware.wiring;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Bounded centreline construction for short leads. All positions are in block units. */
final class PatchLeadCurve {
    private static final double EXIT=.055;
    private static final double SPACING=.065;
    private static final double BEND_RADIUS=.045;
    private PatchLeadCurve(){}

    static List<Vec3> hanging(Vec3 start,Vec3 end,Vec3 forward,Vec3 back,double slack){
        return hanging(start,end,forward,back,slack,EXIT);
    }

    static List<Vec3> hanging(Vec3 start,Vec3 end,Vec3 forward,Vec3 back,double slack,double exit){
        double span=start.distanceTo(end);
        double straight=Math.min(exit,span*.20);
        var a=start.add(forward.scale(straight));
        var d=end.add(back.scale(straight));
        var across=d.subtract(a);
        boolean outward=forward.dot(across)<-.75*span && back.dot(across)>.75*span;
        double handle=outward?Math.min(.12,span*.15):Math.min(.27,span*.32);
        var b=a.add(forward.scale(handle));
        var c=d.add(back.scale(handle));
        double horizontal=Math.hypot(d.x-a.x,d.z-a.z);
        double slope=horizontal/Math.max(.001,horizontal+2*Math.abs(d.y-a.y));
        double sag=Math.min(.65,horizontal*.115)*slope*slack;
        var result=new ArrayList<Vec3>();
        add(result,start);
        append(result,a,b,c,d,sag,outward?48:20,outward);
        add(result,end);
        return List.copyOf(result);
    }

    static List<Vec3> behindRow(Vec3 start,Vec3 end,Vec3 forward,Vec3 back,double reach,
                                Predicate<List<Vec3>> clear){
        boolean reverse=back.y>0 && forward.y==0;
        var top=reverse?end:start;
        var side=reverse?start:end;
        var up=reverse?back:forward;
        var rear=reverse?forward:back;
        if(up.y!=1 || rear.y!=0 || rear.lengthSqr()<.9)return null;

        var a=top.add(up.scale(EXIT));
        var d=side.add(rear.scale(EXIT));
        var across=d.subtract(a);
        double rearDepth=across.dot(rear);
        var lateral=new Vec3(across.x,0,across.z).subtract(rear.scale(rearDepth));
        double width=lateral.length();
        if(rearDepth<.20 || width<.60 || across.y>.10)return null;
        var along=lateral.scale(1/width);
        double sag=Math.min(.20,width*.09)*width/(width+2*Math.abs(across.y));
        double bestLength=Math.min(reach,start.distanceTo(end)*1.65+.10);
        List<Vec3> best=null;

        // Reach the back edge of the first housing before following the row.
        // A shared tangent joins the turn and the hanging span without a corner.
        for(double clearance:new double[]{.05,.12,.22}){
            for(double runUp:new double[]{.23,.29,.35}){
                double turn=Math.min(runUp,width*.29);
                for(double lift:new double[]{0,.05,.11}){
                    var edge=a.add(rear.scale(rearDepth+clearance)).add(along.scale(turn)).add(0,lift,0);
                    var path=new ArrayList<Vec3>();
                    add(path,top);
                    append(path,a,a.add(0,.20,0),edge.subtract(along.scale(Math.min(.20,turn*.85))),edge,0,24,false);
                    append(path,edge,edge.add(along.scale(Math.min(.42,width*.35))),d.add(rear.scale(.25)),d,sag,24,false);
                    add(path,side);
                    double length=CableGeometry.length(path);
                    if(length<=bestLength && fair(path) && clear.test(path)){
                        best=List.copyOf(reverse?path.reversed():path);
                        bestLength=length;
                    }
                }
            }
        }
        return best;
    }

    private static boolean fair(List<Vec3> points){
        for(int i=1;i<points.size()-1;i++){
            if(bend(points.get(i-1),points.get(i),points.get(i+1))>1)return false;
        }
        return true;
    }

    private static void append(List<Vec3> points,Vec3 a,Vec3 b,Vec3 c,Vec3 d,
                               double sag,int minimumSamples,boolean outward){
        int samples=Math.max(minimumSamples,(int)Math.ceil((a.distanceTo(b)+b.distanceTo(c)+c.distanceTo(d)+2*sag)/SPACING));
        for(int i=0;i<=samples;i++){
            double t=i/(double)samples;
            var first=a.lerp(b,t);
            var middle=b.lerp(c,t);
            var last=c.lerp(d,t);
            double drop=4*t*(1-t);
            double profile=drop*drop;
            if(outward)profile*=3-2*drop;
            // The displacement and its slope vanish at both ends.
            add(points,first.lerp(middle,t).lerp(middle.lerp(last,t),t).add(0,-sag*profile,0));
        }
    }

    static List<Vec3> bypass(Vec3 start,Vec3 end,Vec3 forward,Vec3 back,AABB obstacle,
                            double reach,Predicate<List<Vec3>> clear){
        List<Vec3> best=null;
        double bestScore=Double.POSITIVE_INFINITY;
        // Give the corner fillets room after each connector. Try tighter shoulders
        // only when the usual exit needs to fit close to adjacent equipment.
        for(double shoulder:new double[]{.17,.10,.045}){
            var a=start.add(forward.scale(shoulder));
            var b=end.add(back.scale(shoulder));
            for(var face:Direction.values()){
                int axis=face.getAxis().ordinal();
                boolean positive=face.getAxisDirection()==Direction.AxisDirection.POSITIVE;
                double edge=coordinate(positive?obstacle.maxX:obstacle.minX,
                        positive?obstacle.maxY:obstacle.minY,positive?obstacle.maxZ:obstacle.minZ,axis);
                for(double clearance:new double[]{.065,.19,.45,.85,1.35}){
                    double outside=edge+(positive?clearance:-clearance);
                    var controls=new ArrayList<Vec3>();
                    add(controls,start);
                    add(controls,a);
                    add(controls,outside(a,axis,outside,positive));
                    add(controls,outside(b,axis,outside,positive));
                    add(controls,b);
                    add(controls,end);
                    if(reverses(controls))continue;
                    var candidate=CableGeometry.round(controls);
                    double length=CableGeometry.length(candidate);
                    double score=length+(.17-shoulder);
                    if(length<=reach && score<bestScore && smooth(candidate) && clear.test(candidate)){
                        bestScore=score;
                        best=candidate;
                    }
                }
            }
        }
        return best;
    }

    static boolean smooth(List<Vec3> points){
        for(int i=1;i<points.size()-1;i++){
            var a=points.get(i).subtract(points.get(i-1));
            var b=points.get(i+1).subtract(points.get(i));
            if(a.dot(b)<.60*a.length()*b.length())return false;
        }
        return true;
    }

    private static boolean reverses(List<Vec3> points){
        for(int i=1;i<points.size()-1;i++){
            var a=points.get(i).subtract(points.get(i-1)).normalize();
            var b=points.get(i+1).subtract(points.get(i)).normalize();
            if(a.dot(b)<-.97)return true;
        }
        return false;
    }

    private static double coordinate(double x,double y,double z,int axis){
        return axis==0?x:axis==1?y:z;
    }

    private static Vec3 outside(Vec3 point,int axis,double edge,boolean positive){
        double current=coordinate(point.x,point.y,point.z,axis);
        double value=positive?Math.max(edge,current):Math.min(edge,current);
        return switch(axis){
            case 0->new Vec3(value,point.y,point.z);
            case 1->new Vec3(point.x,value,point.z);
            default->new Vec3(point.x,point.y,value);
        };
    }

    private static void add(List<Vec3> points,Vec3 point){
        if(points.isEmpty() || point.distanceToSqr(points.getLast())>1e-10)points.add(point);
    }

    static List<Vec3> relax(List<Vec3> seed,double reach,BiPredicate<Vec3,Vec3> clear){
        var points=new ArrayList<Vec3>();
        points.add(seed.getFirst());
        for(int i=1;i<seed.size();i++){
            var a=seed.get(i-1);
            var b=seed.get(i);
            int n=Math.max(1,(int)Math.ceil(a.distanceTo(b)/SPACING));
            if(i==1 || i==seed.size()-1)n=1;
            for(int j=1;j<=n;j++)add(points,j==n?b:a.lerp(b,j/(double)n));
        }
        double length=CableGeometry.length(points);
        double slackLimit=Math.min(reach,length+Math.min(.30,length*.12));
        double[] fade=new double[points.size()];
        double fromStart=0;
        for(int i=1;i<points.size();i++){
            fromStart+=points.get(i-1).distanceTo(points.get(i));
            fade[i]=Math.clamp(Math.min(fromStart,length-fromStart)/.25,0,1);
        }
        for(int pass=0;pass<24;pass++){
            // Finish by fairing the settled curve. Continuing to pull down at a
            // narrow gap can make it dip and catch on the next housing edge.
            double gravity=pass<16?.021:0;
            for(int j=2;j<points.size()-2;j++){
                int i=pass%2==0?j:points.size()-1-j;
                var a=points.get(i-1);
                var p=points.get(i);
                var b=points.get(i+1);
                double incoming=a.distanceTo(p);
                double outgoing=p.distanceTo(b);
                double before=incoming+outgoing;
                // Scale gravity with the local sample spacing. Small spans on a
                // fillet must not fall as far as the free samples on a long span.
                double drop=gravity*fade[i]*Math.min(1,incoming*outgoing/(SPACING*SPACING));
                var target=p.lerp(a.lerp(b,incoming/before),.43).add(0,-drop,0);
                for(double fraction:new double[]{1,.5,.25}){
                    var next=p.lerp(target,fraction);
                    double change=a.distanceTo(next)+next.distanceTo(b)-before;
                    if(length+change>slackLimit || !gentler(a,p,b,a,next,b)
                            || !gentler(points.get(i-2),a,p,points.get(i-2),a,next)
                            || !gentler(p,b,points.get(i+2),next,b,points.get(i+2))
                            || !clear.test(a,next) || !clear.test(next,b))continue;
                    points.set(i,next);
                    length+=change;
                    break;
                }
            }
        }
        return List.copyOf(points);
    }

    private static boolean gentler(Vec3 a,Vec3 b,Vec3 c,Vec3 nextA,Vec3 nextB,Vec3 nextC){
        double next=bend(nextA,nextB,nextC);
        return next<=1 || next<=bend(a,b,c)+1e-7;
    }

    private static double bend(Vec3 a,Vec3 b,Vec3 c){
        var incoming=b.subtract(a);
        var outgoing=c.subtract(b);
        double product=incoming.length()*outgoing.length();
        if(product<1e-10)return Double.POSITIVE_INFINITY;
        double dot=incoming.dot(outgoing)/product;
        double chord=a.distanceTo(c);
        if(chord<1e-5)return Double.POSITIVE_INFINITY;
        double curvature=2*incoming.cross(outgoing).length()/(product*chord);
        // Circumradius catches tight bends; the angle also catches hairpins.
        return Math.max(curvature*BEND_RADIUS,(1-dot)/.25);
    }
}
