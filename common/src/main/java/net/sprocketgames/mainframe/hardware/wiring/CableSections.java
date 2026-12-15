package net.sprocketgames.mainframe.hardware.wiring;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Stable, short pieces of an installed centreline for nearby observers. */
final class CableSections {
    static final int POINTS_PER_SECTION = 65;
    private static final double SECTION_LENGTH = 8;
    private static final Map<ServerLevel, Map<WireMap.Lead, CableSections>> WORLDS = new WeakHashMap<>();
    final List<WireView.Span> spans;
    private final List<BlockPos> claimChunks;
    private final int startAnchor, endAnchor;

    private CableSections(List<Vec3> path, CableKind kind, Direction start, Direction end, WireMap.Lead lead,
                          int startAnchor, int endAnchor) {
        this.startAnchor = startAnchor;
        this.endAnchor = endAnchor;
        var chunks = new HashMap<Long, BlockPos>();
        for (var p : PatchShape.cells(lead)) {
            long key = (long)(p.getX() >> 4) << 32 | Integer.toUnsignedLong(p.getZ() >> 4);
            chunks.putIfAbsent(key, p);
        }
        claimChunks = List.copyOf(chunks.values());
        var pieces = new ArrayList<WireView.Span>();
        var tray=lead.path()==null?TrayRouting.EMPTY:lead.path().tray;
        var runs=tray.runs(path,true);
        for(int i=0;i<runs.size();i++)
            split(pieces,runs.get(i),kind,i==0?start:null,i==runs.size()-1?end:null);
        spans = List.copyOf(pieces);
    }

    private static void split(List<WireView.Span> pieces,List<Vec3> path,CableKind kind,Direction start,Direction end){
        var points = new ArrayList<Vec3>();
        points.add(path.getFirst());
        // Split very long straight segments too, so their middles remain visible without their endpoints.
        for (int i = 1; i < path.size(); i++) {
            var from = points.getLast();
            var to = path.get(i);
            double distance = from.distanceTo(to);
            if (distance < 1e-8) continue;
            int steps = Math.max(1, (int)Math.ceil(distance / SECTION_LENGTH));
            for (int j = 1; j < steps; j++) points.add(from.lerp(to, j / (double)steps));
            points.add(to);
        }
        int first = 0;
        double distance = 0;
        for (int i = 1; i < points.size(); i++) {
            distance += points.get(i-1).distanceTo(points.get(i));
            if (distance < SECTION_LENGTH && i-first+1 < POINTS_PER_SECTION && i+1 < points.size()) continue;
            pieces.add(new WireView.Span(kind, first == 0 ? start : null, i+1 == points.size() ? end : null,
                    first == 0 ? (start==null?points.getFirst():null) : points.get(first-1),
                    i+1 == points.size() ? (end==null?points.getLast():null) : points.get(i+1),
                    List.copyOf(points.subList(first,i+1))));
            first = i;
            distance = 0;
        }
    }

    static CableSections get(ServerLevel level, WireMap.Lead lead) {
        var cache = WORLDS.computeIfAbsent(level, ignored -> new WeakHashMap<>());
        var known = cache.get(lead);
        int start = displayAnchor(level,lead,lead.start(),lead.startAnchor(),known == null ? -1 : known.startAnchor);
        int end = displayAnchor(level,lead,lead.end(),lead.endAnchor(),known == null ? -1 : known.endAnchor);
        if (known != null && known.startAnchor == start && known.endAnchor == end) return known;
        int a = start < 0 ? lead.startAnchor() : start;
        int b = end < 0 ? lead.endAnchor() : end;
        List<Vec3> path = lead.route();
        if (path.isEmpty()) {
            // Pre-route saves store the two anchors and the original hanging curve.
            var displayShape = new WireMap.Lead(lead.start(),lead.end(),lead.domain(),lead.owner(),lead.paid(),a,b);
            var sampled = new ArrayList<Vec3>();
            sampled.add(CableGeometry.plugTip(lead.start(),a));
            for (int i=1; i<PatchShape.SEGMENTS; i++) sampled.add(PatchShape.point(displayShape,i));
            sampled.add(CableGeometry.plugTip(lead.end(),b));
            path = sampled;
        } else if (a != lead.startAnchor() || b != lead.endAnchor()) {
            // Re-seat only the visible ends. Keep the player's saved bends and cable cost.
            var adjusted = new ArrayList<>(path);
            if (a != lead.startAnchor()) adjusted.set(0,CableGeometry.plugTip(lead.start(),a));
            if (b != lead.endAnchor()) adjusted.set(adjusted.size()-1,CableGeometry.plugTip(lead.end(),b));
            path = adjusted;
        }
        var startFace=PortGeometry.face(lead.start(),a);
        var endFace=PortGeometry.face(lead.end(),b);
        if(!lead.route().isEmpty() && (lead.path()==null || lead.path().tray==TrayRouting.EMPTY)){
            path=socketApproach(level,lead.kind(),lead.start(),path,startFace);
            path=socketApproach(level,lead.kind(),lead.end(),path.reversed(),endFace).reversed();
        }
        var result = new CableSections(path,lead.kind(),startFace,endFace,lead,start,end);
        cache.put(lead,result);
        return result;
    }

    private static List<Vec3> socketApproach(ServerLevel level,CableKind kind,WireMap.Port port,List<Vec3> path,Direction face){
        if(kind.domain==CableRoutes.Domain.NETWORK && CableTerrain.loaded(level,port.pos())
                && level.getBlockState(port.pos()).getBlock() instanceof NetworkSwitchBlock block && block.freestanding()){
            return floorSwitchApproach(path,face,kind.radius,
                    curve->CableGeometry.hit(level,curve,kind.radius,false)==null);
        }
        return path;
    }

    static List<Vec3> floorSwitchApproach(List<Vec3> path,Direction face,double radius,
                                          java.util.function.Predicate<List<Vec3>> clear){
        if(!face.getAxis().isHorizontal() || path.size()<3)return path;
        var tip=path.getFirst();
        var outward=PortGeometry.normal(face);
        double floorY=Math.floor(tip.y)+radius+.012;
        if(tip.y-floorY<.035 || tip.y-floorY>.25)return path;

        // Use the existing straight stem; rounding and route subdivision can put several points on it.
        var exit=tip;
        for(int i=1;i<path.size();i++){
            var offset=path.get(i).subtract(tip);
            double distance=offset.dot(outward);
            if(distance<=0 || offset.subtract(outward.scale(distance)).lengthSqr()>1e-8)break;
            exit=tip.add(outward.scale(Math.min(.22,distance)));
        }
        if(exit.distanceToSqr(tip)<.0025)return path;

        for(int i=1;i+1<path.size();i++){
            var ground=path.get(i);
            if(ground.distanceTo(tip)>1.25)return path;
            if(Math.abs(ground.y-floorY)>.018)continue;
            var delta=path.get(i+1).subtract(ground);
            if(Math.abs(delta.y)>1e-5 || delta.horizontalDistance()<1e-5)continue;
            var tangent=delta.normalize();
            if(tangent.dot(outward)<-.05)continue;

            // Accumulate the flat run across saved samples, stopping before its next turn.
            int end=i+1;
            while(end+1<path.size() && path.get(end).distanceTo(ground)<1.6){
                var step=path.get(end+1).subtract(path.get(end));
                if(Math.abs(step.y)>1e-5 || step.normalize().dot(tangent)<.99999)break;
                end++;
            }
            double reach=Math.min(1.6,ground.distanceTo(path.get(end))*.95);
            if(reach<.55)continue;
            var join=ground.add(tangent.scale(reach));
            double distance=join.subtract(exit).horizontalDistance();
            if(distance<.65 || join.subtract(exit).dot(outward)<.12)continue;
            var first=exit.add(outward.scale(Math.min(distance/3,.5)));
            var last=join.subtract(tangent.scale(reach/3));
            var curve=new ArrayList<Vec3>();
            curve.add(exit);
            for(int sample=1;sample<=24;sample++){
                double t=sample/24d;
                var a=exit.lerp(first,t);
                var b=first.lerp(last,t);
                var c=last.lerp(join,t);
                curve.add(a.lerp(b,t).lerp(b.lerp(c,t),t));
            }
            if(!clear.test(curve))return path;
            int next=i+1;
            while(next<end && path.get(next).subtract(ground).dot(tangent)<=reach)next++;
            var result=new ArrayList<Vec3>();
            result.add(tip);
            result.addAll(curve);
            result.addAll(path.subList(next,path.size()));
            return List.copyOf(result);
        }
        return path;
    }

    private static int displayAnchor(ServerLevel level,WireMap.Lead lead,WireMap.Port port,int saved,int known) {
        if (known >= 0 || !CableTerrain.loaded(level,port.pos())) return known;
        var state = level.getBlockState(port.pos());
        boolean broadcast = state.getBlock() instanceof BroadcastHubBlock;
        if (broadcast || !lead.route().isEmpty()) {
            if ((!port.physical() && !port.power() && !broadcast) || !PortGeometry.installedAnchor(state,port,saved)) return saved;
        }
        if (port.physical() && !LegacySockets.allows(state,port.face(),lead.domain())) return saved;
        int current = CableGeometry.socketAnchor(state,port);
        return current < 0 ? saved : current;
    }

    boolean allowed(ServerLevel level, UUID actor, Map<Long,Boolean> decisions) {
        for (var p : claimChunks) {
            long key = (long)(p.getX() >> 4) << 32 | Integer.toUnsignedLong(p.getZ() >> 4);
            if (!decisions.computeIfAbsent(key, ignored -> AccessPolicy.passiveRouteAllowed(level,p,actor))) return false;
        }
        return true;
    }

    static void clear() { WORLDS.clear(); }
}
