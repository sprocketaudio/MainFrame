package net.sprocketgames.mainframe.wear;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
final class TrailRenderer {
    private static final RenderPipeline PIPE=RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("mainframe","pipeline/breadcrumbs"))
            .withVertexShader("core/position_color").withFragmentShader("core/position_color")
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS)
            .withDepthStencilState(new DepthStencilState(DepthStencilState.DEFAULT.depthTest(),false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT)).withCull(false).build();
    private static final RenderType TRAIL=RenderType.create("mainframe_breadcrumbs",RenderSetup.builder(PIPE).createRenderSetup());

    @SubscribeEvent static void pipelines(RegisterRenderPipelinesEvent event){event.registerPipeline(PIPE);}

    @SubscribeEvent static void draw(SubmitCustomGeometryEvent event){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        var scene=VisorTrail.scene(mc,mc.level.getMinY());
        if(scene==null)return;
        var camera=event.getLevelRenderState().cameraRenderState;
        var eye=camera.pos;
        event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),TRAIL,(pose,buffer)->
                scene.draw(eye,(x,y,z,c)->buffer.addVertex(pose,x,y,z).setColor(c)));
    }
}
