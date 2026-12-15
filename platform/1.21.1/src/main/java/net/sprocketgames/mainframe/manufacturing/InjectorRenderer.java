package net.sprocketgames.mainframe.manufacturing;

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
public final class InjectorRenderer implements BlockEntityRenderer<NativeInjector> {
    private static final ResourceLocation FLUX=ResourceLocation.fromNamespaceAndPath("mainframe","textures/block/attachment_mineral_flux_fill.png");
    private static final ResourceLocation SALTS=ResourceLocation.fromNamespaceAndPath("mainframe","textures/block/attachment_cinder_salts_fill.png");

    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Mainframe.INJECTOR_ENTITY.get(), context->new InjectorRenderer());
    }

    @Override public boolean shouldRender(NativeInjector attachment, Vec3 camera) {
        return (attachment.module==Kind.DIMENSIONAL || attachment.reagentFill().visible())
                && BlockEntityRenderer.super.shouldRender(attachment,camera);
    }

    @Override public void render(NativeInjector attachment,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        var fill=attachment.reagentFill();
        if(attachment.module!=Kind.DIMENSIONAL && !fill.visible())return;
        var state=attachment.getBlockState();
        pose.pushPose();
        AttachmentRenderPose.orient(pose,state);
        if(attachment.module==Kind.DIMENSIONAL)DimensionalChamber.draw(pose.last(),buffers.getBuffer(RenderType.endPortal()));
        else ReagentChamber.draw(pose.last(),buffers.getBuffer(RenderType.entitySolid(fill.cinderSalts()?SALTS:FLUX)),
                state.getValue(BlockStateProperties.FACING),fill.fraction(),light,overlay);
        pose.popPose();
    }
}
