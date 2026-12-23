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
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;

final class VisorLayer extends RenderLayer<AbstractClientPlayer,PlayerModel<AbstractClientPlayer>> {
    VisorLayer(PlayerRenderer parent){super(parent);}
    static void register(EntityRenderersEvent.AddLayers event){
        for(var skin:event.getSkins()){
            PlayerRenderer renderer=event.getSkin(skin);
            if(renderer!=null)renderer.addLayer(new VisorLayer(renderer));
        }
    }
    @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,AbstractClientPlayer player,
            float swing,float amount,float partial,float age,float yaw,float pitch){
        int tier=VisorClient.tiers.getOrDefault(player.getId(),0);
        if(tier==0 || player.isInvisible())return;
        // Minecraft renders the helmet slot itself. Only Curios needs this extra layer.
        if(Visors.isVisor(player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)))return;
        var item=new ItemStack(Visors.basic());
        pose.pushPose();
        getParentModel().head.translateAndRotate(pose);
        pose.translate(0,-.25f,0);
        // Match the vanilla head transform, including its 5/8 item scale.
        pose.scale(-.625f,-.625f,.625f);
        Minecraft.getInstance().getItemRenderer().renderStatic(item,ItemDisplayContext.HEAD,light,
                OverlayTexture.NO_OVERLAY,pose,buffers,player.level(),player.getId());
        pose.popPose();
    }
}
