package net.sprocketgames.mainframe.hardware.wiring;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.RenderStateShard;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class WireRenderer {
    static String dimension(ClientLevel world){return world.dimension().location().toString();}
    private static final RenderType OVERLAY=RenderType.create("mainframe_concealed_wires",DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES,1536,RenderType.CompositeState.builder().setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
            .setDepthTestState(RenderStateShard.NO_DEPTH_TEST).setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .setLineState(new RenderStateShard.LineStateShard(java.util.OptionalDouble.of(2.5)))
            .setCullState(RenderStateShard.NO_CULL).createCompositeState(false));
    private static final RenderType LOCATE=RenderType.create("mainframe_locate",DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES,1536,RenderType.CompositeState.builder().setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .setLineState(new RenderStateShard.LineStateShard(java.util.OptionalDouble.of(4.0)))
            .setCullState(RenderStateShard.NO_CULL).createCompositeState(false));
    private static final RenderType CABLES=RenderType.create("mainframe_cables",DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,1536,RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_SHADER).setCullState(RenderStateShard.NO_CULL)
            .createCompositeState(false));
    @SubscribeEvent static void scroll(net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent event) {
        if(cycle(event.getScrollDeltaY()))event.setCanceled(true);
    }
    private static boolean cycle(double delta){
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.screen!=null || mc.player==null || mc.level==null || mc.player.isSpectator()
                || !mc.player.getMainHandItem().is(WireRegistration.TOOL.get()) || delta==0
                || !mc.options.keyShift.isDown())return false;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new WireView.Cycle(delta>0?1:-1));
        return true;
    }
    @SubscribeEvent static void hud(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.screen!=null || mc.player==null)return;
        var g=event.getGuiGraphics();
        if(!mc.player.getMainHandItem().is(WireRegistration.TOOL.get())){
            var guide=net.sprocketgames.mainframe.hardware.BoardOverlay.instruction();
            if(!guide.isEmpty())g.drawString(mc.font,guide,(mc.getWindow().getGuiScaledWidth()-mc.font.width(guide))/2,
                    mc.getWindow().getGuiScaledHeight()-65,0xff8be7c4,true);
            return;
        }
        var pipe=WirePicture.pipeHint();
        if(pipe!=null){
            g.drawString(mc.font,pipe,(mc.getWindow().getGuiScaledWidth()-mc.font.width(pipe))/2,
                    mc.getWindow().getGuiScaledHeight()-89,0xff8be7c4,true);
            return;
        }
        var target=WirePicture.target();
        if(target==null)return;
        if(target.trace()!=null){
            var key=target.trace().isolated()?"mainframe.wire.trace_help_reconnect":"mainframe.wire.trace_help_isolate";
            String message=net.minecraft.network.chat.Component.translatable(key).getString();
            g.drawString(mc.font,message,(mc.getWindow().getGuiScaledWidth()-mc.font.width(message))/2,
                    mc.getWindow().getGuiScaledHeight()-89,0xff8be7c4,true);
            return;
        }
        var tool=mc.player.getMainHandItem();var reel=mc.player.getOffhandItem();
        var domain=target.domain();
        var dye=net.minecraft.world.item.DyeColor.byId(Wiring.color(tool));
        String name=net.minecraft.network.chat.Component.translatable("color.minecraft."+dye.getName()).getString();
        String family=net.minecraft.network.chat.Component.translatable("mainframe.wire.family_"+domain.name().toLowerCase(java.util.Locale.ROOT)).getString();
        String label=name+"  ·  "+family+"  ×"+(reel.is(Wiring.material(domain).getItem())?reel.getCount():0);
        int x=(mc.getWindow().getGuiScaledWidth()-mc.font.width(label))/2;
        int width=mc.getWindow().getGuiScaledWidth();
        var controls=mc.font.split(WirePicture.concealedControls(),width-12);
        int y=mc.getWindow().getGuiScaledHeight()-87-controls.size()*mc.font.lineHeight;
        g.pose().pushPose();g.pose().translate(0,0,500);
        g.fill(x-14,y-3,x+mc.font.width(label)+4,y+11,0xdc162327);
        g.fill(x-11,y,x-3,y+8,0xff000000|dye.getTextureDiffuseColor());
        g.drawString(mc.font,label,x,y,0xffffffff,false);
        var reason=WirePicture.hudFault(target.pos());
        if(reason!=null && !reason.isEmpty()){
            String message=net.minecraft.network.chat.Component.translatable("mainframe.wire."+reason).getString();
            g.drawString(mc.font,message,(mc.getWindow().getGuiScaledWidth()-mc.font.width(message))/2,y-13,0xffffc3ad,true);
        }
        int controlY=y+14;
        for(var line:controls){
            g.drawString(mc.font,line,(width-mc.font.width(line))/2,controlY,0xffcad8d4,true);
            controlY+=mc.font.lineHeight;
        }
        g.pose().popPose();
    }
    @SubscribeEvent static void draw(RenderLevelStageEvent event) {
        // In 1.21.1 the solid terrain pass runs before the camera rotation is applied
        // to the shared model-view stack. Draw opaque cables before outlines and water.
        boolean drawCables=event.getStage()==RenderLevelStageEvent.Stage.AFTER_ENTITIES;
        if(!drawCables
                && event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        var mc=Minecraft.getInstance();var batches=mc.renderBuffers().bufferSource();
        var camera=event.getCamera().getPosition();var pose=event.getPoseStack().last();
        if(drawCables){
            var meshes=WirePicture.surfaces(camera,event.getFrustum());
            if(meshes.isEmpty())return;
            var type=CABLES;var buffer=batches.getBuffer(type);
            for(var mesh:meshes)for(var face:mesh){
                plugVertex(pose,buffer,face.a().subtract(camera),face.color());
                plugVertex(pose,buffer,face.b().subtract(camera),face.color());
                plugVertex(pose,buffer,face.c().subtract(camera),face.color());
                plugVertex(pose,buffer,face.d().subtract(camera),face.color());
            }
            batches.endBatch(type);
            return;
        }
        var markers=DeviceMarker.markers();
        if(!markers.isEmpty()){
            var buffer=batches.getBuffer(LOCATE);
            for(var marker:markers)line(pose,buffer,marker.start().subtract(camera),marker.end().subtract(camera),marker.color());
            batches.endBatch(LOCATE);
        }
        for(boolean hidden:new boolean[]{false,true}){
            var lines=new java.util.ArrayList<>(WirePicture.visible(hidden));
            if(hidden){
                lines.addAll(WirePicture.targetOutline());
                lines.addAll(WirePicture.obstruction());
                for(var edge:net.sprocketgames.mainframe.hardware.BoardOverlay.lines())lines.add(new WirePicture.Segment(edge.start(),edge.end(),edge.color()));
            }else {
                lines.addAll(WirePicture.jackOutline());
                lines.addAll(WirePicture.clipOutline());
            }
            if(lines.isEmpty())continue;
            var type=hidden?OVERLAY:RenderType.lines();var buffer=batches.getBuffer(type);
            lines.forEach(s->line(pose,buffer,s.start().subtract(camera),s.end().subtract(camera),s.color()));
            if(hidden) {
                var saved=new net.neoforged.neoforge.client.GlStateBackup();
                com.mojang.blaze3d.systems.RenderSystem.backupGlState(saved);
                try {
                    com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
                    batches.endBatch(type);
                } finally { com.mojang.blaze3d.systems.RenderSystem.restoreGlState(saved); }
            } else batches.endBatch(type);
        }
    }
    private static void plugVertex(PoseStack.Pose pose,VertexConsumer buffer,Vec3 point,int color) {
        buffer.addVertex(pose,(float)point.x,(float)point.y,(float)point.z).setColor(color);
    }
    private static void line(PoseStack.Pose pose,VertexConsumer buffer,Vec3 a,Vec3 b,int color) {
        var delta=b.subtract(a).normalize();
        for(var point:new Vec3[]{a,b})buffer.addVertex(pose,(float)point.x,(float)point.y,(float)point.z)
                .setColor(color).setNormal(pose,(float)delta.x,(float)delta.y,(float)delta.z);
    }
}
