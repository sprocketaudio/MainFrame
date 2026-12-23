package net.sprocketgames.mainframe.watch;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

record WatchMesh(PoseStack.Pose pose, VertexConsumer vertices) implements WatchFace.Mesh {
    @Override
    public void face(float x1, float y1, float x2, float y2, float z, int color) {
        point(x1, y1, z, color);
        point(x2, y1, z, color);
        point(x2, y2, z, color);
        point(x1, y2, z, color);
    }

    @Override
    public void box(float x1, float y1, float z1, float x2, float y2, float z2, int color) {
        face(x1, y1, x2, y2, z2, color);
        face(x2, y1, x1, y2, z1, shade(color, 175));
        int side = shade(color, 211);
        point(x1, y1, z1, side);
        point(x1, y1, z2, side);
        point(x1, y2, z2, side);
        point(x1, y2, z1, side);
        point(x2, y1, z2, side);
        point(x2, y1, z1, side);
        point(x2, y2, z1, side);
        point(x2, y2, z2, side);
        int top = shade(color, 237);
        point(x1, y2, z2, top);
        point(x2, y2, z2, top);
        point(x2, y2, z1, top);
        point(x1, y2, z1, top);
        int bottom = shade(color, 165);
        point(x1, y1, z1, bottom);
        point(x2, y1, z1, bottom);
        point(x2, y1, z2, bottom);
        point(x1, y1, z2, bottom);
    }

    private void point(float x, float y, float z, int color) {
        vertices.addVertex(pose, x, y, z).setColor(color).setLight(0xF000F0);
    }

    private static int shade(int color, int scale) {
        return (color & 0xff000000) | (((color & 0xff00ff) * scale >>> 8) & 0xff00ff)
                | (((color & 0xff00) * scale >>> 8) & 0xff00);
    }
}
