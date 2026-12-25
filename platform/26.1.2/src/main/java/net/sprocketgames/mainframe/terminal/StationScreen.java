package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class StationScreen extends StationScreenBase {
    private final MaterialPreview materials=new MaterialPreview();
    private static final net.minecraft.resources.Identifier[] ICONS=java.util.Arrays.stream(App.values())
            .map(app->net.minecraft.resources.Identifier.fromNamespaceAndPath("mainframe","desktop/"+appIcon(app)))
            .toArray(net.minecraft.resources.Identifier[]::new);
    private static final java.util.Map<String,net.minecraft.resources.Identifier> SPRITES=new java.util.HashMap<>();
    private static final net.minecraft.resources.Identifier WATERMARK=net.minecraft.resources.Identifier
            .fromNamespaceAndPath("mainframe","textures/gui/mainframe_watermark.png");
    StationScreen(StationView view) { super(view); }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick) {
        return pointerDown(event.x(),event.y(),event.button(),(event.modifiers()&1)!=0) || super.mouseClicked(event,doubleClick);
    }
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy) {
        return pointerDrag(event.x(),event.y(),dx,dy) || super.mouseDragged(event,dx,dy);
    }
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        return pointerUp(event.x(),event.y()) || super.mouseReleased(event);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if(dimsMachineBackground() && StationClient.viewerHasFocus())return false;
        return desktopKey(event.key(),(event.modifiers()&1)!=0) || super.keyPressed(event);
    }
    @Override public boolean charTyped(net.minecraft.client.input.CharacterEvent event){
        if(dimsMachineBackground() && StationClient.viewerHasFocus())return false;
        return blocksTyping() || super.charTyped(event);
    }
    @Override long worldTime() { return minecraft.level.getOverworldClockTime(); }
    @Override boolean physicalShiftDown() {
        var window=minecraft.getWindow();
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(window,org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT)
                || com.mojang.blaze3d.platform.InputConstants.isKeyDown(window,org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT);
    }
    @Override void transmit(StationPacket.Edit edit) {
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(edit);
    }
    @Override void transmitInventory(StationPacket.InventoryClick click){
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(click);
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics,int mouseX,int mouseY,float partial) {
        if(dimsMachineBackground())extractTransparentBackground(graphics);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor graphics,int mouseX,int mouseY,float partial) {
        paint(new Paint() {
            public void application(net.minecraft.client.gui.screens.Screen child,int mx,int my){
                child.extractRenderState(graphics,mx,my,partial);
            }
            public void layer(){graphics.nextStratum();}
            public void clip(int x,int y,int w,int h){graphics.enableScissor(x,y,x+w,y+h);}
            public void unclip(){graphics.disableScissor();}
            public void widget(net.minecraft.client.gui.components.AbstractWidget widget,boolean interactive){
                widget.extractRenderState(graphics,interactive?mouseX:-1,interactive?mouseY:-1,partial);
            }
            public void resource(DesktopResource resource,int x,int y){NativeResources.draw(graphics,resource,x,y);}
            public void material(DesktopResource resource,int x,int y,int size,int greyHeight,boolean product){
                NativeResources.track(graphics,resource.stack(),x,y,size);
                materials.draw(graphics,resource.stack(),x,y,size,greyHeight,product);
            }
            public void itemStack(net.minecraft.world.item.ItemStack stack,int x,int y){
                NativeResources.item(graphics,stack,x,y);
                graphics.itemDecorations(font,stack,x,y);
            }
            public void itemTooltip(net.minecraft.world.item.ItemStack stack,int x,int y){graphics.setTooltipForNextFrame(font,stack,x,y);}
            public void rect(int x,int y,int w,int h,int color) { graphics.fill(x,y,x+w,y+h,color); }
            public void text(String value,int x,int y,int color) { graphics.text(font,value,x,y,color,false); }
            public void transform(int x,int y,float sx,float sy){graphics.pose().pushMatrix();graphics.pose().translate(x,y);graphics.pose().scale(sx,sy);}
            public void endCanvas(){graphics.pose().popMatrix();}
            public void nodeText(net.minecraft.util.FormattedCharSequence line,int x,int y,int color){graphics.text(font,line,x,y,color,false);}
            public void head(int x,int y,int size){
                if(minecraft.player!=null)net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(graphics,minecraft.player.getSkin(),x,y,size);
            }
            public void sprite(String id,int x,int y,int w,int h){
                var sprite=SPRITES.computeIfAbsent(id,key->key.contains(":")?net.minecraft.resources.Identifier.parse(key):net.minecraft.resources.Identifier.fromNamespaceAndPath("mainframe","desktop/"+key));
                graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,sprite,x,y,w,h);
            }
            public void watermark(int x,int y,int w,int h){
                graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,WATERMARK,x,y,0f,0f,w,h,
                        WATERMARK_WIDTH,WATERMARK_HEIGHT,WATERMARK_WIDTH,WATERMARK_HEIGHT,WATERMARK_ALPHA<<24|0xffffff);
            }
            public void icon(App app,int x,int y,int size){
                graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,ICONS[app.ordinal()],x,y,size,size);
            }
        },mouseX,mouseY);
        super.extractRenderState(graphics,mouseX,mouseY,partial);
    }
}
