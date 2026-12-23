package net.sprocketgames.mainframe.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.watch.WatchArms;
import net.sprocketgames.mainframe.watch.WatchClient;
import net.sprocketgames.mainframe.watch.Watches;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerItemInHandLayer.class)
abstract class WatchHeldMixin {
    @Inject(method = "submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V", at = @At("HEAD"), cancellable = true)
    private void mainframe$stowItem(AvatarRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm,
                                    PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (arm != state.mainArm && WatchClient.worn(state.id)
                && (Watches.isWatch(stack) || WatchArms.raise(state) > 0)) ci.cancel();
    }
}
