package net.sprocketgames.mainframe.terminal;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Use the same GUI model for both halves of the scan, at the final on-screen resolution. */
@EventBusSubscriber(modid="mainframe",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
final class MaterialPreview implements AutoCloseable {
    private static ShaderInstance shader;
    private TextureTarget target;

    @SubscribeEvent static void shaders(RegisterShadersEvent event) throws java.io.IOException {
        var id=ResourceLocation.fromNamespaceAndPath("mainframe","material_preview");
        event.registerShader(new ShaderInstance(event.getResourceProvider(),id,DefaultVertexFormat.POSITION_TEX_COLOR),s->shader=s);
    }
    @Override public void close(){
        if(target!=null){target.destroyBuffers();target=null;}
    }
    void draw(GuiGraphics graphics,ItemStack stack,int x,int y,int size,int greyHeight,boolean product){
        if(stack.isEmpty())return;
        var mc=Minecraft.getInstance();
        int pixels=(int)Math.round(size*mc.getWindow().getGuiScale());
        graphics.flush();
        boolean clipped=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if(clipped)GL11.glDisable(GL11.GL_SCISSOR_TEST);
        var projection=RenderSystem.getProjectionMatrix();
        var sorting=RenderSystem.getVertexSorting();
        var pose=graphics.pose();
        pose.pushPose();
        try{
            if(target==null || target.width!=pixels){
                close();
                target=new TextureTarget(pixels,pixels,true,Minecraft.ON_OSX);
                target.setClearColor(0,0,0,0);
            }
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f(projection).m00(2f/16).m11(-2f/16),VertexSorting.ORTHOGRAPHIC_Z);
            pose.setIdentity();
            graphics.renderItem(stack,0,0);
            graphics.flush();
        }finally{
            pose.popPose();
            RenderSystem.setProjectionMatrix(projection,sorting);
            mc.getMainRenderTarget().bindWrite(true);
            if(clipped)GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }
        RenderSystem.setShader(()->shader);
        RenderSystem.setShaderTexture(0,target.getColorTextureId());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        var buffer=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        var matrix=pose.last().pose();
        int colour=0xff00ffff | Math.round(255f*(size-greyHeight)/size)<<16;
        if(product){
            boolean shaded=mc.getItemRenderer().getModel(stack,mc.level,mc.player,0).usesBlockLight();
            colour=shaded?0xffff00ff:0xffffff00;
        }
        buffer.addVertex(matrix,x,y,0).setUv(0,1).setColor(colour);
        buffer.addVertex(matrix,x,y+size,0).setUv(0,0).setColor(colour);
        buffer.addVertex(matrix,x+size,y+size,0).setUv(1,0).setColor(colour);
        buffer.addVertex(matrix,x+size,y,0).setUv(1,1).setColor(colour);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.disableBlend();
    }
}
