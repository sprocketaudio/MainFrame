package net.sprocketgames.mainframe.hardware.charge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import net.sprocketgames.mainframe.terminal.StationClient;

import static net.sprocketgames.mainframe.hardware.charge.ChargingMenu.*;

final class ChargingPanel {
    interface Surface extends ScreenFrame.Surface, DesktopChrome.Surface {
        void item(ItemStack icon,int x,int y);
    }

    private final ItemStack icon=net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.stack("mainframe:wireless_charging_station",1);
    private final int left,top;
    final Button help,close,wireless;
    boolean openingHelp;

    ChargingPanel(Screen screen,int left,int top,ChargingMenu menu){
        this.left=left;
        this.top=top;
        var label=Component.translatable("mainframe.charge.wireless");
        wireless=Button.builder(label,b->{
            var mc=Minecraft.getInstance();
            if(mc.gameMode!=null)mc.gameMode.handleInventoryButtonClick(menu.containerId,0);
        }).bounds(left+12,top+64,14+Minecraft.getInstance().font.width(label),14).build();
        help=button(DesktopChrome.HELP_FROM_RIGHT,"mainframe.station.help",
                ()->openHelp(screen));
        close=button(DesktopChrome.CLOSE_FROM_RIGHT,"gui.mainframe.peripheral.close",screen::onClose);
    }

    private void openHelp(Screen parent){
        openingHelp=true;
        try{
            StationClient.openContextHelp(parent,"power_charging");
        }finally{
            openingHelp=false;
        }
    }

    private Button button(int offset,String label,Runnable action){
        return Button.builder(Component.translatable(label),b->action.run())
                .bounds(left+WIDTH-offset,top+DesktopChrome.TITLE_CONTROL_Y,
                        DesktopChrome.TITLE_CONTROL_WIDTH,DesktopChrome.TITLE_CONTROL_HEIGHT).build();
    }

    private void drawButton(Surface s,Button button,String sprite,int mx,int my){
        boolean hover=button.isMouseOver(mx,my);
        DesktopChrome.iconButton(s,sprite,button.getX(),button.getY(),button.getWidth(),button.getHeight(),
                hover || button.isFocused(),hover && Minecraft.getInstance().mouseHandler.isLeftPressed(),
                0xff34474a,ScreenFrame.TITLE);
    }

    void draw(Surface s,Font font,Component title,ChargingMenu menu,int mx,int my){
        DesktopChrome.window(s,left,top,WIDTH,HEIGHT,ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
        s.item(icon,left+4,top+3);
        s.text(title.getVisualOrderText(),left+24,top+7,ScreenFrame.TEXT);
        drawButton(s,help,"help_button",mx,my);
        drawButton(s,close,"close",mx,my);
        int x=left+12,right=left+WIDTH-12;
        s.text(Component.translatable("mainframe.charge.stored").getVisualOrderText(),x,top+25,ScreenFrame.ACCENT);
        var charge=Component.translatable("mainframe.charge.capacity",number(menu.stored()),number(ChargingStation.CAPACITY));
        s.text(charge.getVisualOrderText(),right-font.width(charge),top+25,ScreenFrame.TEXT);
        s.rect(x,top+38,right-x,5,ScreenFrame.FIELD);
        int fill=(int)((long)menu.stored()*(right-x)/ChargingStation.CAPACITY);
        if(fill>0)s.rect(x,top+38,fill,5,ScreenFrame.ACCENT);
        var rateLabel=Component.translatable("mainframe.charge.transfer_rate");
        var rate=Component.translatable("mainframe.charge.rate",number(menu.rate()));
        s.text(rateLabel.getVisualOrderText(),x,top+50,ScreenFrame.TEXT);
        s.text(rate.getVisualOrderText(),right-font.width(rate),top+50,ScreenFrame.TEXT);
        boolean hot=wireless.isMouseOver(mx,my) || wireless.isFocused();
        s.sprite("checkbox_"+(menu.wireless()?"on":"off")+(hot?"_hover":"_idle"),x,top+66,10,10);
        s.text(wireless.getMessage().getVisualOrderText(),x+14,top+67,hot?ScreenFrame.ACCENT:ScreenFrame.TEXT);
        var range=Component.translatable("mainframe.charge.range",ChargingStation.RANGE);
        s.text(range.getVisualOrderText(),right-font.width(range),top+67,ScreenFrame.MUTED);
        s.rect(left+9,top+PLAYER_Y-20,WIDTH-18,1,ScreenFrame.LINE);
        for(int i=0;i<menu.slots.size();i++){
            var slot=menu.slots.get(i);
            int sx=left+slot.x-1,y=top+slot.y-1;
            if(i<SIZE)s.rect(sx-1,y-1,20,20,slot.hasItem()?ScreenFrame.ACCENT:0xff596c69);
            DesktopChrome.surface(s,"inset",sx,y,18,18,ScreenFrame.FIELD);
        }
        var label=Component.translatable("mainframe.station.production.inventory");
        s.text(label.getVisualOrderText(),left+(WIDTH-font.width(label))/2,top+PLAYER_Y-13,ScreenFrame.ACCENT);
    }

    private static String number(int value){
        return String.format(java.util.Locale.UK,"%,d",value);
    }

    Component hint(ChargingMenu menu,int mx,int my){
        if(!menu.getCarried().isEmpty())return null;
        if(wireless.isMouseOver(mx,my))return Component.translatable(menu.wireless()?"mainframe.charge.disable":"mainframe.charge.enable");
        for(int i=0;i<SIZE;i++){
            var slot=menu.getSlot(i);
            if(!slot.hasItem() && mx>=left+slot.x-1 && mx<left+slot.x+17 && my>=top+slot.y-1 && my<top+slot.y+17)
                return Component.translatable("mainframe.charge.slot");
        }
        return null;
    }
}
