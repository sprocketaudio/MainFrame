package net.sprocketgames.mainframe.hardware.power;
import net.sprocketgames.mainframe.terminal.ItemHover;
import net.sprocketgames.mainframe.terminal.NativeResources;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
final class NativeGeneratorWindowScreen extends GeneratorWindowScreen {
    NativeGeneratorWindowScreen(GeneratorWindow.View view){super(view);}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float tick){}
    protected void unsubscribe(){if(net.minecraft.client.Minecraft.getInstance().getConnection()!=null)net.neoforged.neoforge.network.PacketDistributor.sendToServer(new GeneratorWindow.Close(data.pos()));}
    @Override public void render(GuiGraphics g,int mx,int my,float tick){
        ItemHover.begin(this,mx,my);
        super.render(g,mx,my,tick);
        draw(new Surface(){
            public void clip(int x,int y,int w,int h){g.enableScissor(x,y,x+w,y+h);}
            public void unclip(){g.disableScissor();}
            public void rect(int x,int y,int w,int h,int color){g.fill(x,y,x+w,y+h,color);}
            public void text(net.minecraft.util.FormattedCharSequence value,int x,int y,int color){g.drawString(font,value,x,y,color,false);}
            public void sprite(String name,int x,int y,int w,int h){var id=ResourceLocation.fromNamespaceAndPath("mainframe","desktop/"+name);g.blitSprite(id,x,y,w,h);}
            public void item(int x,int y){var stack=PowerRegistration.GENERATOR.get().asItem().getDefaultInstance();NativeResources.item(g,stack,x,y);}
        },mx,my);
    }
}
