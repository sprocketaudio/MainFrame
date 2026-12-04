package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.gui.GuiGraphics;

final class CrtLogoutScreen extends CrtLogout {
    CrtLogoutScreen(boolean crt) { super(crt); }

    @Override public void renderBackground(GuiGraphics graphics, int mx, int my, float partial) {}
    @Override public void render(GuiGraphics graphics, int mx, int my, float partial) {
        drawTransition(graphics::fill);
    }
}
