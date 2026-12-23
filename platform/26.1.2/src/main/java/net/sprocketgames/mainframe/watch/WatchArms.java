package net.sprocketgames.mainframe.watch;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class WatchArms extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final ContextKey<Float> RAISE = new ContextKey<>(Identifier.fromNamespaceAndPath("mainframe", "watch_raise"));
    private static PlayerModel wideArm, slimArm;
    private final EquipmentAssetManager equipment;

    private WatchArms(AvatarRenderer<AbstractClientPlayer> parent, EquipmentAssetManager equipment) {
        super(parent);
        this.equipment = equipment;
    }

    static void install(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.AddLayers event) -> {
            wideArm = new PlayerModel(event.getContext().bakeLayer(ModelLayers.PLAYER), false);
            slimArm = new PlayerModel(event.getContext().bakeLayer(ModelLayers.PLAYER_SLIM), true);
            for (var skin : event.getSkins()) {
                AvatarRenderer<AbstractClientPlayer> renderer = event.getPlayerRenderer(skin);
                if (renderer != null) renderer.addLayer(new WatchArms(renderer, event.getContext().getEquipmentAssets()));
            }
        });
        // The body, armour and layer may be submitted and drawn at different times.
        NeoForge.EVENT_BUS.addListener((RenderPlayerEvent.Pre<?> event) -> {
            var state = event.getRenderState();
            if (WatchClient.worn(state.id)) state.setRenderData(RAISE, WatchClient.raise(state.id));
        });
        NeoForge.EVENT_BUS.addListener(WatchWrist::hand);
        NeoForge.EVENT_BUS.addListener(WatchWrist::crosshair);
    }

    public static float raise(AvatarRenderState state) {
        Float value = state.getRenderData(RAISE);
        return value == null ? 0 : value;
    }

    static void firstPerson(AbstractClientPlayer player, RenderHandEvent event, boolean left) {
        var pose = event.getPoseStack();
        var collector = event.getSubmitNodeCollector();
        boolean slim = player.getSkin().model() == PlayerModelType.SLIM;
        var model = slim ? slimArm : wideArm;
        var arm = left ? model.leftArm : model.rightArm;
        var sleeve = left ? model.leftSleeve : model.rightSleeve;
        sleeve.visible = player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE);
        pose.pushPose();
        WatchWrist.skin(pose, arm, left, slim);
        var skin = player.getSkin().body().texturePath();
        collector.submitModelPart(arm, pose, RenderTypes.entityTranslucent(skin), event.getPackedLight(), OverlayTexture.NO_OVERLAY, null);
        pose.popPose();
        int id = player.getId();
        collector.submitCustomGeometry(pose, RenderTypes.textBackground(), (matrix, vertices) ->
                WatchFace.draw(new WatchMesh(matrix, vertices), id, true, slim, false, left));
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yaw, float pitch) {
        int id = state.id;
        if (!WatchClient.worn(id) || state.isInvisible || state.isSpectator) return;
        boolean left = state.mainArm == HumanoidArm.RIGHT;
        boolean slim = state.skin.model() == PlayerModelType.SLIM;
        // Wings also occupy the chest slot, but leave the wrist bare.
        var chest = state.chestEquipment.get(DataComponents.EQUIPPABLE);
        boolean armour = chest != null && chest.assetId().isPresent()
                && !equipment.get(chest.assetId().get()).getLayers(EquipmentClientInfo.LayerType.HUMANOID).isEmpty();
        pose.pushPose();
        getParentModel().root().translateAndRotate(pose);
        WatchWrist.attach(pose, left ? getParentModel().leftArm : getParentModel().rightArm, left, slim, armour);
        collector.submitCustomGeometry(pose, RenderTypes.textBackground(), (matrix, vertices) ->
                WatchFace.draw(new WatchMesh(matrix, vertices), id, false, slim, armour, left));
        pose.popPose();
    }
}
