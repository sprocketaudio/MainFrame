package net.sprocketgames.mainframe.manufacturing;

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
public final class InjectorRenderer implements BlockEntityRenderer<NativeInjector,InjectorRenderer.State> {
    private static final Identifier FLUX=Identifier.fromNamespaceAndPath("mainframe","textures/block/attachment_mineral_flux_fill.png");
    private static final Identifier SALTS=Identifier.fromNamespaceAndPath("mainframe","textures/block/attachment_cinder_salts_fill.png");

    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Mainframe.INJECTOR_ENTITY.get(), context->new InjectorRenderer());
    }

    static final class State extends BlockEntityRenderState {
        BlockState chamber;
        InjectorEntity.ReagentFill fill;
    }

    @Override public State createRenderState() {
        return new State();
    }

    @Override public boolean shouldRender(NativeInjector attachment, Vec3 camera) {
        return (attachment.module==Kind.DIMENSIONAL || attachment.reagentFill().visible())
                && BlockEntityRenderer.super.shouldRender(attachment,camera);
    }

    @Override public void extractRenderState(NativeInjector attachment,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(attachment,state,partial,camera,overlay);
        state.chamber=attachment.getBlockState();
        state.fill=attachment.module==Kind.DIMENSIONAL?null:attachment.reagentFill();
    }

    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera) {
        var fill=state.fill;
        if(fill!=null && !fill.visible())return;
        pose.pushPose();
        AttachmentRenderPose.orient(pose,state.chamber);
        if(fill==null)collector.submitCustomGeometry(pose,RenderTypes.endPortal(),DimensionalChamber::draw);
        else {
            var facing=state.chamber.getValue(BlockStateProperties.FACING);
            int light=state.lightCoords;
            collector.submitCustomGeometry(pose,RenderTypes.entitySolid(fill.cinderSalts()?SALTS:FLUX),
                    (matrix,vertices)->ReagentChamber.draw(matrix,vertices,facing,fill.fraction(),light,
                            net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY));
        }
        pose.popPose();
    }
}
