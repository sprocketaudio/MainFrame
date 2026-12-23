package net.sprocketgames.mainframe.watch;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ArmorItem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;

final class WatchArms extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static PlayerModel<AbstractClientPlayer> wideArm, slimArm;

    private WatchArms(PlayerRenderer parent) {
        super(parent);
    }

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.AddLayers event) -> {
            wideArm = new PlayerModel<>(event.getContext().bakeLayer(ModelLayers.PLAYER), false);
            slimArm = new PlayerModel<>(event.getContext().bakeLayer(ModelLayers.PLAYER_SLIM), true);
            for (var skin : event.getSkins()) {
                PlayerRenderer renderer = event.getSkin(skin);
                if (renderer != null) renderer.addLayer(new WatchArms(renderer));
            }
        });
        NeoForge.EVENT_BUS.addListener(WatchWrist::hand);
        NeoForge.EVENT_BUS.addListener(WatchWrist::crosshair);
    }

    static void firstPerson(AbstractClientPlayer player, RenderHandEvent event, boolean left) {
        var pose = event.getPoseStack();
        var buffers = event.getMultiBufferSource();
        boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
        var model = slim ? slimArm : wideArm;
        var arm = left ? model.leftArm : model.rightArm;
        pose.pushPose();
        WatchWrist.skin(pose, arm, left, slim);
        var skin = player.getSkin().texture();
        arm.render(pose, buffers.getBuffer(RenderType.entitySolid(skin)), event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        if (player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)) {
            var sleeve = left ? model.leftSleeve : model.rightSleeve;
            sleeve.render(pose, buffers.getBuffer(RenderType.entityTranslucent(skin)), event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
        WatchFace.draw(new WatchMesh(pose.last(), buffers.getBuffer(RenderType.textBackground())),
                player.getId(), true, slim, false, left);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float swing, float amount, float partial, float age, float yaw, float pitch) {
        if (!WatchClient.worn(player.getId()) || player.isInvisible() || player.isSpectator()) return;
        boolean left = player.getMainArm() == HumanoidArm.RIGHT;
        boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
        boolean armour = player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ArmorItem;
        pose.pushPose();
        WatchWrist.attach(pose, left ? getParentModel().leftArm : getParentModel().rightArm, left, slim, armour);
        WatchFace.draw(new WatchMesh(pose.last(), buffers.getBuffer(RenderType.textBackground())),
                player.getId(), false, slim, armour, left);
        pose.popPose();
    }
}
