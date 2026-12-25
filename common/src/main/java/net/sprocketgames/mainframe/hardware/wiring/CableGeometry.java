package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.mainframe.manufacturing.MachineAttachment;

/** World-space centre lines shared by the placement preview, collision test and saved run. */
final class CableGeometry {
    static final int MAX_POINTS = 8192;
    static final double PLUG = .75 / 16;
    private static final double SAMPLE = .20;
    private static final double GAP = .012;

    record Pin(Vec3 position, Direction face, List<Vec3> approach,int guide) {
        Pin(Vec3 position, Direction face,List<Vec3> approach){this(position,face,approach,0);}
        Pin(Vec3 position, Direction face) { this(position, face, List.of()); }
        Pin { approach = List.copyOf(approach); }
    }
    record Plan(List<Vec3> points, double length, BlockPos blocked, int blockedSegment, String error, List<Vec3> leg,
                List<List<Vec3>> visible) {
        Plan(List<Vec3> points,double length,BlockPos blocked,int blockedSegment,String error,List<Vec3> leg){
            this(points,length,blocked,blockedSegment,error,leg,List.of());
        }
    }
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
    static Vec3 attachmentSocket(BlockState state,Direction rear,boolean power) {
        return attachmentSocket(state,rear,power,MachineAttachment.powerSocket(state));
    }
    static Vec3 previousAttachmentNetworkSocket(BlockState state,Direction rear) {
        return attachmentSocket(state,rear,false,true);
    }
    private static Vec3 attachmentSocket(BlockState state,Direction rear,boolean power,boolean offsetNetwork) {
        return attachmentSocket(rear,rear==Direction.UP?MachineAttachment.mountedTop(state):null,power,offsetNetwork);
    }
    static Vec3 attachmentSocket(Direction rear,Direction top,boolean power,boolean offsetNetwork) {
        double side=power?-4.5:offsetNetwork?4.5:0;
        if(rear==Direction.UP){
            return new Vec3(.5,1,.5).add(PortGeometry.normal(top).scale(4.5/16))
                    .add(PortGeometry.normal(top.getCounterClockWise()).scale(side/16));
        }
        if(side==0)return fabricationNetworkSocket(rear);
        var networkSide=rear.getAxis().isHorizontal()?JackFixtureBlock.right(rear):PortGeometry.normal(Direction.WEST);
        return fabricationNetworkSocket(rear).add(networkSide.scale(side/16));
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
    // Each saved approach ends at a pin the server has already accepted.
    static Plan pinned(CableDraft draft){
        var points=new ArrayList<Vec3>();
        Pin previous=null;
        for(var pin:draft.pins()){
            appendLeg(points,pin.approach(),previous);
            previous=pin;
        }
        finishClip(points,previous);
        var path=List.copyOf(points);
        var tray=TrayRouting.of(path,GuidedRoute.guides(draft.pins()));
        var visible=tray.visible(path);
        // A tray chain ends inside the casing. Show a short jacket at the clicked
        // exit until the next span determines the actual opening and slot.
        var pins=draft.pins();
        if(pins.size()>=2 && GuidedRoute.tray(previous) && GuidedRoute.tray(pins.get(pins.size()-2))
                && path.size()>=2 && GuidedRoute.towards(previous.position(),path.get(path.size()-2))!=previous.face()){
            var centre=previous.position();
            var mouth=TrayRouting.mouth(centre,previous.face(),0);
            var runs=new ArrayList<>(visible);
            runs.add(List.of(mouth,GuidedRoute.outside(mouth,previous.face())));
            visible=List.copyOf(runs);
        }
        return new Plan(path,length(path),null,-1,"",List.of(),visible);
    }

    static Plan plan(Level world,CableDraft draft,WireMap.Port destination,Pin free) {
        return plan(world,draft.kind(),draft.start(),draft.pins(),destination,free,CableTerrain.get(world,draft),true);
    }
    private static Plan plan(Level world,CableKind kind,WireMap.Port start,List<Pin> pins,WireMap.Port destination,Pin free,CableTerrain terrain,boolean avoidCables) {
        if(free!=null && !GuidedRoute.guided(free) && free.face()!=Direction.UP)return failed("floor_only");
        var controls = new ArrayList<Vec3>();
        Pin previous=null;
        for(Pin pin:pins){
            appendLeg(controls,pin.approach,previous);
            previous=pin;
        }
        if (destination != null && !CableTerrain.loaded(world,destination.pos())) return failed("unavailable_route");
        if (destination != null && kind.domain == CableRoutes.Domain.POWER) {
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
            finishClip(controls,previous);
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
            var points=avoid(server,plan.points(),kind,pos->CableTerrain.shape(world,pos,terrain));
            if(points==null)return new Plan(plan.points(),plan.length(),null,-1,"cable_blocked",List.of());
            double distance=length(points);
            return new Plan(points,distance,null,-1,distance>kind.range?"out_of_range":"",points);
        }
        var from = routedExit(a,forward);
        var to = routedExit(end,back);
        boolean guided=GuidedRoute.guided(previous) || GuidedRoute.guided(free);
        var guides=GuidedRoute.guides(pins);
        List<Vec3> routed;
        if(GuidedRoute.tray(previous) && GuidedRoute.tray(free)){
            var origin=BlockPos.containing(a);
            var target=BlockPos.containing(end);
            var chain=GuidedRoute.chain(world,origin,target,guides.keySet(),kind.range,true);
            if(chain.isEmpty()){
                return failed(GuidedRoute.chain(world,origin,target,guides.keySet(),kind.range,false).isEmpty()
                        ?"tray_path":"tray_full");
            }
            if(chain.size()<2)return failed("tray_path");
            for(var pos:chain)guides.put(pos,4);
            routed=chain.stream().map(BlockPos::getCenter).toList();
        }else if(guided){
            if(GuidedRoute.guided(free)){
                var pos=BlockPos.containing(end);
                int code=GuidedRoute.membership(free);
                if(GuidedRoute.clip(free) && ((guides.getOrDefault(pos,0)&code&ClipGrid.MASK)!=0
                        || !GuidedRoute.available(world,pos,code)))return failed("clip_busy");
                if(GuidedRoute.tray(free) && guides.containsKey(pos))return failed("tray_path");
                guides.merge(pos,code,(x,y)->x|y);
            }
            if(GuidedRoute.tray(previous) || GuidedRoute.tray(free)){
                boolean entering=GuidedRoute.tray(free);
                var centre=entering?end:a;
                var face=entering?free.face:GuidedRoute.towards(a,to);
                var pos=BlockPos.containing(centre);
                if(!GuidedRoute.available(world,pos,4))return failed("tray_full");
                if(!entering && controls.size()>1 && GuidedRoute.towards(a,controls.get(controls.size()-2))==face)
                    return failed("tray_path");
                var choices=TrayRouting.choices(world,centre,face,entering?from:to);
                if(choices.isEmpty())return failed("tray_opening_full");
                Plan firstFailure=null;
                // Try every straight approach first. Only divert the new exposed span,
                // never a paid lead, a pinned bend or the reserved slot inside a tray.
                for(int pass=0;pass<(avoidCables?2:1);pass++)for(var mouth:choices){
                    var approach=GuidedRoute.leg(world,previous,free,a,from,to,end,kind,mouth);
                    if(pass==1){
                        if(!(world instanceof net.minecraft.server.level.ServerLevel server))return firstFailure;
                        var exposed=TrayRouting.approach(approach,entering);
                        var tray=TrayRouting.of(approach,guides);
                        var diverted=avoid(server,exposed,kind,cell->cell.equals(pos)
                                ?tray.shell(cell,guides):GuidedRoute.shape(world,cell,guides.get(cell),terrain));
                        if(diverted==null || diverted==exposed)continue;
                        approach=TrayRouting.withCentre(diverted,centre,entering);
                    }
                    var result=finish(world,kind,new ArrayList<>(controls),previous,free,terrain,avoidCables,guides,approach);
                    if(result.error().isEmpty())return result;
                    if(firstFailure==null)firstFailure=result;
                    if(!result.error().equals("cable_blocked") && !result.error().equals("hits_wall")
                            && !result.error().equals("out_of_range"))return firstFailure;
                }
                return firstFailure;
            }
            routed=GuidedRoute.leg(world,previous,free,a,from,to,end,kind,null);
        }else{
            var startLane=initial?bank(startState,start,a,forward):null;
            var endLane=destination==null?null:bank(world.getBlockState(destination.pos()),destination,end,back);
            if(startLane!=null)from=startLane;
            if(endLane!=null)to=endLane;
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
                Function<BlockPos,VoxelShape> shape=pos->CableTerrain.shape(world,pos,terrain);
                if(initial && forward.y==0 && avoidDrop(kind,leg,forward,shape))startLane=null;
                if(destination!=null && back.y==0){
                    leg.add(to);
                    leg.add(end);
                    var approach=initial?leg.subList(2,leg.size()):leg;
                    if(avoidDrop(kind,approach.reversed(),back,shape))endLane=null;
                    leg.removeLast();
                    leg.removeLast();
                }
            }
            add(leg,to);
            add(leg,end);
            if(startLane!=null)bankBend(leg,forward);
            if(endLane!=null)bankBend(leg.reversed(),back);
            routed = roundFloor(leg,initial && forward.y==0,destination!=null && back.y==0);
        }
        return finish(world,kind,controls,previous,free,terrain,avoidCables,guides,routed);
    }

    private static Plan finish(Level world,CableKind kind,ArrayList<Vec3> controls,Pin previous,Pin free,
                               CableTerrain terrain,boolean avoidCables,Map<BlockPos,Integer> guides,List<Vec3> routed){
        String fault=GuidedRoute.fault(world,guides,free);
        if(!fault.isEmpty())return failed(fault);
        Function<BlockPos,VoxelShape> shapeAt=pos->GuidedRoute.shape(world,pos,guides.get(pos),terrain);
        // Only the new span may move. Clips fix its ends, while tray openings fix the approach.
        boolean checkWires=avoidCables && !GuidedRoute.tray(previous) && !GuidedRoute.tray(free)
                && world instanceof net.minecraft.server.level.ServerLevel;
        boolean floorRun=!GuidedRoute.guided(previous) && !GuidedRoute.guided(free);
        var blocked=floorRun || checkWires?hit(routed,kind.radius,false,shapeAt):null;
        if(floorRun && blocked!=null && !blocked.unloaded()){
            var bypass=floorBypass(routed,blocked,kind.radius,shapeAt);
            if(bypass!=null){
                routed=bypass;
                blocked=hit(routed,kind.radius,false,shapeAt);
            }
        }
        if(checkWires && blocked==null && world instanceof net.minecraft.server.level.ServerLevel server){
            var detour=avoid(server,routed,kind,shapeAt);
            if(detour==null)return new Plan(routed,length(routed),null,-1,"cable_blocked",List.of());
            routed=detour;
        }
        appendLeg(controls,routed,previous);
        finishClip(controls,free);
        var points = List.copyOf(controls);
        double distance = length(points);
        if (points.size()>MAX_POINTS) return failed("too_many_bends");
        var tray=TrayRouting.of(points,guides);
        var issue=tray.validate(world);
        if(!issue.isEmpty())return failed(issue);
        if(previous!=null || GuidedRoute.guided(free)){
            for(var exposed:tray.runs(points,false)){
                if(tray!=TrayRouting.EMPTY && hit(exposed,kind.radius,false,pos->tray.shell(pos,guides))!=null)
                    return failed("hits_wall");
                if(avoidCables && world instanceof net.minecraft.server.level.ServerLevel server
                        && CableAvoidance.route(server,exposed,kind.radius,candidate->false,point->false,false)==null)
                    return new Plan(points,distance,null,-1,"cable_blocked",List.of(),tray.visible(points));
            }
        }
        var collision = hit(points,kind.radius,false,shapeAt);
        String reason = distance>kind.range+1e-7 ? "out_of_range" : collision==null?"":collision.unloaded?"unavailable_route":"hits_wall";
        return new Plan(points,distance,collision==null?null:collision.pos,collision==null?-1:collision.segment,reason,routed,
                tray.visible(points));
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
    private static List<Vec3> avoid(net.minecraft.server.level.ServerLevel world,List<Vec3> points,CableKind kind,
                                    Function<BlockPos,VoxelShape> shapeAt) {
        return CableAvoidance.route(world,points,kind.radius,
                candidate -> hit(candidate,kind.radius,false,shapeAt)==null,
                point -> point.y-floor(point.x,point.z,point.y,point.y-kind.radius-.04,shapeAt)<=kind.radius+.04,true);
    }

    static void appendLeg(List<Vec3> combined,List<Vec3> leg,Pin previous) {
        if(GuidedRoute.tray(previous)){
            for(var point:leg)add(combined,point);
            return;
        }
        int skip = 0;
        if(combined.size()>1 && leg.size()>1 && combined.getLast().distanceToSqr(leg.getFirst())<1e-12){
            var pivot=combined.removeLast();
            var before=combined.getLast();
            var after=leg.get(1);
            if(GuidedRoute.clip(previous))threadClip(combined,before,pivot,after,previous.face());
            else for(var point:round(List.of(before,pivot,after))) add(combined,point);
            // curve ends at the tangent point. Keep the following clip as the next pivot.
            skip=1;
        }
        for(int i=skip;i<leg.size();i++) add(combined,leg.get(i));
    }
    // The free end has no outgoing leg yet. Keep the original approach on the
    // draft so adding a bend can fit both sides of the clip together.
    private static void finishClip(List<Vec3> path,Pin pin){
        if(!GuidedRoute.clip(pin) || path.size()<2)return;
        var pivot=path.removeLast();
        threadClip(path,path.getLast(),pivot,null,pin.face());
    }

    // A steep drop or a tight return can cut through the strap even when the
    // midpoint clears it. Ease onto a straight section parallel to the mount.
    private static void threadClip(List<Vec3> path,Vec3 before,Vec3 pivot,Vec3 after,Direction face){
        var normal=PortGeometry.normal(face);
        var in=pivot.subtract(before).normalize();
        var out=after==null?in:after.subtract(pivot).normalize();
        var flat=ClipGrid.planar(in,normal).add(ClipGrid.planar(out,normal));
        boolean steep=Math.max(Math.abs(in.dot(normal)),Math.abs(out.dot(normal)))>=.30;
        if((steep || in.dot(out)<=-.5) && flat.lengthSqr()>1e-6
                && before.distanceTo(pivot)>=.20 && (after==null || after.distanceTo(pivot)>=.20)){
            var axis=flat.normalize();
            clipArm(path,pivot,before,axis.scale(-1),true);
            add(path,pivot);
            if(after!=null)clipArm(path,pivot,after,axis,false);
        }else if(after==null || in.distanceTo(out)<.001)add(path,pivot);
        else curve(path,before,pivot,after,ClipGrid.trim(face,in,out),.66);
    }

    private static void clipArm(List<Vec3> path,Vec3 centre,Vec3 end,Vec3 axis,boolean incoming){
        var delta=end.subtract(centre);
        double reach=Math.min(.38,delta.length()*.7);
        var outside=delta.normalize().scale(reach);
        // The half-width of the strap is .6 model pixels and the jacket radius is .5.
        var a=centre.add(axis.scale(1.25/16));
        var b=a.add(axis.scale(reach*.45));
        var c=centre.add(outside.scale(.62));
        var d=centre.add(outside);
        for(int i=0;i<=10;i++){
            double t=(incoming?10-i:i)/10d;
            var mid=b.lerp(c,t);
            add(path,a.lerp(b,t).lerp(mid,t).lerp(mid.lerp(c.lerp(d,t),t),t));
        }
    }

    private static Vec3 bank(BlockState state,WireMap.Port port,Vec3 tip,Vec3 normal){
        if(normal.y!=0 || !port.jack() || !(state.getBlock() instanceof JackFixtureBlock block))return null;
        int jack=port.power()?(port.index()-WireMap.Port.POWER)%4:port.jackIndex();
        return block.floorExit(state,jack,tip,normal);
    }

    // Rank only sockets in the same column, regardless of their port IDs.
    static Vec3 bankExit(Vec3 tip,Vec3 normal,double[][] ports,int jack){
        int row=0,count=0;
        for(var port:ports){
            if(port[0]!=ports[jack][0])continue;
            count++;
            if(port[1]<ports[jack][1])row++;
        }
        if(count<2)return null;
        var side=new Vec3(-normal.z,0,normal.x);
        // Four cable lanes fit the advanced switch's 4.5 pixel column pitch.
        return tip.add(normal.scale(.16+.09*row)).add(side.scale((row-(count-1)*.5)*4.5/64));
    }

    // Keep the plug and vertical run in the socket plane. Ease into the
    // separate floor lanes only at the foot of the drop.
    static void bankBend(List<Vec3> leg,Vec3 normal){
        if(leg.size()<3)return;
        var tip=leg.getFirst();
        var lane=leg.get(1);
        var foot=leg.get(2);
        if(lane.y-foot.y<.16 || Math.hypot(lane.x-foot.x,lane.z-foot.z)>1e-6)return;
        var straight=tip.add(normal.scale(lane.subtract(tip).dot(normal)));
        leg.set(1,straight);
        double span=Math.min(.55,(lane.y-foot.y)*.65);
        // Ease sideways before the floor fillet, with vertical tangents at both ends.
        var upper=new Vec3(straight.x,foot.y+span,straight.z);
        for(int k=0;k<=3;k++){
            double t=k/3d;
            var p=upper.lerp(foot,t*t*(3-2*t));
            leg.add(2+k,new Vec3(p.x,foot.y+span*(1-.68*t),p.z));
        }
    }

    static Vec3 routedExit(Vec3 tip,Vec3 outward) {
        return tip.add(outward.scale(outward.y==1?.055:.22));
    }
    // A short vertical segment between two fillets produces a step under low side sockets.
    // Use the flat tread beyond the plug for a shallow descent, leaving risers and pins fixed.
    static List<Vec3> roundFloor(List<Vec3> leg,boolean start,boolean end){
        var line=simplify(leg);
        if(line.size()<4 || !start && !end)return round(line);
        var shaped=new ArrayList<>(line);
        if(start)settle(line,shaped);
        if(end)settle(line.reversed(),shaped.reversed());
        return round(shaped);
    }
    private static void settle(List<Vec3> line,List<Vec3> shaped){
        var exit=line.get(1);
        var floor=line.get(2);
        var next=line.get(3);
        double drop=exit.y-floor.y;
        if(drop<=0 || drop>.25 || Math.abs(next.y-floor.y)>1e-6
                || Math.hypot(exit.x-floor.x,exit.z-floor.z)>1e-6)return;
        double span=floor.distanceTo(next);
        if(span<1e-6)return;
        // Read the original span at both ends so reversing the route gives the same profile.
        double run=Math.min(span*.4,Math.max(.32,drop*5));
        shaped.set(2,floor.lerp(next,run/span));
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

    // Try only the socket end of the span. A pin fixes the floor run, not the
    // horizontal position at which the cable must rise to the plug.
    static boolean avoidDrop(CableKind kind,List<Vec3> leg,Vec3 normal,Function<BlockPos,VoxelShape> shape){
        if(leg.size()<3)return false;
        var tip=leg.getFirst();
        var exit=leg.get(1);
        int join=2;
        while(join+1<leg.size() && join<12){
            var p=leg.get(join);
            if(Math.hypot(p.x-exit.x,p.z-exit.z)>=1.6)break;
            var next=leg.get(join+1);
            if(next.y>p.y+.65 && Math.hypot(next.x-p.x,next.z-p.z)<1e-6)break;
            join++;
        }
        var anchor=leg.get(join);
        var obstruction=hit(round(simplify(leg.subList(0,join+1))),kind.radius,false,shape);
        if(obstruction==null || obstruction.unloaded())return false;
        var side=new Vec3(-normal.z,0,normal.x);
        if(anchor.subtract(exit).dot(side)<0)side=side.scale(-1);
        var cache=new HashMap<BlockPos,VoxelShape>();
        Function<BlockPos,VoxelShape> local=p->cache.computeIfAbsent(p.immutable(),shape);
        for(double offset:new double[]{.25,.4,.6,.85,1.1}){
            for(var direction:List.of(normal,side,side.scale(-1))){
                var bend=exit.add(direction.scale(offset));
                var candidate=new ArrayList<>(List.of(tip,exit,bend));
                if(!floorLeg(kind,candidate,bend,anchor,local,false,false))continue;
                add(candidate,anchor);
                var line=simplify(candidate);
                if(hit(round(line),kind.radius,false,local)!=null)continue;
                leg.subList(0,join+1).clear();
                leg.addAll(0,line);
                return true;
            }
        }
        return false;
    }

    // Replace only the straight floor segment at the obstruction. Test both
    // sides before considering a step over the actual collision shape.
    static List<Vec3> floorBypass(List<Vec3> path,Hit blocked,double radius,Function<BlockPos,VoxelShape> shape){
        int i=blocked.segment();
        var a=path.get(i);
        var b=path.get(i+1);
        if(Math.abs(a.y-b.y)>1e-6 || a.distanceTo(b)<.6)return null;
        var forward=b.subtract(a).normalize();
        var side=new Vec3(-forward.z,0,forward.x);
        var box=shape.apply(blocked.pos()).bounds().move(blocked.pos());
        var centre=box.getCenter().subtract(a);
        double along=centre.dot(forward), across=centre.dot(side);
        double half=(Math.abs(forward.x)*box.getXsize()+Math.abs(forward.z)*box.getZsize())*.5;
        double width=(Math.abs(side.x)*box.getXsize()+Math.abs(side.z)*box.getZsize())*.5;
        // Leave the full .24 fillet and jacket outside each vertical face.
        double before=along-half-.28, after=along+half+.28;
        if(before<=0 || after>=a.distanceTo(b))return null;
        var entry=a.add(forward.scale(before));
        var exit=a.add(forward.scale(after));
        if(!supported(entry,radius,shape) || !supported(exit,radius,shape))return null;
        double near=across>=0?-1:1;
        for(double sign:new double[]{near,-near,0}){
            Vec3 shift;
            if(sign==0){
                double rise=box.maxY+radius+GAP-a.y;
                if(rise<=0 || rise>1.000001)continue;
                shift=new Vec3(0,rise,0);
            }else{
                shift=side.scale(across+sign*(width+.18));
                if(shift.length()>1.25)continue;
            }
            double ramp=sign==0?0:Math.min(1.2,shift.length()*1.6);
            var approach=entry.subtract(forward.scale(Math.min(ramp,before*.85)));
            var departure=exit.add(forward.scale(Math.min(ramp,(a.distanceTo(b)-after)*.85)));
            var bend=round(List.of(a,approach,entry.add(shift),exit.add(shift),departure,b));
            if(hit(bend,radius,false,shape)!=null)continue;
            if(sign!=0){
                boolean grounded=true;
                for(int j=1;j<bend.size() && grounded;j++){
                    var p=bend.get(j-1);
                    var q=bend.get(j);
                    if(j==1 || j==bend.size()-1)continue;
                    int n=Math.max(1,(int)Math.ceil(p.distanceTo(q)/SAMPLE));
                    for(int k=0;k<=n;k++)if(!supported(p.lerp(q,k/(double)n),radius,shape)){grounded=false;break;}
                }
                if(!grounded)continue;
            }
            var result=new ArrayList<>(path.subList(0,i));
            result.addAll(bend);
            result.addAll(path.subList(i+2,path.size()));
            return List.copyOf(result);
        }
        return null;
    }

    private static boolean supported(Vec3 p,double radius,Function<BlockPos,VoxelShape> shape){
        double y=floor(p.x,p.z,p.y,p.y-radius-.05,shape);
        return p.y-y<=radius+.05;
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
        for(int i=1;i<input.size()-1;i++)
            curve(result,input.get(i-1),input.get(i),input.get(i+1),.24,.42);
        add(result,input.getLast());
        return List.copyOf(result);
    }
    private static void curve(List<Vec3> result,Vec3 previous,Vec3 pivot,Vec3 next,double limit,double fraction){
        var before=previous.subtract(pivot);var after=next.subtract(pivot);
        double trim=Math.min(limit,Math.min(before.length(),after.length())*fraction);
        var a=pivot.add(before.normalize().scale(trim));var b=pivot.add(after.normalize().scale(trim));
        add(result,a);
        for(int j=1;j<=6;j++){
            double t=j/6d;
            add(result,a.lerp(pivot,t).lerp(pivot.lerp(b,t),t));
        }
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
