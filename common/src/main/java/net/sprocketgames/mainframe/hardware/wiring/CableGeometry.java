package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.VoxelShape;

/** World-space centre lines shared by the placement preview, collision test and saved run. */
final class CableGeometry {
    static final int MAX_POINTS = 8192;
    static final double PLUG = .75 / 16;
    private static final double SAMPLE = .20;
    private static final double GAP = .012;

    record Pin(Vec3 position, Direction face, List<Vec3> approach) {
        Pin(Vec3 position, Direction face) { this(position, face, List.of()); }
        Pin { approach = List.copyOf(approach); }
    }
    record Plan(List<Vec3> points, double length, BlockPos blocked, int blockedSegment, String error, List<Vec3> leg) {}
    private CableGeometry() {}

    static int socketAnchor(BlockState state, WireMap.Port port) {
        if (port.power() || !(state.getBlock() instanceof net.sprocketgames.mainframe.manufacturing.MachineBlock))
            return PortGeometry.anchor(state,port);
        if (!port.physical() || port.face()!=CableRoutes.back(state)) return -1;
        Direction face = CableRoutes.back(state);
        return PortGeometry.pack(fabricationNetworkSocket(face),face);
    }
    static Vec3 fabricationNetworkSocket(Direction rear) {
        var up=rear.getAxis().isHorizontal()?Direction.UP:rear==Direction.UP?Direction.NORTH:Direction.SOUTH;
        return new Vec3(.5,.5,.5).add(PortGeometry.normal(rear).scale(.5))
                .add(PortGeometry.normal(up).scale(4.5/16));
    }
    static Vec3 machineSocket(Direction rear, boolean power) {
        var up = rear.getAxis().isHorizontal() ? Direction.UP : rear == Direction.UP ? Direction.NORTH : Direction.SOUTH;
        return new Vec3(.5,.5,.5).add(PortGeometry.normal(rear).scale(.5))
                .add(PortGeometry.normal(up).scale(4.5/16))
                .add(JackFixtureBlock.right(rear).scale((power ? -4.5 : 4.5)/16));
    }
    static Vec3 plugTip(BlockState state, WireMap.Port port) {
        return plugTip(port,socketAnchor(state,port));
    }
    static Vec3 plugTip(WireMap.Port port,int anchor) {
        return PortGeometry.tip(port,anchor).add(PortGeometry.normal(PortGeometry.face(port,anchor)).scale(PLUG));
    }
    static Pin pin(BlockHitResult hit,CableKind kind) {
        var hitPoint=hit.getLocation();
        var snapped=new Vec3(Math.rint(hitPoint.x*4096)/4096,Math.rint(hitPoint.y*4096)/4096,Math.rint(hitPoint.z*4096)/4096);
        return new Pin(snapped.add(PortGeometry.normal(hit.getDirection()).scale(kind.radius+GAP)),hit.getDirection());
    }

    static Plan plan(Level world,CableKind kind,WireMap.Port start,List<Pin> pins,WireMap.Port destination,Pin free) {
        return plan(world,kind,start,pins,destination,free,null,false);
    }
    static Plan plan(Level world,CableDraft draft,WireMap.Port destination,Pin free) {
        return plan(world,draft.kind(),draft.start(),draft.pins(),destination,free,CableTerrain.get(world,draft),true);
    }
    private static Plan plan(Level world,CableKind kind,WireMap.Port start,List<Pin> pins,WireMap.Port destination,Pin free,CableTerrain terrain,boolean avoidCables) {
        var controls = new ArrayList<Vec3>();
        for (Pin pin : pins) appendLeg(controls,pin.approach);
        if (destination != null && !CableTerrain.loaded(world,destination.pos())) return failed("unavailable_route");
        if (destination != null && kind == CableKind.POWER) {
            var origin = CableTerrain.loaded(world,start.pos()) ? world.getBlockState(start.pos()) : terrain==null ? null : terrain.origin();
            if (origin == null || !PowerSockets.compatible(origin,start,world.getBlockState(destination.pos()),destination))
                return failed("power_direction");
            if(world instanceof net.minecraft.server.level.ServerLevel server){
                String fault=PowerSockets.connectionFault(server,start,destination);
                if(!fault.isEmpty())return failed(fault);
            }
        }
        if(destination!=null && kind.domain==CableRoutes.Domain.NETWORK){
            var origin=CableTerrain.loaded(world,start.pos())?world.getBlockState(start.pos()):terrain==null?null:terrain.origin();
            if(origin==null)return failed("unavailable_route");
            var originId=CableRoutes.id(origin);
            var target=world.getBlockState(destination.pos());
            var targetId=CableRoutes.id(target);
            String error=origin.getBlock() instanceof BroadcastHubBlock ? LegacySockets.hubConnection(JackFixtureBlock.front(origin),start.index(),targetId):
                    target.getBlock() instanceof BroadcastHubBlock ? LegacySockets.hubConnection(JackFixtureBlock.front(target),destination.index(),originId):"";
            if(!error.isEmpty())return failed(error);
        }
        BlockState startState=null;
        if(controls.isEmpty()){
            if(CableTerrain.loaded(world,start.pos()))startState=world.getBlockState(start.pos());
            else if(terrain!=null)startState=terrain.origin();
            if(startState==null || socketAnchor(startState,start)<0 || !CableRoutes.endpoint(startState,kind.domain))
                return failed("unavailable_route");
        }
        Vec3 first = controls.isEmpty() ? plugTip(startState,start) : controls.getFirst();
        Vec3 end = destination == null ? (free == null ? null : free.position) : plugTip(world.getBlockState(destination.pos()),destination);
        if (end == null) {
            var approved = controls.isEmpty()?List.of(first):List.copyOf(controls);
            return new Plan(approved,length(approved),null,-1,"",List.of());
        }
        var leg = new ArrayList<Vec3>();
        boolean initial = controls.isEmpty();
        var a = initial ? first : pins.getLast().position;
        if (a.distanceTo(end)>kind.range+2) return new Plan(List.of(a,end),a.distanceTo(end),null,-1,"out_of_range",List.of());
        var forward = initial ? PortGeometry.normal(PortGeometry.face(start,socketAnchor(startState,start))) : Vec3.ZERO;
        var back = destination == null ? Vec3.ZERO : PortGeometry.normal(PortGeometry.face(destination,socketAnchor(world.getBlockState(destination.pos()),destination)));
        if(kind.patch()){
            var plan=patchPlan(world,kind,a,end,forward,back,terrain);
            if(!avoidCables || !plan.error().isEmpty() || !(world instanceof net.minecraft.server.level.ServerLevel server))return plan;
            var points=avoid(server,plan.points(),kind,terrain);
            if(points==null)return new Plan(plan.points(),plan.length(),null,-1,"cable_blocked",List.of());
            double distance=length(points);
            return new Plan(points,distance,null,-1,distance>kind.range?"out_of_range":"",points);
        }
        var from = routedExit(a,forward);
        var to = routedExit(end,back);
        add(leg,a);
        add(leg,from);
        boolean wallStart = !pins.isEmpty() && pins.getLast().face != Direction.UP;
        boolean wallEnd = free != null && free.face != Direction.UP && destination == null;
        boolean surfacePins = !pins.isEmpty() && destination==null && free!=null;
        boolean nearby = Math.hypot(to.x-from.x,to.z-from.z)<=1.6;
        boolean sameWall = wallStart && wallEnd && pins.getLast().face==free.face
                && Math.abs(to.subtract(from).dot(PortGeometry.normal(free.face)))<.03;
        if (surfacePins && (sameWall || nearby && wallStart && wallEnd)) {
            add(leg,to);
        } else if (surfacePins && nearby && (wallStart && to.y >= from.y-.05 || wallEnd && from.y >= to.y-.05)) {
            // Go around the outside of a ledge before crossing onto its upper surface.
            add(leg,wallStart?new Vec3(from.x,to.y,from.z):new Vec3(to.x,from.y,to.z));
        } else {
            if (!floorLeg(kind,leg,from,to,pos->CableTerrain.shape(world,pos,terrain),forward.y==1,back.y==1))
                return new Plan(List.copyOf(controls),length(controls),null,-1,"unavailable_route",List.of());
        }
        add(leg,to);
        add(leg,end);
        var routed = round(simplify(leg));
        if (avoidCables && world instanceof net.minecraft.server.level.ServerLevel server) {
            if (hit(world,routed,kind.radius,false,terrain)==null) {
                var detour = avoid(server,routed,kind,terrain);
                if (detour==null) return new Plan(routed,length(routed),null,-1,"cable_blocked",List.of());
                routed = detour;
            }
        }
        appendLeg(controls,routed);
        var points = List.copyOf(controls);
        double distance = length(points);
        if (points.size()>MAX_POINTS) return failed("too_many_bends");
        if (avoidCables && !pins.isEmpty() && world instanceof net.minecraft.server.level.ServerLevel server
                && CableAvoidance.route(server,points,kind.radius,candidate->false,point->false,false)==null)
            return new Plan(points,distance,null,-1,"cable_blocked",List.of());
        var collision = hit(world,points,kind.radius,false,terrain);
        String reason = distance>kind.range+1e-7 ? "out_of_range" : collision==null?"":collision.unloaded?"unavailable_route":"hits_wall";
        return new Plan(points,distance,collision==null?null:collision.pos,collision==null?-1:collision.segment,reason,routed);
    }

    private static Plan patchPlan(Level world,CableKind kind,Vec3 start,Vec3 end,Vec3 forward,Vec3 back,CableTerrain terrain){
        var shapes=new HashMap<BlockPos,VoxelShape>();
        return patchPlan(kind,start,end,forward,back,pos->{
            if(!shapes.containsKey(pos))shapes.put(pos.immutable(),CableTerrain.shape(world,pos,terrain));
            return shapes.get(pos);
        });
    }

    static Plan patchPlan(CableKind kind,Vec3 start,Vec3 end,Vec3 forward,Vec3 back,
                          Function<BlockPos,VoxelShape> shapeAt){
        Function<List<Vec3>,Hit> inspect=points->hit(points,kind.radius+.002,false,shapeAt);
        var route=PatchLeadCurve.hanging(start,end,forward,back,1);
        double distance=length(route);
        if(start.distanceTo(end)>kind.range)return new Plan(route,distance,null,-1,"out_of_range",List.of());
        var rearRoute=PatchLeadCurve.behindRow(start,end,forward,back,kind.range,path->inspect.apply(path)==null);
        if(rearRoute!=null)return new Plan(rearRoute,length(rearRoute),null,-1,"",rearRoute);
        var obstacle=inspect.apply(route);
        boolean withinReach=distance<=kind.range;
        if(obstacle==null && withinReach && PatchLeadCurve.smooth(route))
            return new Plan(route,distance,null,-1,"",route);
        List<Vec3> clear=null;
        for(double slack:new double[]{.8,.6,.4,.2,0}){
            var candidate=PatchLeadCurve.hanging(start,end,forward,back,slack);
            if(length(candidate)>kind.range)continue;
            withinReach=true;
            if(PatchLeadCurve.smooth(candidate) && inspect.apply(candidate)==null){clear=candidate;break;}
        }
        if(clear==null){
            for(double slack:new double[]{1,.6,.2,0}){
                var candidate=PatchLeadCurve.hanging(start,end,forward,back,slack,.025);
                if(length(candidate)>kind.range)continue;
                withinReach=true;
                if(PatchLeadCurve.smooth(candidate) && inspect.apply(candidate)==null){clear=candidate;break;}
            }
        }
        if(clear==null && obstacle!=null && !obstacle.unloaded){
            var shape=shapeAt.apply(obstacle.pos);
            if(shape!=null && !shape.isEmpty()){
                var bounds=shape.bounds().move(obstacle.pos).inflate(kind.radius+.024);
                clear=PatchLeadCurve.bypass(start,end,forward,back,bounds,kind.range,path->inspect.apply(path)==null);
            }
        }
        if(clear==null){
            String reason=obstacle==null?(withinReach?"hits_wall":"out_of_range"):
                    obstacle.unloaded?"unavailable_route":"hits_wall";
            return new Plan(route,distance,obstacle==null?null:obstacle.pos,obstacle==null?-1:obstacle.segment,reason,List.of());
        }
        var relaxed=PatchLeadCurve.relax(clear,kind.range,(p,q)->inspect.apply(List.of(p,q))==null);
        // Validate the exact polyline that is persisted and rendered.
        if(length(relaxed)<=kind.range && PatchLeadCurve.smooth(relaxed) && inspect.apply(relaxed)==null)clear=relaxed;
        return new Plan(clear,length(clear),null,-1,"",clear);
    }

    private static Plan failed(String reason) { return new Plan(List.of(),0,null,-1,reason,List.of()); }
    private static List<Vec3> avoid(net.minecraft.server.level.ServerLevel world,List<Vec3> points,CableKind kind,CableTerrain terrain) {
        return CableAvoidance.route(world,points,kind.radius,
                candidate -> hit(world,candidate,kind.radius,false,terrain)==null,
                point -> point.y-floor(world,point.x,point.z,point.y,point.y-kind.radius-.04,terrain)<=kind.radius+.04,true);
    }

    private static void appendLeg(List<Vec3> combined,List<Vec3> leg) {
        int skip = 0;
        if(combined.size()>1 && leg.size()>1 && combined.getLast().distanceToSqr(leg.getFirst())<1e-12){
            var pivot=combined.removeLast();
            var before=combined.getLast();
            var after=leg.get(1);
            for(var point:round(List.of(before,pivot,after))) add(combined,point);
            skip=2;
        }
        for(int i=skip;i<leg.size();i++) add(combined,leg.get(i));
    }
    static Vec3 routedExit(Vec3 tip,Vec3 outward) {
        return tip.add(outward.scale(outward.y==1?.055:.22));
    }
    static boolean floorLeg(CableKind kind,List<Vec3> leg,Vec3 from,Vec3 to,Function<BlockPos,VoxelShape> shape,
                            boolean topStart,boolean topEnd) {
        if(topEnd && !topStart){
            var reverse = new ArrayList<Vec3>();
            if(!floorLeg(kind,reverse,to,from,shape,true,false))return false;
            for(var point:reverse.reversed()) add(leg,point);
            return true;
        }
        int n=Math.max(2,(int)Math.ceil(Math.hypot(to.x-from.x,to.z-from.z)/SAMPLE));
        double[] heights=new double[n+1];
        double y=from.y;
        for(int i=0;i<=n;i++) {
            var p=from.lerp(to,i/(double)n);
            double top=floor(p.x,p.z,i==0?y+.04:y+.62,Math.min(from.y,to.y)-48,shape);
            if(!Double.isFinite(top))return false;
            heights[i]=y=top;
        }
        // Lift ahead of a stair riser and descend beyond its edge. Dilation leaves room for the jacket and fillet.
        for(int i=topStart?1:0;i<=(topEnd?n-1:n);i++){
            // The first sample on a tread can land almost a full sample beyond its
            // leading edge. A second sample of clearance accommodates that uncertainty,
            // the cable radius and the rounded shoulder at the top of each rise.
            double floor=heights[i];
            for(int j=Math.max(0,i-2);j<=Math.min(n,i+2);j++)floor=Math.max(floor,heights[j]);
            var p=from.lerp(to,i/(double)n);
            add(leg,new Vec3(p.x,floor+kind.radius+GAP,p.z));
        }
        return true;
    }

    private static double floor(Level world,double x,double z,double ceiling,double bottom,CableTerrain terrain){
        return floor(x,z,ceiling,bottom,pos->CableTerrain.shape(world,pos,terrain));
    }

    private static double floor(double x,double z,double ceiling,double bottom,Function<BlockPos,VoxelShape> shapeAt){
        for(int y=(int)Math.floor(ceiling);y>=Math.floor(bottom);y--){
            var at=BlockPos.containing(x,y,z);
            var shape=shapeAt.apply(at);
            if(shape==null)return Double.NaN;
            if(shape.isEmpty())continue;
            double localX=x-at.getX(),localZ=z-at.getZ(),best=Double.NEGATIVE_INFINITY;
            for(var box:shape.toAabbs()){
                if(localX>=box.minX && localX<=box.maxX && localZ>=box.minZ && localZ<=box.maxZ && y+box.maxY<=ceiling+.00001)
                    best=Math.max(best,y+box.maxY);
            }
            if(Double.isFinite(best))return best;
        }
        return Double.NaN;
    }
    private static void add(List<Vec3> out,Vec3 p){if(out.isEmpty() || out.getLast().distanceToSqr(p)>1e-12)out.add(p);}
    static List<Vec3> simplify(List<Vec3> raw){
        var out=new ArrayList<Vec3>();
        for(var p:raw){
            if(!out.isEmpty() && out.getLast().distanceToSqr(p)<1e-12)continue;
            if(out.size()>1){
                var pivot=out.getLast();
                var a=pivot.subtract(out.get(out.size()-2)).normalize();var b=p.subtract(pivot).normalize();
                if(a.dot(b)>1-1e-10)out.removeLast();
            }
            out.add(p);
        }
        return List.copyOf(out);
    }
    static List<Vec3> round(List<Vec3> input){
        if(input.size()<3)return input;
        var result=new ArrayList<Vec3>();add(result,input.getFirst());
        for(int i=1;i<input.size()-1;i++){
            var p=input.get(i);var before=input.get(i-1).subtract(p);var after=input.get(i+1).subtract(p);
            double trim=Math.min(.24,Math.min(before.length(),after.length())*.42);
            var a=p.add(before.normalize().scale(trim));var b=p.add(after.normalize().scale(trim));
            add(result,a);
            for(int j=1;j<=6;j++){double t=j/6d;add(result,a.lerp(p,t).lerp(p.lerp(b,t),t));}
        }
        add(result,input.getLast());
        return List.copyOf(result);
    }
    static double length(List<Vec3> points){
        double n=0;for(int i=1;i<points.size();i++)n+=points.get(i-1).distanceTo(points.get(i));return n;
    }
    private interface Visitor {boolean visit(BlockPos p,Vec3 a,Vec3 b,int index);}
    private static boolean walk(List<Vec3> points,double radius,Visitor visit){
        for(int i=1;i<points.size();i++){
            var start=points.get(i-1);var end=points.get(i);
            int count=Math.max(1,(int)Math.ceil(start.distanceTo(end)*2));
            var a=start;
            for(int j=1;j<=count;j++){
                var b=j==count?end:start.lerp(end,j/(double)count);
                for(var pos:BlockPos.betweenClosed(BlockPos.containing(Math.min(a.x,b.x)-radius,Math.min(a.y,b.y)-radius,Math.min(a.z,b.z)-radius),
                        BlockPos.containing(Math.max(a.x,b.x)+radius,Math.max(a.y,b.y)+radius,Math.max(a.z,b.z)+radius))){
                    if(!visit.visit(pos,a,b,i-1))return false;
                }
                a=b;
            }
        }
        return true;
    }
    static Set<BlockPos> cells(List<Vec3> points,double radius){
        var result=new LinkedHashSet<BlockPos>();walk(points,radius,(pos,a,b,i)->{result.add(pos.immutable());return true;});
        return Collections.unmodifiableSet(result);
    }
    record Hit(BlockPos pos,int segment,boolean unloaded){}
    static Hit hit(Level world,List<Vec3> points,double radius,boolean allowUnloaded){
        return hit(world,points,radius,allowUnloaded,null);
    }
    private static Hit hit(Level world,List<Vec3> points,double radius,boolean allowUnloaded,CableTerrain terrain){
        return hit(points,radius,allowUnloaded,pos->CableTerrain.shape(world,pos,terrain));
    }
    static Hit hit(List<Vec3> points,double radius,boolean allowUnloaded,
                           Function<BlockPos,VoxelShape> shapeAt){
        Hit[] first={null};
        walk(points,radius,(pos,a,b,index)->{
            var shape=shapeAt.apply(pos);
            if(shape==null){
                if(allowUnloaded)return true;
                first[0]=new Hit(pos.immutable(),index,true);return false;
            }
            var delta=b.subtract(a);
            boolean tip=index==0 || index==points.size()-2;
            // A straight plug exit has a flat end. Its radius is transverse to the cable.
            double x=tip && delta.y==0 && delta.z==0 && delta.x!=0?0:radius;
            double y=tip && delta.x==0 && delta.z==0 && delta.y!=0?0:radius;
            double z=tip && delta.x==0 && delta.y==0 && delta.z!=0?0:radius;
            for(var local:shape.toAabbs()){
                var box=local.move(pos).inflate(x,y,z);
                if(box.contains(a) || box.contains(b) || box.clip(a,b).isPresent()){
                    first[0]=new Hit(pos.immutable(),index,false);return false;
                }
            }
            return true;
        });
        return first[0];
    }
}
