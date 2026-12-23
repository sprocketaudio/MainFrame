package net.sprocketgames.mainframe.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.watch.WatchClient;
import net.sprocketgames.mainframe.watch.Watches;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerItemInHandLayer.class)
abstract class WatchHeldMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void mainframe$stowItem(LivingEntity entity, ItemStack stack, ItemDisplayContext context, HumanoidArm arm,
                                    PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (arm != entity.getMainArm() && WatchClient.worn(entity.getId())
                && (Watches.isWatch(stack) || WatchClient.raise(entity.getId()) > 0)) ci.cancel();
    }
}
