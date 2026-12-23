package net.sprocketgames.mainframe.hardware.wiring;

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

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class ClipRenderer implements BlockEntityRenderer<NativeClips,ClipRenderer.State> {
    private static final Identifier METAL=Identifier.fromNamespaceAndPath("mainframe","textures/block/cable_fittings.png");

    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(WireRegistration.CLIPS.get(), context->new ClipRenderer());
    }

    static final class State extends BlockEntityRenderState {
        BlockState mount;
        int sites,turns;
    }
    @Override public State createRenderState(){return new State();}
    @Override public void extractRenderState(NativeClips clips,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(clips,state,partial,camera,overlay);
        state.mount=clips.getBlockState();
        state.sites=clips.sites;
        state.turns=CablePreview.turns(clips);
    }
    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera){
        collector.submitCustomGeometry(pose,RenderTypes.entitySolid(METAL),(matrix,vertices)->
                ClipMesh.draw(matrix,vertices,state.mount,state.sites,state.turns,state.lightCoords,
                        net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY));
    }
}
