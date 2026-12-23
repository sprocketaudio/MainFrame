package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;

/** Draw populated slots as one batch. The static housing hides the back faces. */
final class CartridgeRack {
    private static final Direction[] FACES={Direction.DOWN,Direction.UP,Direction.NORTH,Direction.WEST,Direction.EAST};
    private static final int[][] CORNERS={{0,1,5,4},{2,6,7,3},{1,0,2,3},{0,4,6,2},{5,1,3,7}};

    private CartridgeRack(){}

    static void orient(PoseStack pose,Direction facing){
        pose.translate(.5f,0,.5f);
        pose.mulPose(Axis.YP.rotationDegrees(switch(facing){
            case EAST -> -90;
            case WEST -> 90;
            case SOUTH -> 180;
            default -> 0;
        }));
        pose.translate(-.5f,0,-.5f);
    }

    static void draw(PoseStack.Pose pose,VertexConsumer vertices,int mask,int light,int overlay){
        int dummies=mask>>>16;
        mask&=0x1ff;
        for(;mask!=0;mask&=mask-1){
            int slot=Integer.numberOfTrailingZeros(mask);
            float row=(dummies&(1<<slot))==0?0:.5f;
            // North faces the viewer with positive X on their left.
            float x=10.375f-(slot%3)*4;
            float y=10.375f-(slot/3)*4;
            for(int i=0;i<FACES.length;i++){
                var face=FACES[i];
                for(int corner:CORNERS[i]){
                    float dx=corner&1,dy=(corner>>1)&1,dz=(corner>>2)&1;
                    // Side faces sample the centre of a graphite pixel, away from the indicator.
                    float u=face==Direction.NORTH?1-dx:2.5f/16;
                    float v=face==Direction.NORTH?1-dy:2.5f/16;
                    vertices.addVertex(pose.pose(),(x+3.25f*dx)/16,(y+3.25f*dy)/16,(1.25f+1.99f*dz)/16)
                            .setColor(-1).setUv(u,row+v*.5f).setOverlay(overlay).setLight(light)
                            .setNormal(pose,face.getStepX(),face.getStepY(),face.getStepZ());
                }
            }
        }
    }
}
