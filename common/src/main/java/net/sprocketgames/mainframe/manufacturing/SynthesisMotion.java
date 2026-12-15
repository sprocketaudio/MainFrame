package net.sprocketgames.mainframe.manufacturing;

/** One client clock per active chamber. Work on any lane keeps the same cycle alive. */
final class SynthesisMotion {
    private static final int CYCLE = 72;
    private static final int FADE = 8;
    private double lastSample, tick, brightness;
    private float fill, opacity;

    SynthesisMotion(double time) {
        lastSample = time;
    }

    boolean sample(double time, boolean active) {
        double elapsed = Math.max(0, time - lastSample);
        lastSample += elapsed;
        // Stop adding layers immediately on shutdown. A quick restart reverses
        // the fade at the same height, even if several frames were skipped.
        if (active) {
            tick = (tick + elapsed) % CYCLE;
            brightness = Math.min(1, brightness + elapsed / 5);
        } else {
            brightness = Math.max(0, brightness - elapsed / FADE);
            if (brightness == 0) return false;
        }

        // Grow four layers, hold the finished material briefly, then dissolve before wrapping.
        fill = (float) Math.min(1, tick / 56);
        opacity = ease(brightness) * ease(tick / 5) * ease((CYCLE - tick) / 12);
        return true;
    }

    float fill() { return fill; }
    float opacity() { return opacity; }

    private static float ease(double fraction) {
        float x = (float) Math.clamp(fraction, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
