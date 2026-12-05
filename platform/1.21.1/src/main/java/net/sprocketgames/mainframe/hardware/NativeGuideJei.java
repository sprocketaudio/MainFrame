package net.sprocketgames.mainframe.hardware;

import mezz.jei.api.JeiPlugin;
import net.minecraft.resources.ResourceLocation;

@JeiPlugin
public final class NativeGuideJei extends GuideJei {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("mainframe", "construction_guide");
    }
}
