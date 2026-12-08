package net.sprocketgames.mainframe.manufacturing;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class PressMotion {
    private double started = Double.NaN;
    private double stopped = Double.NaN;
    private float stoppedDepth;

    float displacement(NativeMachine machine, float partial) {
        if (machine.getLevel() == null) return 0;
        double time = machine.getLevel().getGameTime() + (double) partial;
        if (machine.getBlockState().getValue(BlockStateProperties.LIT)) {
            if (Double.isNaN(started)) {
                if (!Double.isNaN(stopped) && time - stopped < 4) return raised(time);
                started = time;
                stopped = Double.NaN;
            }
            return stroke(time - started);
        }
        if (!Double.isNaN(started)) {
            stoppedDepth = stroke(time - started);
            stopped = time;
            started = Double.NaN;
        }
        return Double.isNaN(stopped) ? 0 : raised(time);
    }

    private float raised(double time) {
        return stoppedDepth * (1 - ease((time - stopped) / 4));
    }

    static float stroke(double age) {
        double tick = Math.max(0, age) % 24;
        float travel = 5.875f / 16;
        if (tick < 8) return travel * ease(tick / 8);
        if (tick < 11) return travel;
        return travel * (1 - ease((tick - 11) / 9));
    }

    private static float ease(double value) {
        float t = (float) Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static void orient(PoseStack pose, Direction facing) {
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        pose.translate(-.5, 0, -.5);
    }

    static void extendShaft(PoseStack pose, float displacement) {
        float roof = 14f / 16;
        pose.translate(0, roof, 0);
        pose.scale(1, 1 + displacement / (3f / 16), 1);
        pose.translate(0, -roof, 0);
    }
}
