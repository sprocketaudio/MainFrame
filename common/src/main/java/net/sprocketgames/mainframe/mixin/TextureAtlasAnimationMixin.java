package net.sprocketgames.mainframe.mixin;

import net.minecraft.client.renderer.texture.TextureAtlas;
import net.sprocketgames.mainframe.manufacturing.LaserSheet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureAtlas.class)
abstract class TextureAtlasAnimationMixin implements LaserSheet.AtlasClock {
    @Unique private int mainframe$animationTicks;

    @Override public int mainframe$animationTicks() {
        return mainframe$animationTicks;
    }

    @Inject(method = "upload", at = @At("RETURN"))
    private void mainframe$resetAnimationClock(CallbackInfo ci) {
        mainframe$animationTicks = 0;
    }

    @Inject(method = "cycleAnimationFrames", at = @At("RETURN"))
    private void mainframe$advanceAnimationClock(CallbackInfo ci) {
        mainframe$animationTicks = (mainframe$animationTicks + 1) & Integer.MAX_VALUE;
    }
}
