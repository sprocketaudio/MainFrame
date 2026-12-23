package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import net.sprocketgames.mainframe.terminal.StationClient;

import static net.sprocketgames.mainframe.client.ScreenFrame.*;

final class PairingPanel {
    interface Surface extends ScreenFrame.Surface,DesktopChrome.Surface {
        void item(ItemStack icon,int x,int y);
    }
    private final ItemStack icon=net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.stack("mainframe:communications_array",1);
    private final int left,top;
    final Button help,close;
    boolean openingHelp;
    Component tip;
    private int pulse,age;
    PairingPanel(Screen screen,int left,int top){
        this.left=left;
        this.top=top;
        help=button(DesktopChrome.HELP_FROM_RIGHT,"mainframe.station.help",
                ()->openHelp(screen));
        close=button(DesktopChrome.CLOSE_FROM_RIGHT,"gui.mainframe.peripheral.close",screen::onClose);
    }

    private void openHelp(Screen parent){
        openingHelp=true;
        try{
            StationClient.openContextHelp(parent,"communications_array");
        }finally{
            openingHelp=false;
        }
    }

    private Button button(int offset,String label,Runnable action){
        return Button.builder(Component.translatable(label),b->action.run())
                .bounds(left+PairingMenu.WIDTH-offset,top+DesktopChrome.TITLE_CONTROL_Y,
                        DesktopChrome.TITLE_CONTROL_WIDTH,DesktopChrome.TITLE_CONTROL_HEIGHT).build();
    }

    private void drawButton(Surface s,Button button,String sprite,int mx,int my){
        boolean hover=button.isMouseOver(mx,my);
        DesktopChrome.iconButton(s,sprite,button.getX(),button.getY(),button.getWidth(),button.getHeight(),
                hover || button.isFocused(),hover && Minecraft.getInstance().mouseHandler.isLeftPressed(),
                0xff34474a,ScreenFrame.TITLE);
    }

    private static Component tr(String id){return Component.translatable("mainframe.pairing."+id);}
    void tick(){age++;}
    void draw(Surface s,Font font,Component computer,PairingMenu menu,int mx,int my){
        tip=null;
        int x=left,y=top;
        DesktopChrome.window(s,x,y,PairingMenu.WIDTH,PairingMenu.HEIGHT,PANEL,TITLE,ACCENT);
        s.item(icon,x+4,y+3);
        s.text(Component.translatable("block.mainframe.communications_array").getVisualOrderText(),x+24,y+7,TEXT);
        drawButton(s,help,"help_button",mx,my);
        drawButton(s,close,"close",mx,my);
        s.text(tr("computer").getVisualOrderText(),x+10,y+26,ACCENT);
        var label=menu.status()==1?tr("disconnected"):computer;
        var name=font.substrByWidth(label,133);
        s.text(net.minecraft.locale.Language.getInstance().getVisualOrder(name),x+208-font.width(name),y+26,TEXT);
        if(my>=y+24 && my<y+36 && mx>=x+70 && mx<x+208 && font.width(label)>133)tip=label;
        s.rect(x+8,y+38,202,1,LINE);
        for(int i=0;i<2;i++){
            int cx=x+63+i*92;
            var text=tr(i==0?"input":"output");
            s.text(text.getVisualOrderText(),cx-font.width(text)/2,y+43,ACCENT);
            s.rect(cx-11,y+52,22,22,i==0?0xffbd8d61:0xff79bcae);
            for(int j=-1;j<=1;j++){
                int start=i==0?cx-36:cx+11;
                s.rect(start,y+63+j*4,25,1,LINE);
                s.rect(i==0?start-2:start+24,y+62+j*4,3,3,j==0?0xffb88456:0xff5a7978);
            }
            if(mx>=cx-11 && mx<cx+11 && my>=y+52 && my<y+74 && !menu.getSlot(i).hasItem())tip=tr(i==0?"hint":"take");
        }
        if(menu.pulse()!=pulse){pulse=menu.pulse();age=0;}
        for(int i=0;i<3;i++)for(int j=-4;j<=4;j++){
            int tint=pulse>0 && age>=i*2 && age<i*2+5?0xffbcffea:menu.status()==0?0xff6aa79c:0xff486564;
            s.rect(x+101+i*8-Math.abs(j),y+63+j,3,1,tint);
        }
        if(menu.status()>1){
            var msg=tr(menu.status()==2?"offline":menu.status()==3?"paired":"occupied");
            s.text(msg.getVisualOrderText(),x+109-font.width(msg)/2,y+78,menu.status()==3?ACCENT:0xffffc276);
        }
        s.rect(x+8,y+90,202,1,LINE);
        var inventory=Component.translatable("mainframe.station.production.inventory");
        s.text(inventory.getVisualOrderText(),x+109-font.width(inventory)/2,y+95,ACCENT);
        for(var slot:menu.slots)DesktopChrome.surface(s,"inset",x+slot.x-1,y+slot.y-1,18,18,FIELD);
    }
}
