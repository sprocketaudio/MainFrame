package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;
import net.sprocketgames.mainframe.platform.Mainframe;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class BioRenderer implements BlockEntityRenderer<NativeBioNode,BioRenderer.State> {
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

    static final class State extends BlockEntityRenderState {
        BioProjection projection;
        double time;
        int budget;
    }
    @Override public State createRenderState(){return new State();}
    @Override public void extractRenderState(NativeBioNode node,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(node,state,partial,camera,overlay);
        state.projection=node.scene();
        state.time=node.getLevel().getGameTime()+partial;
        state.budget=camera.distanceToSqr(Vec3.atCenterOf(node.getBlockPos()))>576?24:400;
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera){
        var scene=state.projection;
        if(scene==null)return;
        double time=state.time;
        int budget=state.budget;
        collector.submitCustomGeometry(pose,RenderTypes.entitySolid(WHITE),
                (matrix,vertices)->draw(scene,time,budget,matrix,vertices));
    }
    private static final Identifier WHITE=Identifier.fromNamespaceAndPath("mainframe","textures/block/bio_projection.png");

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
