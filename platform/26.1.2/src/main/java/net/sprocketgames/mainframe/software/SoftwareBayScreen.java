package net.sprocketgames.mainframe.software;

import net.sprocketgames.mainframe.terminal.ItemHover;
import net.sprocketgames.mainframe.terminal.NativeResources;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class SoftwareBayScreen extends AbstractContainerScreen<SoftwareBayMenu> {
    private SoftwareBayPanel panel;

    public SoftwareBayScreen(SoftwareBayMenu menu,Inventory player,Component title){
        super(menu,player,title,menu.width,menu.height);
    }

    private void send(Software.Request request){
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(request);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        return panel.scroll(dy) || super.mouseScrolled(x,y,dx,dy);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event){
        return event.key()==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && panel.dismiss() || super.keyPressed(event);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent e,boolean twice){
        return (e.button()==0?panel.click(e.x(),e.y()):panel.dismiss()) || super.mouseClicked(e,twice);
    }

    @Override protected void containerTick(){
        super.containerTick();
        panel.tick();
    }

    @Override protected void init(){
        super.init();
        panel=new SoftwareBayPanel(this,menu,leftPos,topPos,this::send);
        addWidget(panel.help);
        addWidget(panel.close);
    }

    @Override public void removed(){
        // Context Help temporarily replaces this screen while the same menu stays open.
        if(panel==null || !panel.openingHelp)super.removed();
    }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float tick){}

    @Override public void extractContents(GuiGraphicsExtractor g,int mx,int my,float tick){
        ItemHover.begin(this,mx,my);
        panel.draw(new SoftwareBayPanel.Surface(){
            public void rect(int x,int y,int w,int h,int color){g.fill(x,y,x+w,y+h,color);}
            public void text(FormattedCharSequence line,int x,int y,int color){g.text(font,line,x,y,color,false);}
            public void sprite(String name,int x,int y,int w,int h){
                var id=Identifier.fromNamespaceAndPath("mainframe","desktop/"+name);
                g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,id,x,y,w,h);
            }
            public void item(ItemStack icon,int x,int y){NativeResources.item(g,icon,x,y);}
        },font,title,menu,mx,my);
        super.extractContents(g,mx,my,tick);
        if(panel.tip!=null && menu.getCarried().isEmpty())g.setTooltipForNextFrame(font,panel.tip,mx,my);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g,int mx,int my){}
}
