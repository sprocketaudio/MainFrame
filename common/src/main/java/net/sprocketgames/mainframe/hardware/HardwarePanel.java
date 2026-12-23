package net.sprocketgames.mainframe.hardware;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import net.sprocketgames.mainframe.terminal.StationClient;

import static net.sprocketgames.mainframe.hardware.HardwareMenu.*;

final class HardwarePanel {
    interface Surface extends ScreenFrame.Surface, DesktopChrome.Surface {
        void item(ItemStack icon,int x,int y);
    }

    private final ItemStack icon=HardwareBlocks.advancedBlock.asItem().getDefaultInstance();
    private final int left,top;
    final Button help,close;
    boolean openingHelp;

    HardwarePanel(Screen screen,int left,int top){
        this.left=left;
        this.top=top;
        help=button(DesktopChrome.HELP_FROM_RIGHT,"mainframe.station.help",
                ()->openHelp(screen));
        close=button(DesktopChrome.CLOSE_FROM_RIGHT,"gui.mainframe.peripheral.close",screen::onClose);
    }

    private void openHelp(Screen parent){
        openingHelp=true;
        try{
            StationClient.openContextHelp(parent,"advanced_computer");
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

    Component hint(HardwareMenu menu,int mx,int my){
        if(!menu.getCarried().isEmpty())return null;
        for(int i=0;i<SIZE;i++){
            if(mx>=left+X[i]-1 && mx<left+X[i]+17 && my>=top+Y[i]-1 && my<top+Y[i]+17)
                return menu.getSlot(i).hasItem()?null:Component.translatable("mainframe.advanced.socket."+i);
        }
        return null;
    }
    void draw(Surface s,Font font,Component title,HardwareMenu menu,int mx,int my){
        DesktopChrome.window(s,left,top,WIDTH,HEIGHT,ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
        s.item(icon,left+4,top+3);
        s.text(title.getVisualOrderText(),left+24,top+7,ScreenFrame.TEXT);
        drawButton(s,help,"help_button",mx,my);
        drawButton(s,close,"close",mx,my);
        DesktopChrome.surface(s,"inset",left+6,top+21,WIDTH-12,98,ScreenFrame.FIELD);
        s.sprite("advanced_board",left+8,top+23,WIDTH-16,94);
        int[] targets={0,1,6,3,4};
        for(int i:targets){
            int x=left+X[i]+8+(i==1 || i==4?10:0),y=top+Y[i];
            var label=Component.translatable("mainframe.advanced.label."+i);
            s.text(label.getVisualOrderText(),x-font.width(label)/2,y-13,ScreenFrame.ACCENT);
        }
        for(int i=0;i<menu.slots.size();i++){
            var slot=menu.slots.get(i);
            int x=left+slot.x-1,y=top+slot.y-1;
            if(i<SIZE)s.rect(x-1,y-1,20,20,slot.hasItem()?ScreenFrame.ACCENT:0xff596c69);
            DesktopChrome.surface(s,"inset",x,y,18,18,ScreenFrame.FIELD);
        }
        var label=Component.translatable("mainframe.station.production.inventory");
        s.text(label.getVisualOrderText(),left+(WIDTH-font.width(label))/2,top+PLAYER_Y-13,ScreenFrame.ACCENT);
    }
}
