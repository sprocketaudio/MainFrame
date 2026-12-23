package net.sprocketgames.mainframe.mixin;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.sprocketgames.mainframe.watch.WatchArms;
import net.sprocketgames.mainframe.watch.WatchWrist;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
abstract class WatchPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void mainframe$raiseWrist(AvatarRenderState state, CallbackInfo ci) {
        var model = (PlayerModel) (Object) this;
        boolean left = state.mainArm == HumanoidArm.RIGHT;
        WatchWrist.animate(left ? model.leftArm : model.rightArm, left, WatchArms.raise(state));
    }
}
