package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Four tracks in either direction in the plane of the support. */
final class ClipGrid {
    private ClipGrid(){}
    static boolean supported(BlockGetter level,BlockPos support){
        var state=level.getBlockState(support);
        if(!BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("mainframe"))
            return !state.getCollisionShape(level,support).isEmpty();
        return state.isCollisionShapeFullBlock(level,support) && Block.isShapeFullBlock(state.getShape(level,support));
    }

    // Maximum centreline offset within a diagonal saddle, allowing for jacket and leg clearance.
    static final double CLEARANCE=.76/16;
    static double trim(Direction face,Vec3 in,Vec3 out){
        var tangent=in.add(out);
        double x=Math.abs(tangent.dot(along(face,true))),y=Math.abs(tangent.dot(along(face,false)));
        boolean diagonal=Math.min(x,y)>Math.max(x,y)*Math.tan(Math.PI/8);
        // Limit out-of-plane motion so the cable also clears the back plate and strap.
        double gap=diagonal?CLEARANCE:.55/16;
        double normalChange=Math.abs(out.subtract(in).dot(PortGeometry.normal(face)));
        double limit=Math.min(.18,4*gap/in.distanceTo(out));
        return normalChange>0?Math.min(limit,4*(.22/16)/normalChange):limit;
    }
    static final int SITES=16, MAX=4, MASK=(1<<SITES)-1;
    static int mask(net.minecraft.world.level.BlockGetter world,BlockPos pos,BlockState state){
        return world.getBlockEntity(pos) instanceof NativeClips clips?clips.sites:1<<state.getValue(CableFittings.Clip.LAST);
    }
    static Vec3 along(Direction face,boolean turned){
        Direction axis=turned?(face.getAxis().isHorizontal()?face.getClockWise():Direction.EAST)
                :switch(face){case UP->Direction.SOUTH;case DOWN->Direction.NORTH;default->Direction.UP;};
        return PortGeometry.normal(axis);
    }
    static Vec3 centre(BlockPos pos,Direction face,int site){
        return pos.getCenter().subtract(PortGeometry.normal(face).scale(6.5/16))
                .add(along(face,true).scale((site%4*4-6)/16d))
                .add(along(face,false).scale((site/4*4-6)/16d));
    }
    static Vec3 planar(Vec3 direction,Vec3 normal){
        // Normalise after projection so a steep drop carries the same weight as a flat run.
        return direction.subtract(normal.scale(direction.dot(normal))).normalize();
    }

    // The tangent bisects the incoming and outgoing cable directions in the mounting plane.
    static int bend(java.util.List<Vec3> path,BlockPos pos,Direction face,int site){
        return Math.max(0,bend(path,pos,face,site,false));
    }
    static int bend(java.util.List<Vec3> path,BlockPos pos,Direction face,int site,boolean draft){
        var c=centre(pos,face,site);
        var across=along(face,true);
        var axis=along(face,false);
        // The middle sample of a rounded bend lies just inside the mounting point.
        int nearest=-1;
        double distance=CLEARANCE*CLEARANCE+1e-9;
        for(int i=1;i+1<path.size();i++){
            double d=c.distanceToSqr(path.get(i));
            if(d<distance){nearest=i;distance=d;}
        }
        // Until the player aims beyond the last clip there is only an incoming leg.
        if(draft && path.size()>1 && c.distanceToSqr(path.getLast())<1e-9)nearest=path.size()-1;
        if(nearest<0)return -1;
        var point=path.get(nearest);
        var normal=PortGeometry.normal(face);
        var tangent=planar(point.subtract(path.get(nearest-1)),normal);
        if(nearest+1<path.size())tangent=tangent.add(planar(path.get(nearest+1).subtract(point),normal));
        double x=tangent.dot(across),y=tangent.dot(axis);
        // Round the projected tangent to the nearest eighth turn, independent of routing order.
        if(Math.abs(x)<=Math.abs(y)*Math.tan(Math.PI/8))return 0;
        if(Math.abs(y)<=Math.abs(x)*Math.tan(Math.PI/8))return 3;
        return x*y>0?1:2;
    }

    static AABB bounds(BlockPos pos,Direction face,int site){
        Vec3 c=centre(pos,face,site);
        Vec3 r=along(face,true).scale(1.75/16).add(along(face,false).scale(1.75/16))
                .add(PortGeometry.normal(face).scale(1.5/16));
        return new AABB(c.subtract(r),c.add(r));
    }
    static int nearest(BlockPos pos,Vec3 hit,Direction face,int choices){
        int best=-1;
        double distance=Double.MAX_VALUE;
        for(int i=0;i<SITES;i++)if((choices & 1<<i)!=0){
            double d=hit.distanceToSqr(centre(pos,face,i));
            if(d<distance){distance=d;best=i;}
        }
        return best;
    }
    static int selected(net.minecraft.world.level.BlockGetter world,BlockState state,BlockPos pos,Vec3 hit){
        return nearest(pos,hit,state.getValue(BlockStateProperties.FACING),mask(world,pos,state));
    }

    // Pin codes fit in five bits. A pending offhand placement uses a transient flag.
    static final int FIRST=7, PENDING=32;
    static int pin(int site){return FIRST+site;}
    static int site(int pin){return (pin & ~PENDING)-FIRST;}
    static int membership(int pin,Direction face){
        return (face.ordinal()+1)<<SITES | 1<<site(pin);
    }
    static boolean mounted(net.minecraft.world.level.BlockGetter world,BlockPos pos,BlockState state,int code){
        if(code>=4 && code<=6)return state.getBlock() instanceof CableFittings.Tray;
        if(!(state.getBlock() instanceof CableFittings.Clip))return false;
        if(code<4)return true; // Old shared clips had no individual sites.
        return code>>>SITES==state.getValue(BlockStateProperties.FACING).ordinal()+1
                && (mask(world,pos,state)&code)==(code&MASK);
    }
}
