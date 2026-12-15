package net.sprocketgames.mainframe.manufacturing;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;

final class ReagentChamber {
    private static final float WEST=4.65625f/16, EAST=11.34375f/16;
    private static final float FLOOR=6.65625f/16, CEILING=12.375f/16;
    private static final float FRONT=4.15625f/16, REAR=10.84375f/16;
    private static final Direction[] FACES=Direction.values();
    // Corner bits select the high end of X, Y and Z respectively.
    private static final int[][] CORNERS={
            {0,1,5,4}, {2,6,7,3}, {1,0,2,3}, {4,5,7,6}, {0,4,6,2}, {5,1,3,7}
    };

    private ReagentChamber() {}

    static void draw(PoseStack.Pose pose,VertexConsumer vertices,Direction facing,float fill,int light,int overlay){
        // When the housing lies on its end, local Z becomes the vertical fill axis.
        float front=facing==Direction.UP?REAR-(REAR-FRONT)*fill:FRONT;
        float rear=facing==Direction.DOWN?FRONT+(REAR-FRONT)*fill:REAR;
        float top=facing.getAxis().isVertical()?CEILING:FLOOR+(CEILING-FLOOR)*fill;
        for(var face:FACES){
            for(int corner:CORNERS[face.ordinal()]){
                float x=(corner&1)==0?WEST:EAST;
                float y=(corner&2)==0?FLOOR:top;
                float z=(corner&4)==0?front:rear;
                float u=face.getAxis()==Direction.Axis.X?(z-FRONT)/(REAR-FRONT):(x-WEST)/(EAST-WEST);
                float v=face.getAxis()==Direction.Axis.Y?(z-FRONT)/(REAR-FRONT):(CEILING-y)/(CEILING-FLOOR);
                vertices.addVertex(pose.pose(),x,y,z).setColor(-1).setUv(u,v).setOverlay(overlay).setLight(light)
                        .setNormal(pose,face.getStepX(),face.getStepY(),face.getStepZ());
            }
        }
    }
}
