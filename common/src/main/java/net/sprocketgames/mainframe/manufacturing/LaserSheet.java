package net.sprocketgames.mainframe.manufacturing;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

public final class LaserSheet {
    private static final int FRAMES = 12;
    private static final int TICKS_PER_FRAME = 2;
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final float BED_Y = 3.015f / 16;
    private static final float EMITTER_Y = 8.75f / 16;
    private static final float EMITTER_Z = 6f / 16;
    private static final float LEFT = (2f + 12f * 3 / 16) / 16;
    private static final float RIGHT = (2f + 12f * 13 / 16) / 16;

    public interface AtlasClock {
        int mainframe$animationTicks();
    }

    private static int frame(int ticks) {
        return ticks / TICKS_PER_FRAME % FRAMES;
    }

    static float scanFraction(int ticks) {
        return frame(ticks) / (float) (FRAMES - 1);
    }

    static float scanZ(TextureAtlas atlas) {
        int frame = frame(((AtlasClock) atlas).mainframe$animationTicks());
        // The line occupies row 2 + frame on the 16-pixel bed texture.
        return (2f + 10f * (2.5f + frame) / 16) / 16;
    }

    static void draw(PoseStack.Pose pose, VertexConsumer buffer, TextureAtlasSprite indicator, float scanZ) {
        float u = (indicator.getU0() + indicator.getU1()) * 0.5f;
        float v = (indicator.getV0() + indicator.getV1()) * 0.5f;
        // The render layer accepts quads. The repeated apex leaves just one visible triangle.
        vertex(pose, buffer, LEFT, BED_Y, scanZ, u, v);
        vertex(pose, buffer, RIGHT, BED_Y, scanZ, u, v);
        vertex(pose, buffer, 0.5f, EMITTER_Y, EMITTER_Z, u, v);
        vertex(pose, buffer, 0.5f, EMITTER_Y, EMITTER_Z, u, v);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v) {
        buffer.addVertex(pose, x, y, z).setColor(255, 255, 255, 80).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
                .setNormal(pose, 0, 0, 1);
    }
}
