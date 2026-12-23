package net.sprocketgames.mainframe.software;

import net.sprocketgames.mainframe.terminal.ItemHover;
import net.sprocketgames.mainframe.terminal.NativeResources;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class SoftwareBayScreen extends AbstractContainerScreen<SoftwareBayMenu> {
    private SoftwareBayPanel panel;

    public SoftwareBayScreen(SoftwareBayMenu menu,Inventory player,Component title){
        super(menu,player,title);
        imageWidth=menu.width;
        imageHeight=menu.height;
    }

    private void send(Software.Request request){
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(request);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        return panel.scroll(dy) || super.mouseScrolled(x,y,dx,dy);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        return key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && panel.dismiss() || super.keyPressed(key,scan,mods);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        return (button==0?panel.click(x,y):panel.dismiss()) || super.mouseClicked(x,y,button);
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

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float tick){
        renderBg(g,tick,mx,my);
    }

    @Override protected void renderBg(GuiGraphics g,float tick,int mx,int my){
        ItemHover.begin(this,mx,my);
        panel.draw(new SoftwareBayPanel.Surface(){
            public void rect(int x,int y,int w,int h,int color){g.fill(x,y,x+w,y+h,color);}
            public void text(FormattedCharSequence line,int x,int y,int color){g.drawString(font,line,x,y,color,false);}
            public void sprite(String name,int x,int y,int w,int h){
                var id=ResourceLocation.fromNamespaceAndPath("mainframe","desktop/"+name);
                g.blitSprite(id,x,y,w,h);
            }
            public void item(ItemStack icon,int x,int y){NativeResources.item(g,icon,x,y);}
        },font,title,menu,mx,my);
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my){}
    @Override public void render(GuiGraphics g,int mx,int my,float tick){
        super.render(g,mx,my,tick);
        renderTooltip(g,mx,my);
        if(panel.tip!=null && menu.getCarried().isEmpty())g.renderTooltip(font,panel.tip,mx,my);
    }
}
