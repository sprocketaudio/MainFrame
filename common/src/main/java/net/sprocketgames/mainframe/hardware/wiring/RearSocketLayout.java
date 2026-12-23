package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** The Connection Tool's concealed sockets use the same geometry for drawing and selection. */
final class RearSocketLayout {
    static final double HALF_WIDTH = .061;
    static final double HALF_HEIGHT = .042;
    static final int MAX_SLOTS = 16;

    private RearSocketLayout() {}

    static Vec3 centre(BlockPos wall, Direction face, int total, int slot) {
        int columns = total == 4 ? 2 : Math.min(3, total);
        int rows = (total + columns - 1) / columns;
        double x = (slot % columns - (columns - 1) * .5) * .18;
        double y = .12 + ((rows - 1) * .5 - slot / columns) * .14;
        return wall.getCenter().add(PortGeometry.normal(face).scale(.465))
                .add(JackFixtureBlock.right(face).scale(x)).add(JackFixtureBlock.up(face).scale(y));
    }

    static Vec3 stubTip(BlockPos wall,Direction face,int total,int slot) {
        return centre(wall,face,total,slot).subtract(PortGeometry.normal(face).scale(.465-.25));
    }

    static int hit(BlockPos wall, Direction face, int total, Vec3 eye, Vec3 view, double reach) {
        var normal = PortGeometry.normal(face);
        double towardsFace = view.dot(normal);
        if (Math.abs(towardsFace) < 1e-6) return -1;
        double distance = centre(wall, face, total, 0).subtract(eye).dot(normal) / towardsFace;
        if (distance < 0 || distance > reach) return -1;
        var point = eye.add(view.scale(distance));
        var right = JackFixtureBlock.right(face);
        var up = JackFixtureBlock.up(face);
        for (int slot = 0; slot < total; slot++) {
            var delta = point.subtract(centre(wall, face, total, slot));
            if (Math.abs(delta.dot(right)) <= HALF_WIDTH && Math.abs(delta.dot(up)) <= HALF_HEIGHT) return slot;
        }
        return -1;
    }
}
