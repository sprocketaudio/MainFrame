package net.sprocketgames.mainframe.wear;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
final class TrailRenderer {
    private static final RenderType TRAIL=RenderType.create("mainframe_breadcrumbs",DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,16384,RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_SHADER).setCullState(RenderStateShard.NO_CULL)
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE).createCompositeState(false));

    @SubscribeEvent static void draw(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        var scene=VisorTrail.scene(mc,mc.level.getMinBuildHeight());
        if(scene==null)return;
        var camera=event.getCamera();
        var pose=event.getPoseStack().last();
        var batches=mc.renderBuffers().bufferSource();
        var buffer=batches.getBuffer(TRAIL);
        scene.draw(camera.getPosition(),(x,y,z,c)->buffer.addVertex(pose,x,y,z).setColor(c));
        batches.endBatch(TRAIL);
    }
}
