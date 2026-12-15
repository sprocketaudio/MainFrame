package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Installed geometry and its broad-phase index are immutable for the lifetime of a run. */
final class CablePath {
    final TrayRouting tray;
    final CableKind kind;
    final List<Vec3> points;
    final double length;
    final Set<BlockPos> cells;
    final List<BlockPos> chunks;
    final Map<BlockPos,Integer> guides,openings;
    void refresh(net.minecraft.server.level.ServerLevel world){
        for(var entry:guides.entrySet()){
            if(entry.getValue()>6 && CableTerrain.loaded(world,entry.getKey())
                    && world.getBlockEntity(entry.getKey()) instanceof NativeClips clips)clips.refresh(world,false);
        }
        // An outstanding boundary recheck can delay a scheduled tick. Apply cable edits immediately.
        for(var pos:tray.exposedTrays()){
            if(!CableTerrain.loaded(world,pos))continue;
            var state=world.getBlockState(pos);
            if(state.getBlock() instanceof CableFittings.Tray)CableFittings.Tray.updatePanels(world,pos,state);
        }
    }

    private boolean dirty=true;
    private BlockPos obstruction;

    void dirty(){dirty=true;}
    BlockPos blocked(net.minecraft.server.level.ServerLevel world){
        if(dirty){
            var hit=CableGeometry.hit(points,kind.radius,true,pos->GuidedRoute.shape(world,pos,guides.get(pos),null));
            obstruction=hit==null?null:hit.pos();
            dirty=false;
        }
        return obstruction;
    }

    CablePath(CableKind kind,List<Vec3> points,BlockPos start,BlockPos end){
        this(kind,points,start,end,Map.of());
    }
    CablePath(CableKind kind,List<Vec3> points,BlockPos start,BlockPos end,Map<BlockPos,Integer> guides){
        this.guides=Map.copyOf(guides);
        tray=TrayRouting.of(points,guides);
        openings=GuidedRoute.openings(points,guides);
        this.kind=kind;
        this.points=List.copyOf(points);
        length=CableGeometry.length(points);
        var touched=new LinkedHashSet<>(CableGeometry.cells(points,kind.radius));
        touched.add(start);touched.add(end);
        cells=Collections.unmodifiableSet(touched);
        chunks=touched.stream().map(p->new BlockPos(p.getX()&~15,0,p.getZ()&~15)).distinct().toList();
    }
}
