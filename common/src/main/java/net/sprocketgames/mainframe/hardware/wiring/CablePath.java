package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Installed geometry and its broad-phase index are immutable for the lifetime of a run. */
final class CablePath {
    final CableKind kind;
    final List<Vec3> points;
    final double length;
    final Set<BlockPos> cells;
    final List<BlockPos> chunks;

    private boolean dirty=true;
    private BlockPos obstruction;

    void dirty(){dirty=true;}
    BlockPos blocked(net.minecraft.server.level.ServerLevel world){
        if(dirty){
            var hit=CableGeometry.hit(world,points,kind.radius,true);
            obstruction=hit==null?null:hit.pos();
            dirty=false;
        }
        return obstruction;
    }

    CablePath(CableKind kind,List<Vec3> points,BlockPos start,BlockPos end){
        this.kind=kind;
        this.points=List.copyOf(points);
        length=CableGeometry.length(points);
        var touched=new LinkedHashSet<>(CableGeometry.cells(points,kind.radius));
        touched.add(start);touched.add(end);
        cells=Collections.unmodifiableSet(touched);
        chunks=touched.stream().map(p->new BlockPos(p.getX()&~15,0,p.getZ()&~15)).distinct().toList();
    }
}
