package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.hardware.wiring.CableGeometry.Pin;

/** Trays use code 4. Codes 5 and 6 are retained for older runs. Clips are targeted by their individual mounting points. */
final class GuidedRoute {
    private GuidedRoute(){}
    static final int LIMIT=8192;
    static boolean tray(Pin pin){return pin!=null && pin.guide()>=4 && pin.guide()<=6;}
    static boolean clip(Pin pin){return pin!=null && pin.guide()>=ClipGrid.FIRST;}
    static boolean placing(Pin pin){return clip(pin) && (pin.guide()&ClipGrid.PENDING)!=0;}
    static boolean guided(Pin pin){return pin!=null && pin.guide()!=0;}

    static Pin target(Level world,BlockHitResult hit,CableDraft draft,CableKind kind,net.minecraft.world.item.ItemStack offhand){
        var pos=hit.getBlockPos();
        var state=world.getBlockState(pos);
        if(state.getBlock() instanceof CableFittings.Tray){
            return new Pin(pos.getCenter(),hit.getDirection(),List.of(),4);
        }
        if(state.getBlock() instanceof CableFittings.Clip){
            var face=state.getValue(BlockStateProperties.FACING);
            int site=ClipGrid.selected(world,state,pos,hit.getLocation());
            return clipPin(pos,face,site,false);
        }
        if(draft==null || !offhand.is(WireRegistration.CLIP.get().asItem()))return CableGeometry.pin(hit,kind);
        var face=hit.getDirection();
        var mount=pos.relative(face);
        return clipPin(mount,face,ClipGrid.nearest(mount,hit.getLocation(),face,ClipGrid.MASK),true);
    }

    static Pin clipPin(BlockPos pos,Direction face,int site,boolean pending){
        return new Pin(ClipGrid.centre(pos,face,site),face,List.of(),
                ClipGrid.pin(site)|(pending?ClipGrid.PENDING:0));
    }

    static Vec3 centre(BlockPos pos,Direction face,int code){
        double offset=switch(code){case 5 -> -.1;case 6 -> .1;default -> 0;};
        return pos.getCenter().add(offset,offset,offset);
    }

    static boolean available(Level world,BlockPos pos,int code){
        if(!(world instanceof ServerLevel server)){
            return code<ClipGrid.FIRST || !(world.getBlockEntity(pos) instanceof NativeClips clips)
                    || (clips.occupied&code)==0;
        }
        if(code>=4 && code<=6)return TrayRouting.count(NativeWireData.at(server),pos)<TrayRouting.CAPACITY;
        for(var lead:NativeWireData.at(server).leadsAt(pos)){
            if(lead.path()==null)continue;
            var used=lead.path().guides.get(pos);
            if(used!=null && (code<7?used==code:used<4 || (used&code&ClipGrid.MASK)!=0))return false;
        }
        return true;
    }

    // Only traverse loaded, connected trays. A clicked intermediate junction commits that prefix.
    static List<BlockPos> path(BlockPos start,BlockPos end,Predicate<BlockPos> permitted,int range){
        if(start.distManhattan(end)>range || !permitted.test(start) || !permitted.test(end))return List.of();
        var previous=new HashMap<BlockPos,BlockPos>();
        var queue=new ArrayDeque<BlockPos>();
        queue.add(start);previous.put(start,start);
        for(int depth=0;!queue.isEmpty() && depth<=range;depth++){
            for(int left=queue.size();left>0;left--){
                var current=queue.removeFirst();
                if(current.equals(end)){
                    var result=new ArrayList<BlockPos>();
                    for(var p=end;!p.equals(start);p=previous.get(p))result.add(p);
                    result.add(start);
                    Collections.reverse(result);
                    return result;
                }
                if(depth==range)continue;
                for(var d:Direction.values()){
                    var next=current.relative(d);
                    if(previous.containsKey(next) || !permitted.test(next))continue;
                    if(previous.size()>=LIMIT)return List.of();
                    previous.put(next,current);queue.addLast(next);
                }
            }
        }
        return List.of();
    }

    static List<BlockPos> chain(Level world,BlockPos start,BlockPos end,Set<BlockPos> used,int range,boolean capacity){
        return path(start,end,pos->(pos.equals(start) || !used.contains(pos))
                && CableTerrain.loaded(world,pos) && world.getBlockState(pos).getBlock() instanceof CableFittings.Tray
                && (!capacity || available(world,pos,4)),range);
    }

    static List<Vec3> leg(Level world,Pin last,Pin next,Vec3 a,Vec3 from,Vec3 to,Vec3 end,CableKind kind,Vec3 mouth){
        var points=new ArrayList<Vec3>();
        points.add(tray(last)?mouth:a);
        Vec3 leave=tray(last)?outside(mouth,towards(a,mouth)):last==null?socketExit(a,from,end):from;
        Vec3 arrive=tray(next)?outside(mouth,next.face()):next==null?socketExit(end,to,a):to;
        points.add(leave);
        if(!edgeApproach(world,points,leave,arrive,next,kind,false,last==null && from.y>a.y))
            edgeApproach(world,points,arrive,leave,last,kind,true,next==null && to.y>end.y);
        points.add(arrive);
        points.add(tray(next)?mouth:end);
        var rounded=new ArrayList<>(CableGeometry.roundFloor(points,last==null && from.y==a.y,next==null && to.y==end.y));
        if(tray(last))rounded.addFirst(a);
        if(tray(next))rounded.add(end);
        return rounded;
    }

    // Follow the adjacent surface only when approaching its edge from in front of the mount.
    // A wire that is already running along the support goes directly to the next clip.
    static boolean edgeApproach(Level world,List<Vec3> points,Vec3 from,Vec3 end,Pin pin,CableKind kind,
                                boolean reverse,boolean topSocket){
        if(!clip(pin))return false;
        if(from.subtract(end).dot(PortGeometry.normal(pin.face()))<.24)return false;
        int site=ClipGrid.site(pin.guide());
        var cell=BlockPos.containing(end);
        // At a corner prefer the closer approach plane. The floor wins a tie.
        Vec3 outward=null;
        double best=Double.MAX_VALUE;
        for(int i=0;i<2;i++){
            int track=i==0?site/4:site%4;
            if(track!=0 && track!=3)continue;
            var axis=ClipGrid.along(pin.face(),i==1).scale(track==0?-1:1);
            var support=BlockPos.containing(cell.getCenter().add(axis));
            if(!CableTerrain.loaded(world,support))continue;
            var base=CableTerrain.shape(world,support,null);
            if(base==null || base.isEmpty())continue;
            double distance=Math.abs(from.subtract(end).dot(axis));
            if(distance<best){outward=axis;best=distance;}
        }
        if(outward==null)return false;
        var elbow=end.add(outward.scale(.125-kind.radius-.012));
        var approach=new ArrayList<Vec3>();
        if(outward.y<0){
            if(!CableGeometry.floorLeg(kind,approach,from,elbow,
                    pos->pos.equals(cell)?net.minecraft.world.phys.shapes.Shapes.empty():CableTerrain.shape(world,pos,null),
                    topSocket,false) || approach.isEmpty() || approach.getLast().distanceToSqr(elbow)>.001)return false;
        }else{
            // A ceiling or side approach turns onto that plane after clearing the socket.
            var start=from.add(outward.scale(elbow.subtract(from).dot(outward)));
            approach.add(start);
            approach.add(elbow);
        }
        points.addAll(reverse?approach.reversed():approach);
        return true;
    }

    // Recessed sockets need to clear the mounting plane before a vertical rise.
    static Vec3 socketExit(Vec3 tip,Vec3 usual,Vec3 target){
        var normal=usual.subtract(tip).normalize();
        double distance=target.subtract(tip).dot(normal);
        return distance>0 && distance<=.85?tip.add(normal.scale(distance)):usual;
    }

    private static Vec3 outside(Vec3 point,Direction face){
        var normal=PortGeometry.normal(face);
        var delta=point.subtract(BlockPos.containing(point).getCenter());
        return point.add(normal.scale(.46-delta.dot(normal)));
    }
    static Direction towards(Vec3 origin,Vec3 end){
        var delta=end.subtract(origin);
        Direction best=Direction.DOWN;
        for(var face:Direction.values())if(delta.dot(PortGeometry.normal(face))>delta.dot(PortGeometry.normal(best)))best=face;
        return best;
    }

    static int membership(Pin pin){
        return clip(pin)?ClipGrid.membership(pin.guide(),pin.face()):pin.guide();
    }

    static Map<BlockPos,Integer> guides(List<Pin> pins){
        var guides=new LinkedHashMap<BlockPos,Integer>();
        Pin last=null;
        for(var pin:pins){
            if(tray(pin) && tray(last)){
                for(var point:pin.approach())guides.put(BlockPos.containing(point),pin.guide());
            }else if(guided(pin))guides.merge(BlockPos.containing(pin.position()),membership(pin),(a,b)->a|b);
            last=pin;
        }
        return guides;
    }

    static String fault(Level world,Map<BlockPos,Integer> guides,Pin free){
        for(var entry:guides.entrySet()){
            var pos=entry.getKey();
            if(!CableTerrain.loaded(world,pos))return "fitting_busy";
            var state=world.getBlockState(pos);
            int code=entry.getValue();
            if(placing(free) && pos.equals(BlockPos.containing(free.position()))){
                var support=pos.relative(free.face().getOpposite());
                if(!CableTerrain.loaded(world,support) || !ClipGrid.supported(world,support))return "clip_support";
                int bit=1<<ClipGrid.site(free.guide());
                if(state.getBlock() instanceof CableFittings.Clip){
                    int installed=ClipGrid.mask(world,pos,state);
                    if((installed&bit)!=0 || Integer.bitCount(installed)>=ClipGrid.MAX ||
                            !ClipGrid.mounted(world,pos,state,code&~bit))return "fitting_busy";
                }else if(!state.isAir() || (code&ClipGrid.MASK)!=bit)return "fitting_busy";
            }else if(!ClipGrid.mounted(world,pos,state,code))return "fitting_busy";
            if(!available(world,pos,code))return code>=4 && code<=6?"tray_full":"fitting_busy";
        }
        return "";
    }

    static net.minecraft.world.phys.shapes.VoxelShape shape(Level world,BlockPos pos,Integer guide,CableTerrain terrain){
        if(guide==null)return CableTerrain.shape(world,pos,terrain);
        if(guide>6 && CableTerrain.loaded(world,pos)){
            var state=world.getBlockState(pos);
            if(state.getBlock() instanceof CableFittings.Clip)return CableFittings.Clip.shape(state,ClipGrid.mask(world,pos,state)&~guide);
        }
        return net.minecraft.world.phys.shapes.Shapes.empty();
    }

    static Map<BlockPos,Integer> openings(List<Vec3> points,Map<BlockPos,Integer> guides){
        if(guides.isEmpty())return Map.of();
        var openings=new HashMap<BlockPos,Integer>();
        for(int i=1;i+1<points.size();i++){
            var point=points.get(i);
            var pos=BlockPos.containing(point);
            int code=guides.getOrDefault(pos,0);
            if(code<4 || code>6 || point.distanceToSqr(centre(pos,Direction.UP,code))>1e-10)continue;
            openings.put(pos,(1<<towards(point,points.get(i-1)).ordinal())|(1<<towards(point,points.get(i+1)).ordinal()));
        }
        return Map.copyOf(openings);
    }
}
