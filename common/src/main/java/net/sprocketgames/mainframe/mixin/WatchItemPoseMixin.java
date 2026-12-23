package net.sprocketgames.mainframe.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.watch.WatchWrist;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class WatchItemPoseMixin {
    // Apply inside vanilla's balanced hand pose so the other hand never inherits the translation.
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void mainframe$lowerItem(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand,
            float swing, ItemStack stack, float equip, PoseStack pose, @Coerce Object output, int light, CallbackInfo ci) {
        WatchWrist.lowerItem(player, hand, pose);
    }
}
