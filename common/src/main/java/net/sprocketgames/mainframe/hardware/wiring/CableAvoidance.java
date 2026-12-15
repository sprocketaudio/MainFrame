package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Bounded, placement-only detours around the immutable installed centre lines. */
final class CableAvoidance {
    private static final double STEP = .04;
    private static final double CHECK_STEP = .008;
    private static final double SHOULDER = .24;
    private static final double REACH = .42;
    private static final int MAX_LEADS = 96;
    private static final int MAX_SEGMENTS = 24000;
    private static final int MAX_BUCKET = 256;

    record Segment(Vec3 a, Vec3 b, double radius) {}
    private record Contact(double start,double end) {}

    static List<Vec3> route(ServerLevel world, List<Vec3> path, double radius, Predicate<List<Vec3>> clear,
                            Predicate<Vec3> supported, boolean detours) {
        var wires = NativeWireData.at(world);
        var corridor = CableGeometry.cells(path, REACH);
        var found = new LinkedHashSet<WireMap.Lead>();
        for (var cell : corridor) {
            for (var lead : wires.leadsAt(cell)) {
                if (found.add(lead) && found.size() > MAX_LEADS) return null;
            }
        }
        if (found.isEmpty()) return path;
        var nearby = new HashMap<BlockPos,List<Segment>>();
        int visited = 0;
        for (var lead : found) {
            var points = lead.route();
            int count = points.isEmpty() ? PatchShape.SEGMENTS : points.size() - 1;
            for (int i = 0; i < count; i++) {
                if (lead.path()!=null && lead.path().tray.hidden(i)) continue;
                if (++visited > MAX_SEGMENTS) return null;
                var a = points.isEmpty() ? PatchShape.point(lead,i) : points.get(i);
                var b = points.isEmpty() ? PatchShape.point(lead,i+1) : points.get(i+1);
                var segment = new Segment(a,b,lead.kind().radius);
                for (var cell : CableGeometry.cells(List.of(a,b), .15)) {
                    if (!corridor.contains(cell)) continue;
                    var bucket = nearby.computeIfAbsent(cell, key -> new ArrayList<>());
                    if (bucket.size() >= MAX_BUCKET) return null;
                    bucket.add(segment);
                }
            }
        }
        return detours ? detour(path,radius,nearby,clear,supported)
                : intersects(sample(path,STEP),radius,nearby) ? null : path;
    }

    static List<Vec3> detour(List<Vec3> path, double radius, Map<BlockPos,List<Segment>> nearby,
                             Predicate<List<Vec3>> clear, Predicate<Vec3> supported) {
        var samples = sample(path,STEP);
        var contacts = new ArrayList<Contact>();
        var distances = new double[samples.size()];
        int crossings = 0;
        int hits = 0;
        double clearance = radius;
        for (int i = 0; i < samples.size(); i++) {
            var point = samples.get(i);
            if(i>0)distances[i]=distances[i-1]+samples.get(i-1).distanceTo(point);
            var hit = contact(point,radius,nearby,STEP);
            if (hit == null) continue;
            hits++;
            clearance=Math.max(clearance,radius+hit.radius);
            double at=distances[i];
            if(!contacts.isEmpty() && at-contacts.getLast().end()<2*SHOULDER)
                contacts.set(contacts.size()-1,new Contact(contacts.getLast().start(),at));
            else contacts.add(new Contact(at,at));
            var direction = tangent(samples,i);
            if (Math.abs(direction.dot(hit.b.subtract(hit.a).normalize())) < .65 && supported.test(point)) crossings++;
        }
        if (contacts.isEmpty() || !intersects(samples,radius,nearby)) return path;
        boolean liftFirst = crossings * 2 >= hits;
        var left = new Vec3(-1,0,0);
        var right = new Vec3(1,0,0);
        var up = new Vec3(0,1,0);
        var down = new Vec3(0,-1,0);
        for (double height : new double[]{clearance+.008,clearance+.022,.12,.18,.26}) {
            for (var axis : liftFirst ? List.of(up,left,right,down) : List.of(left,right,up,down)) {
                var moved = new ArrayList<Vec3>(samples.size());
                for (int i = 0, nearest = 0; i < samples.size(); i++) {
                    double at=distances[i];
                    while(nearest+1<contacts.size() && distance(contacts.get(nearest+1),at)
                            <=distance(contacts.get(nearest),at))nearest++;
                    double t = Math.max(0,1-distance(contacts.get(nearest),at)/SHOULDER);
                    // Leave the first and last straight plug exits in place.
                    double exit = Math.clamp((Math.min(at,distances[distances.length-1]-at)-STEP)/.24,0,1);
                    var offset = axis;
                    if (axis.y == 0) {
                        var heading = tangent(samples,i);
                        offset = new Vec3(-heading.z,0,heading.x).normalize().scale(axis.x);
                    }
                    moved.add(samples.get(i).add(offset.scale(height*t*t*(3-2*t)*exit)));
                }
                if (!intersects(moved,radius,nearby)) {
                    var compact = CableGeometry.simplify(moved);
                    if (clear.test(compact)) return compact;
                }
            }
        }
        return null;
    }

    private static double distance(Contact contact,double at){
        return Math.max(0,Math.max(contact.start()-at,at-contact.end()));
    }

    private static boolean intersects(List<Vec3> samples,double radius,Map<BlockPos,List<Segment>> nearby){
        for(int i=1;i<samples.size();i++){
            var a=samples.get(i-1);
            var b=samples.get(i);
            if(!nearby.containsKey(BlockPos.containing(a)) && !nearby.containsKey(BlockPos.containing(b)))continue;
            int count=Math.max(1,(int)Math.ceil(a.distanceTo(b)/CHECK_STEP));
            for(int j=0;j<=count;j++)
                if(contact(a.lerp(b,j/(double)count),radius,nearby,CHECK_STEP)!=null)return true;
        }
        return false;
    }

    private static Vec3 tangent(List<Vec3> points,int i) {
        return points.get(Math.min(points.size()-1,i+1)).subtract(points.get(Math.max(0,i-1))).normalize();
    }

    private static Segment contact(Vec3 point, double radius, Map<BlockPos,List<Segment>> nearby,double step) {
        Segment closest=null;
        for (var segment : nearby.getOrDefault(BlockPos.containing(point),List.of())) {
            var direction = segment.b.subtract(segment.a);
            double length = direction.lengthSqr();
            var delta = point.subtract(segment.a);
            double t = length == 0 ? 0 : Math.clamp(delta.dot(direction)/length,0,1);
            // A half-sample margin covers the gaps between exact point-to-segment checks.
            double gap = radius + segment.radius + step/2 + .001;
            if (delta.subtract(direction.scale(t)).lengthSqr() < gap*gap &&
                    (closest==null || segment.radius>closest.radius)) closest=segment;
        }
        return closest;
    }

    private static List<Vec3> sample(List<Vec3> path,double step) {
        var result = new ArrayList<Vec3>();
        result.add(path.getFirst());
        for (int i = 1; i < path.size(); i++) {
            var a = path.get(i-1);
            var b = path.get(i);
            int count = Math.max(1,(int)Math.ceil(a.distanceTo(b)/step));
            for (int j = 1; j <= count; j++) result.add(a.lerp(b,j/(double)count));
        }
        return result;
    }
}
