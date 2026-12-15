package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import net.sprocketgames.mainframe.terminal.StationClient;

import static net.sprocketgames.mainframe.hardware.power.BoilerMenu.*;

final class BoilerPanel {
    interface Surface extends ScreenFrame.Surface, DesktopChrome.Surface {
        void item(ItemStack icon,int x,int y);
    }

    private final ItemStack icon=PowerRegistration.FUEL.get().asItem().getDefaultInstance();
    private final int left,top;
    final Button help,close;
    boolean openingHelp;

    BoilerPanel(Screen screen,int left,int top){
        this.left=left;
        this.top=top;
        help=button(DesktopChrome.HELP_FROM_RIGHT,"mainframe.station.help",
                ()->openHelp(screen));
        close=button(DesktopChrome.CLOSE_FROM_RIGHT,"gui.mainframe.peripheral.close",screen::onClose);
    }

    private void openHelp(Screen parent){
        openingHelp=true;
        try{
            StationClient.openContextHelp(parent,"power_thermal");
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

    Component hint(BoilerMenu menu,int mx,int my){
        int x=mx-left,y=my-top;
        if(Math.abs(x-WIDTH/2)>18 || y<22 || y>54 || y>=36 && menu.getSlot(0).hasItem())return null;
        var text=Component.empty();
        for(var f:ThermalPlant.Fuel.values()){
            if(f==ThermalPlant.Fuel.CHARCOAL_BLOCK && !BuiltInRegistries.ITEM.getTagOrEmpty(PowerRegistration.CHARCOAL_BLOCKS).iterator().hasNext())continue;
            if(f.ordinal()>0)text.append(", ");
            text.append(ThermalStationReadout.fuel(f.ordinal()));
        }
        return Component.translatable("mainframe.thermal.accepts",text);
    }

    void draw(Surface s,Font font,Component title,BoilerMenu menu,int mx,int my){
        DesktopChrome.window(s,left,top,WIDTH,HEIGHT,ScreenFrame.PANEL,ScreenFrame.TITLE,ScreenFrame.ACCENT);
        s.item(icon,left+4,top+3);
        s.text(font.plainSubstrByWidth(title.getString(),WIDTH-70),left+24,top+7,ScreenFrame.TEXT);
        drawButton(s,help,"help_button",mx,my);
        drawButton(s,close,"close",mx,my);

        var fuel=menu.getSlot(0);
        var heading=Component.translatable("mainframe.thermal.fuel_title");
        s.text(heading.getVisualOrderText(),left+(WIDTH-font.width(heading))/2,top+24,ScreenFrame.ACCENT);
        s.rect(left+9,top+PLAYER_Y-20,WIDTH-18,1,ScreenFrame.LINE);
        var label=Component.translatable("mainframe.station.production.inventory");
        s.text(label.getVisualOrderText(),left+(WIDTH-font.width(label))/2,top+PLAYER_Y-14,ScreenFrame.ACCENT);
        for(var slot:menu.slots){
            int x=left+slot.x-1,sy=top+slot.y-1;
            DesktopChrome.surface(s,"inset",x,sy,18,18,ScreenFrame.FIELD);
            if(slot==fuel){
                int input=0xffd39467;
                s.rect(x,sy,18,1,input);
                s.rect(x,sy+17,18,1,input);
                s.rect(x,sy,1,18,input);
                s.rect(x+17,sy,1,18,input);
            }
        }
    }
}
