package net.sprocketgames.basecontrol.terminal;

import net.minecraft.client.gui.Font;

final class DesktopCheckbox {
    private DesktopCheckbox(){}
    static void paint(StationScreenBase.Paint p,Font font,int x,int y,int width,String label,boolean checked,boolean enabled,boolean hot){
        String sprite=checked?(enabled?(hot?"checkbox_on_hover":"checkbox_on_idle"):"checkbox_on_disabled"):
                (enabled?(hot?"checkbox_off_hover":"checkbox_off_idle"):"checkbox_off_disabled");
        p.sprite(sprite,x,y,10,10);
        p.text(font.plainSubstrByWidth(label,Math.max(0,width-14)),x+14,y+1,enabled?DesktopPalette.TEXT:DesktopPalette.MUTED);
    }
}
