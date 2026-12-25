package net.sprocketgames.mainframe.watch;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.terminal.DesktopChrome;


import static net.sprocketgames.mainframe.watch.AugmentMenu.*;

final class AugmentPanel {
    interface Surface extends ScreenFrame.Surface, DesktopChrome.Surface {
        void item(ItemStack icon,int x,int y);
    }

    private final ItemStack icon=new ItemStack(Watches.item());
    private final int left,top;
    final Button settings,close;


    AugmentPanel(Screen screen,int left,int top){
        this.left=left;
        this.top=top;
        settings=button(DesktopChrome.HELP_FROM_RIGHT,"mainframe.watch.preferences",Wheel::settings);
        close=button(DesktopChrome.CLOSE_FROM_RIGHT,"gui.mainframe.peripheral.close",screen::onClose);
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

    Component hint(AugmentMenu menu,int mx,int my){
        if(!menu.getCarried().isEmpty())return null;
        if(settings.isMouseOver(mx,my))return settings.getMessage();
        for(int i=0;i<3;i++){
            var slot=menu.getSlot(i);
            if(!slot.hasItem() && mx>=left+slot.x && mx<left+slot.x+16 && my>=top+slot.y && my<top+slot.y+16)
                return Component.translatable("mainframe.watch.socket",i+1);
        }
        return null;
    }
    void draw(Surface s,Font font,Component title,AugmentMenu menu,int mx,int my){
        DesktopChrome.window(s,left,top,WIDTH,HEIGHT,ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
        s.item(icon,left+4,top+3);
        s.text(title.getVisualOrderText(),left+24,top+7,ScreenFrame.TEXT);
        drawButton(s,settings,"settings",mx,my);
        drawButton(s,close,"close",mx,my);
        DesktopChrome.surface(s,"inset",left+6,top+21,WIDTH-12,94,ScreenFrame.FIELD);
        s.sprite("watch_board",left+8,top+23,WIDTH-16,90);
        s.item(icon,left+29,top+60);
        for(int i=0;i<3;i++){
            var slot=menu.getSlot(i);
            var ability=Augments.ability(slot.getItem());
            int y=top+slot.y+4;
            int colour=ability==null?0xff849e9b:Augments.tint(ability);
            s.rect(left+72,y-1,9,10,0xff203633);
            s.text(Component.literal(""+(i+1)).getVisualOrderText(),left+74,y,ScreenFrame.ACCENT);
            var text=ability==null?Component.translatable("mainframe.watch.empty"):Component.translatable("mainframe.watch.ability."+ability.id());
            s.text(text.getVisualOrderText(),left+112,y,colour);
        }
        for(int i=0;i<menu.slots.size();i++){
            var slot=menu.slots.get(i);
            int x=left+slot.x-1,y=top+slot.y-1;
            if(i<3)s.rect(x-1,y-1,20,20,slot.hasItem()?ScreenFrame.ACCENT:0xff596c69);
            DesktopChrome.surface(s,"inset",x,y,18,18,ScreenFrame.FIELD);
        }
        var label=Component.translatable("mainframe.station.production.inventory");
        s.text(label.getVisualOrderText(),left+(WIDTH-font.width(label))/2,top+PLAYER_Y-13,ScreenFrame.ACCENT);
    }
}
