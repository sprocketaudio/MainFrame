package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Opaque CRT switch-off followed by a separate fade back to the world. */
abstract class CrtLogout extends Screen {
    private static final int LINE_START_MS = 20;
    private static final int LINE_FADE_IN_MS = 45;
    private static final int POINT_START_MS = 150;
    private static final int WORLD_FADE_START_MS = 220;
    private static final int END_MS = 355;
    private static final int REDUCED_FADE_MS = 150;
    private final boolean crt;
    private long firstFrameNanos = Long.MIN_VALUE;

    CrtLogout(boolean crt) {
        super(Component.translatable("mainframe.station.log_out"));
        this.crt = crt;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }

    interface Fill { void rect(int x0,int y0,int x1,int y1,int colour); }

    void drawTransition(Fill fill) {
        long now = System.nanoTime();
        if (firstFrameNanos == Long.MIN_VALUE) firstFrameNanos = now;
        double ms = (now - firstFrameNanos) / 1_000_000d;
        if (!crt) {
            fadeWorld(fill,ms / REDUCED_FADE_MS,128);
            return;
        }
        if (ms >= WORLD_FADE_START_MS) {
            fadeWorld(fill,(ms - WORLD_FADE_START_MS) / (END_MS - WORLD_FADE_START_MS),255);
            return;
        }

        fill.rect(0, 0, width, height, 0xff000000);
        if (ms < LINE_START_MS) return;

        double contraction = Math.clamp((ms - LINE_START_MS) / (POINT_START_MS - LINE_START_MS), 0, 1);
        int lineWidth = 1 + (int) Math.round((width - 1) * (1 - contraction * contraction));
        int x = (width - lineWidth) / 2;
        int y = (height - 1) / 2;
        double rise = ease((ms - LINE_START_MS) / LINE_FADE_IN_MS);
        double decay = 1 - ease((ms - POINT_START_MS) / (WORLD_FADE_START_MS - POINT_START_MS));
        double glow = rise * decay;
        fill.rect(x, y - 1, x + lineWidth, y + 2, (int) (26 * glow) << 24 | 0x9b9b9b);
        fill.rect(x, y, x + lineWidth, y + 1, (int) (230 * glow) << 24 | 0xaaaaaa);
    }

    private void fadeWorld(Fill fill,double progress,int initialOpacity) {
        int opacity = (int) Math.round(initialOpacity * (1 - ease(progress)));
        if (opacity > 0) fill.rect(0, 0, width, height, opacity << 24);
    }

    private static double ease(double progress) {
        double t = Math.clamp(progress,0,1);
        return t * t * (3 - 2 * t);
    }

    @Override public void tick() {
        int duration = crt ? END_MS : REDUCED_FADE_MS;
        if (firstFrameNanos != Long.MIN_VALUE && System.nanoTime() - firstFrameNanos >= duration * 1_000_000L) onClose();
    }
}
