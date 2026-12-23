package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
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
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class DockRenderer implements BlockEntityRenderer<CpuPlatform,DockRenderer.State> {
    private static final Identifier SPINE=Identifier.fromNamespaceAndPath("mainframe","textures/block/cartridge_spine.png");
    private static final Identifier CHARGE=Identifier.fromNamespaceAndPath("mainframe","textures/block/dock_charge.png");

    @SubscribeEvent static void register(EntityRenderersEvent.RegisterRenderers event){
        event.registerBlockEntityRenderer(CpuPlatform.CONTROL.get(),context->new DockRenderer());
    }

    @Override public boolean shouldRender(CpuPlatform dock,Vec3 camera){
        return (dock.dockCharge>=0 || dock.moduleMask()!=0)
                && BlockEntityRenderer.super.shouldRender(dock,camera);
    }

    static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item=new ItemStackRenderState();
        net.minecraft.core.Direction facing;
        int charge=-1,mask;
    }
    @Override public State createRenderState(){return new State();}

    @Override public void extractRenderState(CpuPlatform dock,State state,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(dock,state,partial,camera,overlay);
        state.charge=dock.dockCharge;
        state.mask=dock.moduleMask();
        if(state.charge<0 && state.mask==0)return;
        state.facing=dock.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        if(state.mask!=0)return;
        var stack=new ItemStack(Visors.basic());
        var mc=Minecraft.getInstance();
        mc.getItemModelResolver().updateForTopItem(state.item,stack,ItemDisplayContext.NONE,mc.level,null,0);
    }

    @Override public void submit(State state,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera){
        if(state.mask!=0){
            pose.pushPose();
            CartridgeRack.orient(pose,state.facing);
            int mask=state.mask,light=state.lightCoords;
            collector.submitCustomGeometry(pose,net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(SPINE),
                    (matrix,vertices)->CartridgeRack.draw(matrix,vertices,mask,light,OverlayTexture.NO_OVERLAY));
            pose.popPose();
            return;
        }
        if(state.charge<0)return;
        if(state.charge>0){
            pose.pushPose();
            CartridgeRack.orient(pose,state.facing);
            int charge=state.charge;
            collector.submitCustomGeometry(pose,net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(CHARGE),
                    (matrix,vertices)->DockPose.indicators(matrix,vertices,charge,OverlayTexture.NO_OVERLAY));
            pose.popPose();
        }
        pose.pushPose();
        DockPose.seat(pose,state.facing);
        state.item.submit(pose,collector,state.lightCoords,OverlayTexture.NO_OVERLAY,0);
        pose.popPose();
    }
}
