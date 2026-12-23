package net.sprocketgames.mainframe.watch;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

public final class WatchWrist {
    private static final float WRIST_Y = 7.1f;

    private WatchWrist() {}

    public static void animate(ModelPart arm, boolean left, float raise) {
        if (raise <= 0) return;
        float side = left ? 1 : -1;
        arm.xRot += (-1.69f - arm.xRot) * raise;
        arm.yRot += (.49f * side - arm.yRot) * raise;
        arm.zRot += (-.35f * side - arm.zRot) * raise;
    }

    static void crosshair(RenderGuiLayerEvent.Pre event) {
        var mc = Minecraft.getInstance();
        if (VanillaGuiLayers.CROSSHAIR.equals(event.getName()) && mc.options.getCameraType().isFirstPerson()
                && mc.player != null && WatchClient.raise(mc.player.getId()) > .4f) event.setCanceled(true);
    }

    static void hand(RenderHandEvent event) {
        var player = Minecraft.getInstance().player;
        if (player == null || !WatchClient.worn(player.getId())) return;
        boolean off = event.getHand() == InteractionHand.OFF_HAND;
        boolean fallback = Watches.isWatch(player.getOffhandItem());
        if (off && (fallback || Watches.isWatch(event.getItemStack()))) event.setCanceled(true);
        if (player.isInvisible() || player.isSpectator() || player.isScoping()) return;

        float raise = WatchClient.raise(player.getId());
        if (raise <= 0 || player.isUsingItem()) return;
        boolean map = twoHandedMap(player);
        var main = player.getMainHandItem();
        // A loaded crossbow suppresses the offhand pass. Keep the main item in its own pass.
        boolean single = main.is(Items.CROSSBOW) && CrossbowItem.isCharged(main);
        if (!off && map && raise >= STOWED) event.setCanceled(true);
        if (off == single) return;
        if (off && raise >= STOWED) event.setCanceled(true);

        boolean left = player.getMainArm() == HumanoidArm.RIGHT;
        var pose = event.getPoseStack();
        pose.pushPose();
        lift(pose, left, raise);
        WatchArms.firstPerson(player, event, left);
        pose.popPose();
    }

    private static final float STOWED = .32f;

    private static boolean twoHandedMap(net.minecraft.world.entity.player.Player player) {
        return player.getMainHandItem().getItem() instanceof MapItem && player.getOffhandItem().isEmpty();
    }

    public static void lowerItem(net.minecraft.world.entity.player.Player player, InteractionHand hand, PoseStack pose) {
        if (player.isUsingItem() || player.isInvisible() || player.isSpectator()) return;
        float raise = WatchClient.raise(player.getId());
        if (raise <= 0 || hand == InteractionHand.MAIN_HAND && !twoHandedMap(player)) return;
        float t = Math.min(1, raise / STOWED);
        pose.translate(0, -1.55f * t * t * (3 - 2 * t), 0);
    }

    private static void lift(PoseStack pose, boolean left, float raise) {
        float side = left ? -1 : 1;
        float down = 1 - raise;
        float arc = 4 * raise * down;
        var window = Minecraft.getInstance().getWindow();
        float aspect = (float) Math.max(1, window.getWidth()) / Math.max(1, window.getHeight());
        float reach = Math.min(.71f, .40f * aspect);
        // Bring the elbow up first, then roll the wrist as it approaches the eye.
        float roll = down * (1 + .55f * raise);
        pose.translate(side * (reach * down + .072f * arc),
                -.94f * down + .092f * arc + .006f * raise,
                -.412f - .32f * down - .095f * arc - Math.max(0, .25f / aspect - .22f) * raise);
        pose.mulPose(Axis.ZP.rotationDegrees(side * (2 + 42 * roll + 6 * arc)));
        pose.mulPose(Axis.YP.rotationDegrees(-side * (3 + 22 * roll + 8 * arc)));
        pose.mulPose(Axis.XP.rotationDegrees(-2 - 52 * roll + 6 * arc));
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
    }

    static void skin(PoseStack pose, ModelPart arm, boolean left, boolean slim) {
        // Undo the shoulder pivot so the player's skin and watch share a wrist origin.
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate(-arm.x - center(left, slim), -arm.y - WRIST_Y, -arm.z);
        pose.scale(16, 16, 16);
    }

    static void attach(PoseStack pose, ModelPart arm, boolean left, boolean slim, boolean armour) {
        arm.translateAndRotate(pose);
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        pose.translate(center(left, slim && !armour), WRIST_Y, 0);
        pose.mulPose(Axis.YP.rotationDegrees(180));
    }

    private static float center(boolean left, boolean slim) {
        return (left ? 1 : -1) * (slim ? .5f : 1f);
    }
}
