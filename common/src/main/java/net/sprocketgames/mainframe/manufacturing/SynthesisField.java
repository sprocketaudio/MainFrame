package net.sprocketgames.mainframe.manufacturing;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.util.Map;
import java.util.WeakHashMap;

/** Chamber-local hologram, in model pixels. Only the pulse and motes use the sound clock. */
final class SynthesisField {
    private static final Map<NativeMachine,SynthesisMotion> MOTIONS = new WeakHashMap<>();

    private SynthesisField() {}

    static SynthesisMotion sample(NativeMachine machine, float partial) {
        if (machine.getLevel() == null) return null;
        double time = machine.getLevel().getGameTime() + (double) partial;
        boolean active = machine.getBlockState().getValue(BlockStateProperties.LIT);
        var motion = MOTIONS.get(machine);
        if (motion == null) {
            if (!active) return null;
            motion = new SynthesisMotion(time);
            MOTIONS.put(machine,motion);
        }
        if (!motion.sample(time,active)) {
            MOTIONS.remove(machine);
            return null;
        }
        return motion.opacity() > 0 ? motion : null;
    }

    static float phase(TextureAtlas atlas, float partial) {
        int ticks = ((LaserSheet.AtlasClock) atlas).mainframe$animationTicks();
        return (ticks % 72 + partial) / 72f;
    }

    static void draw(PoseStack.Pose pose, VertexConsumer out, TextureAtlasSprite lamp, float phase, float fill, float opacity) {
        // Sample the white centre of the emitter on the block atlas.
        float u = (lamp.getU0() + lamp.getU1()) * .5f;
        float v = (lamp.getV0() + lamp.getV1()) * .5f;
        float pulse = (float) (.5 - .5 * Math.cos(Math.TAU * phase));
        float surface = 5.5f + 4 * fill;
        for (int i = 0; i < 4; i++) {
            float y = 5.5f + i;
            if (surface <= y) break;
            box(pose,out,u,v,6,y,5,10,Math.min(y+.93f,surface),9,0x43a9b2,Math.round(185*opacity));
        }
        box(pose,out,u,v,5.82f,surface+.02f,4.82f,10.18f,surface+.15f,9.18f,
                0xa2f4eb,Math.round((135+58*pulse)*opacity));

        // Six inward trajectories, with no level particles or per-frame collections.
        for (int i = 0; i < 6; i++) {
            float t = (phase * 2 + i * .37f) % 1;
            float radius = 3.2f - 1.65f*t;
            double angle = Math.TAU * (i / 6.0 + .14 * t);
            float x = 8 + radius * (float)Math.cos(angle);
            float z = 7 + radius * (float)Math.sin(angle);
            float y = (i % 2 == 0 ? 4.2f : 10.8f) * (1-t) + (surface+.1f)*t;
            float size = .055f + .09f * (float)Math.sin(Math.PI*t);
            box(pose,out,u,v,x-size,y-size,z-size,x+size,y+size,z+size,0x8ce7ec,Math.round(185*opacity));
        }
    }

    private static void box(PoseStack.Pose p, VertexConsumer b, float u, float v,
                            float x, float y, float z, float X, float Y, float Z, int colour, int alpha) {
        if (alpha == 0) return;
        // Vary the brightness by face to keep the volume legible in full-bright rendering.
        int side = ((colour & 0xfcfcfc) >>> 2) * 3;
        int top = colour | 0x385050;
        point(p,b,u,v,x,y,z,colour,alpha);
        point(p,b,u,v,x,Y,z,colour,alpha);
        point(p,b,u,v,X,Y,z,colour,alpha);
        point(p,b,u,v,X,y,z,colour,alpha);
        point(p,b,u,v,X,y,Z,colour,alpha);
        point(p,b,u,v,X,Y,Z,colour,alpha);
        point(p,b,u,v,x,Y,Z,colour,alpha);
        point(p,b,u,v,x,y,Z,colour,alpha);
        point(p,b,u,v,x,y,Z,side,alpha);
        point(p,b,u,v,x,Y,Z,side,alpha);
        point(p,b,u,v,x,Y,z,side,alpha);
        point(p,b,u,v,x,y,z,side,alpha);
        point(p,b,u,v,X,y,z,side,alpha);
        point(p,b,u,v,X,Y,z,side,alpha);
        point(p,b,u,v,X,Y,Z,side,alpha);
        point(p,b,u,v,X,y,Z,side,alpha);
        point(p,b,u,v,x,Y,z,top,alpha);
        point(p,b,u,v,x,Y,Z,top,alpha);
        point(p,b,u,v,X,Y,Z,top,alpha);
        point(p,b,u,v,X,Y,z,top,alpha);
        point(p,b,u,v,x,y,Z,side,alpha);
        point(p,b,u,v,x,y,z,side,alpha);
        point(p,b,u,v,X,y,z,side,alpha);
        point(p,b,u,v,X,y,Z,side,alpha);
    }

    private static void point(PoseStack.Pose p, VertexConsumer b, float u, float v,
                              float x, float y, float z, int colour, int alpha) {
        b.addVertex(p,x/16,y/16,z/16).setColor(colour >> 16,colour >> 8 & 255,colour & 255,alpha)
                .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(p,0,0,1);
    }
}
