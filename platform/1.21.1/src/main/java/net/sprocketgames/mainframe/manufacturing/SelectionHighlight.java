package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

@EventBusSubscriber(modid="mainframe", value=Dist.CLIENT)
final class SelectionHighlight {
    @SubscribeEvent
    static void draw(RenderHighlightEvent.Block event) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var pos = event.getTarget().getBlockPos();
        var shape = SelectionOutline.detail(level.getBlockState(pos));
        if (shape == null) return;

        var camera = event.getCamera().getPosition();
        double x = pos.getX() - camera.x;
        double y = pos.getY() - camera.y;
        double z = pos.getZ() - camera.z;
        var pose = event.getPoseStack().last();
        var lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        shape.forAllEdges((x0, y0, z0, x1, y1, z1) -> {
            float dx = (float) Math.signum(x1 - x0);
            float dy = (float) Math.signum(y1 - y0);
            float dz = (float) Math.signum(z1 - z0);
            lines.addVertex(pose, (float)(x+x0), (float)(y+y0), (float)(z+z0))
                    .setColor(0x66000000).setNormal(pose, dx, dy, dz);
            lines.addVertex(pose, (float)(x+x1), (float)(y+y1), (float)(z+z1))
                    .setColor(0x66000000).setNormal(pose, dx, dy, dz);
        });
        event.setCanceled(true);
    }
}
