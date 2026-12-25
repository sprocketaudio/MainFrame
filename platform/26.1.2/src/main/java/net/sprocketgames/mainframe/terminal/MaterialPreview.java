package net.sprocketgames.mainframe.terminal;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.joml.Matrix3x2f;

/** Render the GUI model at the actual preview resolution, then shade the unprinted part. */
@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
final class MaterialPreview {
    private static final RenderPipeline PREVIEW=RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("mainframe","pipeline/material_preview"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("mainframe","core/material_preview"))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)).build();

    @SubscribeEvent static void pipelines(RegisterRenderPipelinesEvent event){event.registerPipeline(PREVIEW);}
    @SubscribeEvent static void pictures(RegisterPictureInPictureRenderersEvent event){event.register(State.class,Renderer::new);}

    private record State(TrackingItemStackRenderState model,Matrix3x2f pose,int x0,int y0,int x1,int y1,
                         int colour,ScreenRectangle scissorArea,ScreenRectangle bounds) implements PictureInPictureRenderState {
        public float scale(){return x1-x0;}
    }
    void draw(GuiGraphicsExtractor graphics,ItemStack stack,int x,int y,int size,int greyHeight,boolean product){
        if(stack.isEmpty())return;
        var pose=new Matrix3x2f(graphics.pose());
        var bounds=new ScreenRectangle(x,y,size,size).transformMaxBounds(pose);
        var clip=graphics.peekScissorStack();
        if(clip!=null)bounds=bounds.intersection(clip);
        if(bounds==null)return;
        var mc=Minecraft.getInstance();
        var model=new TrackingItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(model,stack,ItemDisplayContext.GUI,mc.level,mc.player,0);
        int colour=0xff00ffff | Math.round(255f*(size-greyHeight)/size)<<16;
        if(product){
            boolean shaded=model.usesBlockLight();
            colour=shaded?0xffff00ff:0xffffff00;
        }
        graphics.submitPictureInPictureRenderState(new State(model,pose,x,y,x+size,y+size,colour,clip,bounds));
    }

    private static final class Renderer extends PictureInPictureRenderer<State> {
        private Object identity;
        private GpuTextureView image;
        Renderer(MultiBufferSource.BufferSource buffers){super(buffers);}
        @Override public Class<State> getRenderStateClass(){return State.class;}
        @Override protected String getTextureLabel(){return "MainFrame material";}
        @Override protected float getTranslateY(int height,int scale){return height/2f;}
        @Override protected boolean textureIsReadyToBlit(State state){
            return !state.model.isAnimated() && state.model.getModelIdentity().equals(identity);
        }
        @Override protected void renderToTexture(State state,PoseStack pose){
            image=RenderSystem.outputColorTextureOverride;
            pose.scale(1,-1,-1);
            var renderer=Minecraft.getInstance().gameRenderer;
            renderer.getLighting().setupFor(state.model.usesBlockLight()?Lighting.Entry.ITEMS_3D:Lighting.Entry.ITEMS_FLAT);
            var dispatcher=renderer.getFeatureRenderDispatcher();
            state.model.submit(pose,dispatcher.getSubmitNodeStorage(),15728880,OverlayTexture.NO_OVERLAY,0);
            dispatcher.renderAllFeatures();
            identity=state.model.getModelIdentity();
        }
        @Override protected void blitTexture(State state,GuiRenderState gui){
            var texture=TextureSetup.singleTexture(image,RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST));
            gui.addBlitToCurrentLayer(new BlitRenderState(PREVIEW,texture,state.pose,
                    state.x0,state.y0,state.x1,state.y1,0,1,1,0,state.colour,state.scissorArea,null));
        }
    }
}
