package net.sprocketgames.mainframe.hardware;

import mezz.jei.api.JeiPlugin;
import net.minecraft.resources.Identifier;

@JeiPlugin
public final class NativeGuideJei extends GuideJei {
    @Override
    public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath("mainframe", "construction_guide");
    }
}
