package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.audio.MachineMix.Cue;
import net.sprocketgames.mainframe.audio.MachineMix.Voice;

/** Client-side readings of the same productive-work indicator and animation clocks used for drawing. */
public final class ManufacturingAudio {
    private ManufacturingAudio() {}

    public static Cue sample(BlockEntity entity) {
        if (!(entity instanceof NativeMachine machine) || machine.isRemoved() || machine.getLevel() == null) return null;
        var state = machine.getBlockState();
        if (!(state.getBlock() instanceof MachineBlock)) return null;
        boolean lit = state.getValue(BlockStateProperties.LIT);
        if (machine.kind == MachineKind.PRESS) {
            return press(PressMotion.of(machine).sample(machine.getLevel().getGameTime(), lit));
        }
        int ticks = 0;
        if (lit) {
            var atlas = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
            // Keep the active bed audible if the atlas clock is temporarily unavailable on reload.
            if (atlas instanceof LaserSheet.AtlasClock clock) ticks = clock.mainframe$animationTicks();
        }
        return animated(machine.kind, lit, ticks);
    }

    static Cue press(PressMotion.Movement ram) {
        // Travel per tick peaks just under 3/16 of a stroke. Keep a quiet hydraulic bed during holds.
        float speed = Math.min(1, Math.abs(ram.travel()) * (16f / 3));
        float level = .22f + (ram.travel() < 0 ? .55f : .75f) * speed;
        return new Cue(Voice.PRESS, ram.running() ? level : 0, 1 + .02f * speed, ram.contact());
    }

    // generate_extractor.py selects these jaw positions for six two-tick frames and a five-tick rest.
    private static final float[] JAWS = {0, .5f, 1, 1, .5f, 0, 0};

    static Cue animated(MachineKind kind, boolean lit, int ticks) {
        return switch (kind) {
            case EXTRACTOR -> {
                float closure = JAWS[Math.min(6, (ticks % 17) / 2)];
                yield new Cue(Voice.EXTRACTOR, lit ? .63f + .33f * closure : 0, 1 - .018f * closure, false);
            }
            case LASER -> {
                float scan = LaserSheet.scanFraction(ticks);
                float focus = 4 * scan * (1 - scan);
                yield new Cue(Voice.LASER, lit ? .74f + .22f * focus : 0, 1 + .012f * focus, false);
            }
            case FURNACE, SYNTHESISER, BIO_SYNTHESISER -> {
                // generate_manufacturing.py uses this envelope for furnace glow and the synthesis emitters.
                int period = 24 * 3;
                float phase = (float) (.5 - .5 * Math.cos(Math.TAU * (ticks % period) / period));
                yield kind == MachineKind.FURNACE
                        ? new Cue(Voice.FURNACE, lit ? .79f + .16f * phase : 0, 1, false)
                        : new Cue(Voice.SYNTHESISER, lit ? .86f + .06f * phase : 0, .995f + .01f * phase, false);
            }
            case PRESS -> throw new IllegalArgumentException("The press uses its own ram position");
        };
    }
}
