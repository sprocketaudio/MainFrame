package net.sprocketgames.mainframe.hardware.charge;

import net.sprocketgames.mainframe.terminal.ItemHover;
import net.sprocketgames.mainframe.terminal.NativeResources;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class ChargingScreen extends AbstractContainerScreen<ChargingMenu> {
    private ChargingPanel panel;

    public ChargingScreen(ChargingMenu menu,Inventory player,Component title){
        super(menu,player,title);
        imageWidth=ChargingMenu.WIDTH;
        imageHeight=ChargingMenu.HEIGHT;
    }

    @Override protected void init(){
        super.init();
        panel=new ChargingPanel(this,leftPos,topPos,menu);
        addWidget(panel.wireless);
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
        panel.draw(new ChargingPanel.Surface(){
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
        var hint=panel.hint(menu,mx,my);
        if(hint!=null)g.renderTooltip(font,hint,mx,my);
    }
}
