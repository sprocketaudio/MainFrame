package net.sprocketgames.mainframe.terminal;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;

public final class StationScreen extends StationScreenBase {
    private final MaterialPreview materials=new MaterialPreview();
    @Override public void removed(){materials.close();super.removed();}
    private static final net.minecraft.resources.ResourceLocation[] ICONS=java.util.Arrays.stream(App.values())
            .map(app->net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mainframe","desktop/"+appIcon(app)))
            .toArray(net.minecraft.resources.ResourceLocation[]::new);
    private static final java.util.Map<String,net.minecraft.resources.ResourceLocation> SPRITES=new java.util.HashMap<>();
    private static final net.minecraft.resources.ResourceLocation WATERMARK=net.minecraft.resources.ResourceLocation
            .fromNamespaceAndPath("mainframe","textures/gui/mainframe_watermark.png");
    // Legacy GUI nine-slices tile even the transparent centre with individual draw calls.
    // The desktop artwork has solid edges; each slice can be drawn just once.
    private static final java.util.Map<String,net.minecraft.resources.ResourceLocation> BORDER_TEXTURES=java.util.Map.of(
            "frame",borderTexture("frame"),"raised",borderTexture("raised"),"inset",borderTexture("inset"),"panel",borderTexture("panel"));
    private static net.minecraft.resources.ResourceLocation borderTexture(String id){
        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mainframe","textures/gui/sprites/desktop/"+id+".png");
    }
    public static void drawSprite(GuiGraphics graphics,String id,int x,int y,int w,int h){
        var texture=BORDER_TEXTURES.get(id);
        if(texture!=null){border(graphics,texture,id.equals("frame")?9:7,x,y,w,h);return;}
        var sprite=SPRITES.computeIfAbsent(id,key->key.contains(":")?net.minecraft.resources.ResourceLocation.parse(key):net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mainframe","desktop/"+key));
        graphics.blitSprite(sprite,x,y,w,h);
    }
    private static void border(GuiGraphics g,net.minecraft.resources.ResourceLocation texture,int size,int x,int y,int w,int h){
        int edgeX=Math.min(2,w/2),edgeY=Math.min(2,h/2);
        int destY=y;
        for(int row=0;row<3;row++){
            int dy=row==1?h-2*edgeY:edgeY,sy=row==0?0:row==1?2:size-2;
            int destX=x;
            for(int col=0;col<3;col++){
                int dx=col==1?w-2*edgeX:edgeX,sx=col==0?0:col==1?2:size-2;
                if(dx>0 && dy>0)g.blit(texture,destX,destY,dx,dy,(float)sx,(float)sy,col==1?size-4:2,row==1?size-4:2,size,size);
                destX+=dx;
            }
            destY+=dy;
        }
    }
    StationScreen(StationView view) { super(view); }
    @Override public boolean mouseClicked(double x,double y,int button) {
        return pointerDown(x,y,button,hasShiftDown()) || super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        return pointerDrag(x,y,dx,dy) || super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        return pointerUp(x,y) || super.mouseReleased(x,y,button);
    }
    @Override public boolean keyPressed(int key,int scancode,int modifiers) {
        if(dimsMachineBackground() && StationClient.viewerHasFocus())return false;
        return desktopKey(key,(modifiers&1)!=0) || super.keyPressed(key,scancode,modifiers);
    }
    @Override public boolean charTyped(char c,int modifiers){
        if(dimsMachineBackground() && StationClient.viewerHasFocus())return false;
        return blocksTyping() || super.charTyped(c,modifiers);
    }
    @Override long worldTime() { return minecraft.level.getDayTime(); }
    @Override boolean physicalShiftDown() { return hasShiftDown(); }
    @Override void transmit(StationPacket.Edit edit) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(edit);
    }
    @Override void transmitInventory(StationPacket.InventoryClick click){
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(click);
    }
    @Override public void renderBackground(GuiGraphics graphics,int mouseX,int mouseY,float partial) {
        if(dimsMachineBackground())renderTransparentBackground(graphics);
        paint(new Paint() {
            public void application(net.minecraft.client.gui.screens.Screen child,int mx,int my){
                child.render(graphics,mx,my,partial);
            }
            public void layer(){
                graphics.flush();
                // Vanilla buttons and text write GUI depth. Each desktop window owns its layer.
                RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT,
                        net.minecraft.client.Minecraft.ON_OSX);
            }
            public void clip(int x,int y,int w,int h){graphics.enableScissor(x,y,x+w,y+h);}
            public void unclip(){graphics.disableScissor();}
            public void widget(net.minecraft.client.gui.components.AbstractWidget widget,boolean interactive){
                widget.render(graphics,interactive?mouseX:-1,interactive?mouseY:-1,partial);
            }
            public void resource(DesktopResource resource,int x,int y){NativeResources.draw(graphics,resource,x,y);}
            public void material(DesktopResource resource,int x,int y,int size,int greyHeight,boolean product){
                NativeResources.track(graphics,resource.stack(),x,y,size);
                materials.draw(graphics,resource.stack(),x,y,size,greyHeight,product);
            }
            public void itemStack(net.minecraft.world.item.ItemStack stack,int x,int y){
                NativeResources.item(graphics,stack,x,y);
                graphics.renderItemDecorations(font,stack,x,y);
            }
            public void itemTooltip(net.minecraft.world.item.ItemStack stack,int x,int y){graphics.renderTooltip(font,stack,x,y);}
            public void rect(int x,int y,int w,int h,int color) { graphics.fill(x,y,x+w,y+h,color); }
            public void text(String value,int x,int y,int color) { graphics.drawString(font,value,x,y,color,false); }
            public void transform(int x,int y,float sx,float sy){graphics.pose().pushPose();graphics.pose().translate(x,y,0);graphics.pose().scale(sx,sy,1);}
            public void endCanvas(){graphics.pose().popPose();}
            public void nodeText(net.minecraft.util.FormattedCharSequence line,int x,int y,int color){graphics.drawString(font,line,x,y,color,false);}
            public void head(int x,int y,int size){
                if(minecraft.player!=null)net.minecraft.client.gui.components.PlayerFaceRenderer.draw(graphics,minecraft.player.getSkin(),x,y,size);
            }
            public void sprite(String id,int x,int y,int w,int h){
                drawSprite(graphics,id,x,y,w,h);
            }
            public void watermark(int x,int y,int w,int h){
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                graphics.setColor(1,1,1,WATERMARK_ALPHA/255f);
                graphics.blit(WATERMARK,x,y,w,h,0f,0f,WATERMARK_WIDTH,WATERMARK_HEIGHT,WATERMARK_WIDTH,WATERMARK_HEIGHT);
                graphics.setColor(1,1,1,1);
                RenderSystem.disableBlend();
            }
            public void icon(App app,int x,int y,int size){graphics.blitSprite(ICONS[app.ordinal()],x,y,size,size);}
        },mouseX,mouseY);
    }
}
