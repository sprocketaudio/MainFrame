package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;

@EventBusSubscriber(modid="mainframe", value=Dist.CLIENT)
final class SelectionHighlight {
    @SubscribeEvent
    static void extract(ExtractBlockOutlineRenderStateEvent event) {
        var shape = SelectionOutline.detail(event.getBlockState());
        if (shape == null) return;

        event.addCustomRenderer((state, buffers, pose, translucent, level) -> {
            if (state.isTranslucent() != translucent) return false;
            var camera = level.cameraRenderState.pos;
            double x = state.pos().getX() - camera.x;
            double y = state.pos().getY() - camera.y;
            double z = state.pos().getZ() - camera.z;
            if (state.highContrast()) {
                ShapeRenderer.renderShape(pose, buffers.getBuffer(RenderTypes.secondaryBlockOutline()),
                        shape, x, y, z, 0xff000000, 7.0f);
            }
            float width = Minecraft.getInstance().gameRenderer.getGameRenderState().windowRenderState.appropriateLineWidth;
            ShapeRenderer.renderShape(pose, buffers.getBuffer(RenderTypes.lines()),
                    shape, x, y, z, state.highContrast() ? 0xff57ffe1 : 0x66000000, width);
            buffers.endLastBatch();
            return true;
        });
    }
}
