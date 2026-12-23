package net.sprocketgames.mainframe.hardware.wiring;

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

@EventBusSubscriber(modid="mainframe",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class ClipRenderer implements BlockEntityRenderer<NativeClips> {
    private static final ResourceLocation METAL=ResourceLocation.fromNamespaceAndPath("mainframe","textures/block/cable_fittings.png");

    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(WireRegistration.CLIPS.get(), context->new ClipRenderer());
    }

    @Override public void render(NativeClips clips,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        ClipMesh.draw(pose.last(),buffers.getBuffer(RenderType.entitySolid(METAL)),clips.getBlockState(),clips.sites,CablePreview.turns(clips),light,overlay);
    }
}
