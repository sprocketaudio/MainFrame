package net.sprocketgames.mainframe.hardware.wiring;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.RenderPipelines;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class WireRenderer {
    static String dimension(ClientLevel world){return world.dimension().identifier().toString();}
    private static final RenderPipeline PIPE=RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("mainframe","pipeline/concealed_wires"))
            .withDepthStencilState(java.util.Optional.empty()).build();
    private static final RenderPipeline CABLE_PIPE=RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("mainframe","pipeline/cables"))
            .withVertexShader("core/position_color").withFragmentShader("core/position_color")
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS)
            .withDepthStencilState(DepthStencilState.DEFAULT).withCull(false).build();
    private static final RenderType OVERLAY=RenderType.create("mainframe_concealed_wires",RenderSetup.builder(PIPE).createRenderSetup());
    private static final RenderType CABLES=RenderType.create("mainframe_cables",RenderSetup.builder(CABLE_PIPE).createRenderSetup());
    @SubscribeEvent static void pipelines(RegisterRenderPipelinesEvent event){event.registerPipeline(PIPE);event.registerPipeline(CABLE_PIPE);}
    @SubscribeEvent static void scroll(net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent event) {
        if(cycle(event.getScrollDeltaY()))event.setCanceled(true);
    }
    private static boolean cycle(double delta){
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.screen!=null || mc.player==null || mc.level==null || mc.player.isSpectator()
                || !mc.player.getMainHandItem().is(WireRegistration.TOOL.get()) || delta==0
                || !mc.options.keyShift.isDown())return false;
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new WireView.Cycle(delta>0?1:-1));
        return true;
    }
    @SubscribeEvent static void hud(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.screen!=null || mc.player==null)return;
        var g=event.getGuiGraphics();
        if(!mc.player.getMainHandItem().is(WireRegistration.TOOL.get())){
            var guide=net.sprocketgames.mainframe.hardware.BoardOverlay.instruction();
            if(!guide.isEmpty())g.text(mc.font,guide,(mc.getWindow().getGuiScaledWidth()-mc.font.width(guide))/2,
                    mc.getWindow().getGuiScaledHeight()-65,0xff8be7c4,true);
            return;
        }
        var pipe=WirePicture.pipeHint();
        if(pipe!=null){
            g.text(mc.font,pipe,(mc.getWindow().getGuiScaledWidth()-mc.font.width(pipe))/2,
                    mc.getWindow().getGuiScaledHeight()-89,0xff8be7c4,true);
            return;
        }
        var target=WirePicture.target();
        if(target==null)return;
        if(target.trace()!=null){
            var key=target.trace().isolated()?"mainframe.wire.trace_help_reconnect":"mainframe.wire.trace_help_isolate";
            String message=net.minecraft.network.chat.Component.translatable(key).getString();
            g.text(mc.font,message,(mc.getWindow().getGuiScaledWidth()-mc.font.width(message))/2,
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
        g.fill(x-14,y-3,x+mc.font.width(label)+4,y+11,0xdc162327);
        g.fill(x-11,y,x-3,y+8,0xff000000|dye.getTextureDiffuseColor());
        g.text(mc.font,label,x,y,0xffffffff,false);
        var reason=WirePicture.hudFault(target.pos());
        if(reason!=null && !reason.isEmpty()){
            String message=net.minecraft.network.chat.Component.translatable("mainframe.wire."+reason).getString();
            g.text(mc.font,message,(mc.getWindow().getGuiScaledWidth()-mc.font.width(message))/2,y-13,0xffffc3ad,true);
        }
        int controlY=y+14;
        for(var line:controls){
            g.text(mc.font,line,(width-mc.font.width(line))/2,controlY,0xffcad8d4,true);
            controlY+=mc.font.lineHeight;
        }
    }
    @SubscribeEvent static void draw(SubmitCustomGeometryEvent event) {
        var camera=event.getLevelRenderState().cameraRenderState.pos;
        var meshes=WirePicture.surfaces(camera,event.getLevelRenderState().cameraRenderState.cullFrustum);
        if(!meshes.isEmpty())event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),CABLES,
                (pose,buffer)->{
                    for(var mesh:meshes)for(var face:mesh){
                        plugVertex(pose,buffer,face.a().subtract(camera),face.color());
                        plugVertex(pose,buffer,face.b().subtract(camera),face.color());
                        plugVertex(pose,buffer,face.c().subtract(camera),face.color());
                        plugVertex(pose,buffer,face.d().subtract(camera),face.color());
                    }
                });
        var markers=DeviceMarker.markers();
        if(!markers.isEmpty())event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),RenderTypes.lines(),
                (pose,buffer)->markers.forEach(s->line(pose,buffer,s.start().subtract(camera),s.end().subtract(camera),s.color(),4.5f)));
        for(boolean hidden:new boolean[]{false,true}){
            // Extract the snapshot before submitting work to the renderer.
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
            if(!lines.isEmpty())event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(),hidden?OVERLAY:RenderTypes.lines(),
                    (pose,buffer)->lines.forEach(s->line(pose,buffer,s.start().subtract(camera),s.end().subtract(camera),s.color())));
        }
    }
    private static void plugVertex(PoseStack.Pose pose,VertexConsumer buffer,Vec3 point,int color) {
        buffer.addVertex(pose,(float)point.x,(float)point.y,(float)point.z).setColor(color);
    }
    private static void line(PoseStack.Pose pose,VertexConsumer buffer,Vec3 a,Vec3 b,int color) {
        line(pose,buffer,a,b,color,3.0f);
    }
    private static void line(PoseStack.Pose pose,VertexConsumer buffer,Vec3 a,Vec3 b,int color,float width) {
        var delta=b.subtract(a).normalize();
        for(var point:new Vec3[]{a,b})buffer.addVertex(pose,(float)point.x,(float)point.y,(float)point.z)
                .setColor(color).setNormal(pose,(float)delta.x,(float)delta.y,(float)delta.z).setLineWidth(width);
    }
}
