package net.sprocketgames.mainframe.manufacturing;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/** Two portal faces just outside the static field in the attachment model. */
final class DimensionalChamber {
    private static final float WEST=6.4375f/16, EAST=9.5625f/16;
    private static final float FLOOR=5.25f/16, CEILING=10.75f/16;
    private static final float FRONT=4.75f/16, REAR=11.25f/16;

    private DimensionalChamber() {}

    static void draw(PoseStack.Pose pose, VertexConsumer vertices) {
        var matrix=pose.pose();
        vertices.addVertex(matrix,WEST,FLOOR,FRONT);
        vertices.addVertex(matrix,WEST,FLOOR,REAR);
        vertices.addVertex(matrix,WEST,CEILING,REAR);
        vertices.addVertex(matrix,WEST,CEILING,FRONT);
        vertices.addVertex(matrix,EAST,FLOOR,REAR);
        vertices.addVertex(matrix,EAST,FLOOR,FRONT);
        vertices.addVertex(matrix,EAST,CEILING,FRONT);
        vertices.addVertex(matrix,EAST,CEILING,REAR);
    }
}
