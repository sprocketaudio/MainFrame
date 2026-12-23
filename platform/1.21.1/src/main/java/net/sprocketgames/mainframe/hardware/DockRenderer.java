package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.wear.Visors;

@EventBusSubscriber(modid="mainframe",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class DockRenderer implements BlockEntityRenderer<CpuPlatform> {
    private static final ResourceLocation SPINE=ResourceLocation.fromNamespaceAndPath("mainframe","textures/block/cartridge_spine.png");
    private static final ResourceLocation CHARGE=ResourceLocation.fromNamespaceAndPath("mainframe","textures/block/dock_charge.png");

    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event){
        event.registerBlockEntityRenderer(CpuPlatform.CONTROL.get(),context->new DockRenderer());
    }

    @Override public boolean shouldRender(CpuPlatform dock,Vec3 camera){
        return (dock.dockCharge>=0 || dock.moduleMask()!=0)
                && BlockEntityRenderer.super.shouldRender(dock,camera);
    }

    @Override public void render(CpuPlatform dock,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        int mask=dock.moduleMask();
        if(mask!=0){
            pose.pushPose();
            CartridgeRack.orient(pose,dock.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING));
            CartridgeRack.draw(pose.last(),buffers.getBuffer(net.minecraft.client.renderer.RenderType.entitySolid(SPINE)),
                    mask,light,overlay);
            pose.popPose();
            return;
        }
        if(dock.dockCharge<0)return;
        var facing=dock.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        if(dock.dockCharge>0){
            pose.pushPose();
            CartridgeRack.orient(pose,facing);
            DockPose.indicators(pose.last(),buffers.getBuffer(net.minecraft.client.renderer.RenderType.entitySolid(CHARGE)),
                    dock.dockCharge,overlay);
            pose.popPose();
        }
        var stack=new ItemStack(Visors.basic());
        pose.pushPose();
        DockPose.seat(pose,facing);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack,ItemDisplayContext.NONE,light,overlay,pose,buffers,dock.getLevel(),0);
        pose.popPose();
    }
}
