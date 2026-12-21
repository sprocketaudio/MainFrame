package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.sprocketgames.mainframe.Mainframe;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

@EventBusSubscriber(modid="mainframe",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class BioRenderer implements BlockEntityRenderer<NativeBioNode> {
    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event){
        event.registerBlockEntityRenderer(NativeBioNode.TYPE.get(),context->new BioRenderer());
    }
    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(NativeBioNode node){
        var p=node.getBlockPos();
        var s=node.scene();
        if(s==null)return new net.minecraft.world.phys.AABB(p);
        return new net.minecraft.world.phys.AABB(p.offset(s.x(),s.offsetY(),s.z())).expandTowards(s.width()-1,s.height()-1,s.depth()-1);
    }
    @Override public int getViewDistance(){return 48;}

    @Override public void render(NativeBioNode node,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var scene=node.scene();
        if(scene==null)return;
        var camera=net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        draw(scene,node.getLevel().getGameTime()+partial,camera.distanceToSqr(Vec3.atCenterOf(node.getBlockPos()))>576?24:400,
                pose.last(),buffers.getBuffer(RenderType.entitySolid(WHITE)));
    }
    private static final ResourceLocation WHITE=ResourceLocation.fromNamespaceAndPath("mainframe","textures/block/bio_projection.png");

    private static final int[][] CORNERS={{0,1,5,4},{2,6,7,3},{1,0,2,3},{4,5,7,6},{0,4,6,2},{5,1,3,7}};
    private static final net.minecraft.core.Direction[] FACES=net.minecraft.core.Direction.values();
    private static void draw(BioProjection scene,double time,int budget,PoseStack.Pose pose,com.mojang.blaze3d.vertex.VertexConsumer vertices){
        scene.draw((x,y,z,w,h,d,col)->{
            for(var face:FACES){
                int shade=switch(face){case UP->255;case DOWN->120;case EAST,WEST->180;default->220;};
                for(int corner:CORNERS[face.ordinal()]){
                    float u=x+scene.x()+((corner&1)==0?0:w);
                    float v=y+scene.offsetY()+((corner&2)==0?0:h);
                    float t=z+scene.z()+((corner&4)==0?0:d);
                    vertices.addVertex(pose.pose(),u,v,t).setColor((col>>16)*shade/255,((col>>8)&255)*shade/255,(col&255)*shade/255,255)
                            .setUv(.5f,.5f).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(0xf000f0)
                            .setNormal(pose,face.getStepX(),face.getStepY(),face.getStepZ());
                }
            }
        },time,budget);
    }
}
