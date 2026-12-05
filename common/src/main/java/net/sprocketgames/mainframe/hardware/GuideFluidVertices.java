package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;

/** Transforms vanilla section-local vertices into the preview camera's coordinate space. */
final class GuideFluidVertices implements VertexConsumer {
    private final VertexConsumer target;
    private final PoseStack.Pose pose;
    private final int x, y, z;

    GuideFluidVertices(VertexConsumer target,PoseStack.Pose pose,BlockPos position){
        this.target=target;
        this.pose=pose;
        x=position.getX()&~15;
        y=position.getY()&~15;
        z=position.getZ()&~15;
    }

    public VertexConsumer addVertex(float x,float y,float z){
        target.addVertex(pose,x+this.x,y+this.y,z+this.z).setOverlay(OverlayTexture.NO_OVERLAY);
        return this;
    }

    public VertexConsumer setColor(int r,int g,int b,int a){target.setColor(r,g,b,a);return this;}
    public VertexConsumer setColor(int colour){target.setColor(colour);return this;}
    public VertexConsumer setUv(float u,float v){target.setUv(u,v);return this;}
    public VertexConsumer setUv1(int u,int v){return this;}
    public VertexConsumer setUv2(int u,int v){target.setUv2(u,v);return this;}
    public VertexConsumer setNormal(float x,float y,float z){target.setNormal(pose,x,y,z);return this;}
    public VertexConsumer setLineWidth(float width){return this;}
}
