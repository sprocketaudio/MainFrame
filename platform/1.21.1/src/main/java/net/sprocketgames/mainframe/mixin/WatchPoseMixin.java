package net.sprocketgames.mainframe.mixin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.sprocketgames.mainframe.watch.WatchClient;
import net.sprocketgames.mainframe.watch.WatchWrist;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class WatchPoseMixin {
    // PlayerModel copies this pose to the sleeve before the armour layer copies it.
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void mainframe$raiseWrist(LivingEntity entity, float swing, float amount, float age, float yaw, float pitch, CallbackInfo ci) {
        if (!(entity instanceof AbstractClientPlayer player) || !((Object) this instanceof PlayerModel<?> model)) return;
        boolean left = player.getMainArm() == HumanoidArm.RIGHT;
        WatchWrist.animate(left ? model.leftArm : model.rightArm, left, WatchClient.raise(player.getId()));
    }
}
