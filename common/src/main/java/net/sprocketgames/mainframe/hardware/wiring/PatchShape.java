package net.sprocketgames.mainframe.hardware.wiring;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;

final class PatchShape {
    static final int SEGMENTS=24;
    private PatchShape() {}
    static boolean inRange(WireMap.Lead lead) {
        return !lead.start().pos().equals(lead.end().pos()) && lead.from().distanceToSqr(lead.to())<=64;
    }
    static Vec3 point(WireMap.Lead lead,int step) {
        if(step==0)return lead.from();
        if(step==SEGMENTS)return lead.to();
        Vec3 from=lead.from().add(PortGeometry.normal(lead.startFace()).scale(.13));
        Vec3 to=lead.to().add(PortGeometry.normal(lead.endFace()).scale(.13));
        double t=(step-1)/(double)(SEGMENTS-2), slack=Math.min(0.55,from.distanceTo(to)*0.075);
        var hanging=from.lerp(to,t).add(0,-4*slack*t*(1-t),0);
        hanging=clearVerticalPort(hanging,lead.start().pos(),lead.startFace(),lead.from());
        return clearVerticalPort(hanging,lead.end().pos(),lead.endFace(),lead.to());
    }

    // Keep a top or bottom lead outside its casing until the cable can pass the edge.
    static Vec3 clearVerticalPort(Vec3 point,BlockPos block,Direction face,Vec3 tip){
        if(face.getAxis()!=Direction.Axis.Y)return point;
        double surface=tip.y;
        double dx=Math.max(block.getX()-point.x,point.x-(block.getX()+1));
        double dz=Math.max(block.getZ()-point.z,point.z-(block.getZ()+1));
        double weight=1-Mth.clamp((Math.max(dx,dz)-.08)/.5,0,1);
        double boundary=face==Direction.UP?Math.max(point.y,surface+.04):Math.min(point.y,surface-.04);
        return new Vec3(point.x,Mth.lerp(weight,point.y,boundary),point.z);
    }
    static Set<BlockPos> cells(WireMap.Lead lead) {
        if(lead.path()!=null)return lead.path().cells;
        var touched=new LinkedHashSet<BlockPos>();
        touched.add(lead.start().pos()); touched.add(lead.end().pos());
        for(int i=0;i<SEGMENTS;i++) touched.addAll(between(point(lead,i),point(lead,i+1)));
        return touched;
    }
    private static Set<BlockPos> between(Vec3 a,Vec3 b) {
        var touched=new LinkedHashSet<BlockPos>();
        for(int x=Mth.floor(Math.min(a.x,b.x));x<=Mth.floor(Math.max(a.x,b.x));x++)
            for(int y=Mth.floor(Math.min(a.y,b.y));y<=Mth.floor(Math.max(a.y,b.y));y++)
                for(int z=Mth.floor(Math.min(a.z,b.z));z<=Mth.floor(Math.max(a.z,b.z));z++) touched.add(new BlockPos(x,y,z));
        return touched;
    }
    static boolean clear(ServerLevel level,WireMap.Lead lead) {
        if(!level.hasChunkAt(lead.start().pos()) || !level.hasChunkAt(lead.end().pos()))return false;
        if(lead.path()==null)for(var pos:cells(lead))if(!level.hasChunkAt(pos))return false;
        if(!PortGeometry.installedAnchor(level.getBlockState(lead.start().pos()),lead.start(),lead.startAnchor())
                || !PortGeometry.installedAnchor(level.getBlockState(lead.end().pos()),lead.end(),lead.endAnchor()))return false;
        return obstruction(level,lead)==null;
    }

    static BlockPos obstruction(ServerLevel level,WireMap.Lead lead){
        if(lead.path()!=null)return lead.path().blocked(level);
        for(int i=0;i<SEGMENTS;i++) {
            var a=point(lead,i); var b=point(lead,i+1);
            for(var pos:between(a,b)) {
                // A lead may leave its own mounting block only through its selected face.
                var shape=level.getBlockState(pos).getCollisionShape(level,pos);
                if(!shape.isEmpty() && shape.clip(a,b,pos)!=null)return pos;
            }
        }
        return null;
    }
}
