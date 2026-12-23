package net.sprocketgames.mainframe.hardware.wiring;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** A short steel saddle, open along the cable axis. Coordinates are in model pixels. */
final class ClipMesh {
    private ClipMesh(){}
    record Part(double x,double y,double z,double xx,double yy,double zz,int shade){}
    static final Part[] PARTS={
        new Part(-1.625,-.85,.85,1.625,.85,1.5,1),
        new Part(-1.625,-.5,-.75,-1.12,.5,.85,3),
        new Part(1.12,-.5,-.75,1.625,.5,.85,3),
        new Part(-1.625,-.6,-1.3,1.625,.6,-.75,4)
    };
    // Keep the same outer saddle and use thinner legs on the inside of diagonal turns.
    private static final Part[] CORNER_PARTS={
        PARTS[0],
        new Part(-1.625,-.5,-.75,-1.38,.5,.85,3),
        new Part(1.38,-.5,-.75,1.625,.5,.85,3),
        PARTS[3]
    };
    private static final int[][] CORNERS={{0,1,5,4},{2,6,7,3},{1,0,2,3},{4,5,7,6},{0,4,6,2},{5,1,3,7}};
    private static final Direction[] FACES=Direction.values();

    record Frame(Vec3 x,Vec3 y,Part[] parts){}
    static Frame frame(Vec3 across,Vec3 along,int turn){
        double c=turn==0?1:turn==3?0:Math.sqrt(.5),s=turn==0?0:turn==3?1:turn==1?c:-c;
        return new Frame(across.scale(c).subtract(along.scale(s)),along.scale(c).add(across.scale(s)),
                turn==1 || turn==2?CORNER_PARTS:PARTS);
    }

    static void draw(PoseStack.Pose pose,VertexConsumer vertices,BlockState state,int sites,int turns,int light,int overlay){
        var face=state.getValue(BlockStateProperties.FACING);
        var across=ClipGrid.along(face,true);
        var along=ClipGrid.along(face,false);
        var depth=PortGeometry.normal(face).scale(-1);
        for(int bits=sites;bits!=0;bits&=bits-1){
            int site=Integer.numberOfTrailingZeros(bits);
            var centre=ClipGrid.centre(BlockPos.ZERO,face,site);
            int turn=(turns>>(2*site))&3;
            var frame=frame(across,along,turn);
            for(var part:frame.parts())box(pose,vertices,centre,frame.x(),frame.y(),depth,part,light,overlay);
        }
    }
    private static void box(PoseStack.Pose pose,VertexConsumer vertices,Vec3 centre,Vec3 x,Vec3 y,Vec3 z,Part part,int light,int overlay){
        for(var face:FACES){
            Vec3 normal=switch(face.getAxis()){case X->x;case Y->y;case Z->z;};
            int sign=face.getAxisDirection()==Direction.AxisDirection.POSITIVE?1:-1;
            for(int corner:CORNERS[face.ordinal()]){
                double u=((corner&1)==0?part.x:part.xx)/16;
                double v=((corner&2)==0?part.y:part.yy)/16;
                double w=((corner&4)==0?part.z:part.zz)/16;
                vertices.addVertex(pose.pose(),(float)(centre.x+u*x.x+v*y.x+w*z.x),
                        (float)(centre.y+u*x.y+v*y.y+w*z.y),(float)(centre.z+u*x.z+v*y.z+w*z.z))
                        .setColor(-1).setUv((part.shade*2+1)/16f,.5f).setOverlay(overlay).setLight(light)
                        .setNormal(pose,(float)normal.x*sign,(float)normal.y*sign,(float)normal.z*sign);
            }
        }
    }
}
