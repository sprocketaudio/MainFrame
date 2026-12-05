package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.gui.GuiGraphicsExtractor;

final class CrtLogoutScreen extends CrtLogout {
    CrtLogoutScreen(boolean crt) { super(crt); }

    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mx, int my, float partial) {}
    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mx, int my, float partial) {
        drawTransition(graphics::fill);
    }
}
