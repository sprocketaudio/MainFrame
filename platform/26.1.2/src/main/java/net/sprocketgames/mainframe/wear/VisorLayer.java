package net.sprocketgames.mainframe.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;

final class VisorLayer extends RenderLayer<AvatarRenderState,PlayerModel> {
    VisorLayer(AvatarRenderer<AbstractClientPlayer> parent){super(parent);}
    static void register(EntityRenderersEvent.AddLayers event){
        for(var skin:event.getSkins()){
            AvatarRenderer<AbstractClientPlayer> renderer=event.getPlayerRenderer(skin);
            if(renderer!=null)renderer.addLayer(new VisorLayer(renderer));
        }
    }
    @Override public void submit(PoseStack pose,SubmitNodeCollector collector,int light,AvatarRenderState state,float yaw,float pitch){
        int tier=VisorClient.tiers.getOrDefault(state.id,0);
        var mc=Minecraft.getInstance();
        if(tier==0 || state.isInvisible || mc.level==null || !(mc.level.getEntity(state.id) instanceof AbstractClientPlayer player))return;
        // Minecraft renders the helmet slot itself. Only Curios needs this extra layer.
        if(Visors.isVisor(player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)))return;
        var item=new ItemStack(Visors.basic());
        var model=new ItemStackRenderState();
        mc.getItemModelResolver().updateForLiving(model,item,ItemDisplayContext.HEAD,player);
        pose.pushPose();
        getParentModel().root().translateAndRotate(pose);
        getParentModel().translateToHead(pose);
        pose.translate(0,-.25f,0);
        // Match the vanilla head transform, including its 5/8 item scale.
        pose.scale(-.625f,-.625f,.625f);
        model.submit(pose,collector,light,OverlayTexture.NO_OVERLAY,state.outlineColor);
        pose.popPose();
    }
}
