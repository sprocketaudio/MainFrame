package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;

final class DockPose {
    private DockPose(){}

    static void indicators(PoseStack.Pose pose,VertexConsumer vertices,int charge,int overlay){
        // The north face maps a 32x16 texture to a 14x5 panel. Positive X is the viewer's left.
        for(int i=0;i<charge;i++){
            float left=15-(6+i*3)*14f/32;
            for(int corner=0;corner<4;corner++){
                int u=corner==1 || corner==2?1:0;
                int v=corner<2?1:0;
                vertices.addVertex(pose.pose(),(left-u*28f/32)/16,(6-(6+v*4)*5f/16)/16,.98f/16)
                        .setColor(-1).setUv(u,v).setOverlay(overlay).setLight(0xf000f0)
                        .setNormal(pose,0,0,-1);
            }
        }
    }

    static void seat(PoseStack pose,Direction facing){
        pose.translate(.5f,0,.5f);
        pose.mulPose(Axis.YP.rotationDegrees(switch(facing){
            case EAST -> -90;
            case WEST -> 90;
            case SOUTH -> 180;
            default -> 0;
        }));
        // Rest the processor on the contacts with the lens tilted clear of the tray.
        pose.translate(-3.25f/16,8.21f/16,0);
        pose.mulPose(Axis.XP.rotationDegrees(10));
        pose.translate(0,(8-5.42f)/16,0);
    }
}
