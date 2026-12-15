package net.sprocketgames.mainframe.hardware;

import net.sprocketgames.mainframe.client.ScreenFrame;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.util.FastColor;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import org.joml.Matrix4f;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.neoforged.neoforge.client.model.data.ModelData;

final class NativeGuide extends BoardGuide {
    private static final class PreviewType extends RenderType {
        private PreviewType(){super("preview",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
        // The model is lit in camera space. A world lightmap would darken this GUI render.
        private static final RenderType BLOCKS=create("mainframe_guide_blocks",DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,1536,false,false,CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                        .setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS,false,false))
                        .setOverlayState(OVERLAY).setCullState(CULL).createCompositeState(false));
        private static final RenderType SELECTION=create("mainframe_guide_selection",DefaultVertexFormat.POSITION_COLOR_NORMAL,
                VertexFormat.Mode.LINES,256,false,false,CompositeState.builder()
                        .setShaderState(RENDERTYPE_LINES_SHADER).setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE).setLayeringState(VIEW_OFFSET_Z_LAYERING)
                        .setLineState(new RenderStateShard.LineStateShard(java.util.OptionalDouble.of(3))).createCompositeState(false));
    }

    NativeGuide(BoardLayout layout,net.minecraft.core.BlockPos anchor,net.minecraft.client.gui.screens.Screen parent){
        super(layout,anchor,parent);
    }
    void transmit(BoardPacket packet){net.neoforged.neoforge.network.PacketDistributor.sendToServer(packet);}
    @Override public boolean mouseClicked(double x,double y,int button){return super.mouseClicked(x,y,button)||pick(x,y,button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){return drag(x,y,button,dx,dy)||super.mouseDragged(x,y,button,dx,dy);}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float tick) {
        super.renderBackground(g,x,y,tick);
        var surface=new ScreenFrame.Surface(){
            public void rect(int x,int y,int w,int h,int color){g.fill(x,y,x+w,y+h,color);}
            public void text(net.minecraft.util.FormattedCharSequence value,int x,int y,int color){g.drawString(font,value,x,y,color,false);}
        };
        background(surface);
        if(!materials){
            g.enableScissor(left,top,right,bottom);
            var pose=g.pose();g.flush();pose.pushPose();
            float fogStart=RenderSystem.getShaderFogStart(),fogEnd=RenderSystem.getShaderFogEnd();
            var camera=camera();
            // Map the perspective frustum to the clipped GUI viewport.
            float w=right-left,h=bottom-top;
            var projection=new Matrix4f().translation((left+right)/(float)width-1,1-(top+bottom)/(float)height,0)
                    .scale(w/width,h/height,1).mul(camera.projection());
            RenderSystem.backupProjectionMatrix();
            var modelView=RenderSystem.getModelViewStack();
            modelView.pushMatrix();
            try {
                RenderSystem.depthMask(true);
                RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT,net.minecraft.client.Minecraft.ON_OSX);
                modelView.identity();
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(projection,VertexSorting.DISTANCE_TO_ORIGIN);
                RenderSystem.setShaderFogStart(Float.MAX_VALUE);RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
                RenderSystem.setShaderLights(KEY_LIGHT,FILL_LIGHT);
                pose.mulPose(camera.view());
                for(var cell:layout.cells)if(visible(cell)){
                    if(cell.fluidSource())continue;
                    pose.pushPose();var p=cell.pos();pose.translate(p.getX(),p.getY(),p.getZ());
                    minecraft.getBlockRenderer().renderSingleBlock(states.get(p),pose,g.bufferSource(),15728880,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,ModelData.EMPTY,PreviewType.BLOCKS);
                    if(flows.containsKey(p))minecraft.getBlockRenderer().renderSingleBlock(flows.get(p),pose,g.bufferSource(),15728880,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,ModelData.EMPTY,PreviewType.BLOCKS);
                    pose.popPose();
                }
                g.flush();
                var fluids=layout.cells.stream().filter(cell->cell.fluidSource() && visible(cell))
                        .sorted(java.util.Comparator.comparing(cell->cell.id().equals("minecraft:water"))).toList();
                if(!fluids.isEmpty()){
                    var view=fluidView();
                    for(var cell:fluids){
                        var pos=cell.pos();
                        var state=view.getBlockState(pos);
                        var type=state.is(net.minecraft.world.level.block.Blocks.LAVA)?PreviewType.BLOCKS:
                                RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);
                        var vertices=new GuideFluidVertices(g.bufferSource().getBuffer(type),pose.last(),pos);
                        minecraft.getBlockRenderer().renderLiquid(pos,view,vertices,state,state.getFluidState());
                    }
                    g.flush();
                }
                if(selected!=null){
                    var p=selected.pos();
                    LevelRenderer.renderVoxelShape(pose,g.bufferSource().getBuffer(PreviewType.SELECTION),outline(p),p.getX(),p.getY(),p.getZ(),
                            FastColor.ARGB32.red(SELECTION_COLOR)/255f,FastColor.ARGB32.green(SELECTION_COLOR)/255f,
                            FastColor.ARGB32.blue(SELECTION_COLOR)/255f,1f,false);
                    g.flush();
                }
            } finally {
                RenderSystem.depthMask(true);
                RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT,net.minecraft.client.Minecraft.ON_OSX);
                modelView.popMatrix();
                RenderSystem.applyModelViewMatrix();
                RenderSystem.restoreProjectionMatrix();
                RenderSystem.setShaderFogStart(fogStart);RenderSystem.setShaderFogEnd(fogEnd);
                com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
                pose.popPose();g.disableScissor();
            }
        }
        labels(surface::text);
        chrome(surface,x,y);

    }
}
