package net.sprocketgames.mainframe.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.util.FormattedCharSequence;
import net.sprocketgames.mainframe.terminal.DesktopChrome;

/** Desktop-style chrome for full-screen views with a native Minecraft input surface. */
public final class ScreenFrame {
    public static final int PANEL=0xff223136, FIELD=0xff172428, TEXT=0xffecf0e6, MUTED=0xffa0b1ae;
    public static final int ACCENT=0xff8bcbbb, LINE=0xff43595b, TITLE=0xff365d60;
    public static final int BODY_TOP=25;
    private ScreenFrame(){}
    public interface Surface {
        void rect(int x,int y,int width,int height,int color);
        void text(FormattedCharSequence text,int x,int y,int color);
        default void text(String text,int x,int y,int color){
            text(net.minecraft.network.chat.Component.literal(text).getVisualOrderText(),x,y,color);
        }
    }
    public static void base(Surface surface,int width,int height,String heading){
        surface.rect(0,0,width,height,PANEL);
        surface.rect(0,0,width,21,TITLE);
        surface.rect(0,20,width,1,ACCENT);
        surface.text(heading,8,6,TEXT);
    }
    public static void button(Surface s,Font font,Button b,int mouseX,int mouseY,ActionTone tone,boolean selected,boolean popup){
        button(s,font,b,mouseX,mouseY,tone,selected,popup,0);
    }
    public static void button(Surface s,Font font,Button b,int mouseX,int mouseY,ActionTone tone,boolean selected,boolean popup,int accent){
        button(s,font,b,mouseX,mouseY,tone,selected,popup,accent,0);
    }
    public static void button(Surface s,Font font,Button b,int mouseX,int mouseY,ActionTone tone,boolean selected,boolean popup,int accent,int leading){
        button(s,font,b,mouseX,mouseY,tone,selected,popup,accent,leading,null,false);
    }
    static void windowButton(BasicConsole.ChromeSurface s,Font font,Button b,int mouseX,int mouseY,
                             ActionTone tone,boolean selected,boolean popup,boolean pressed){
        button(s,font,b,mouseX,mouseY,tone,selected,popup,0,popup?11:0,s,pressed);
    }
    private static void button(Surface s,Font font,Button b,int mouseX,int mouseY,ActionTone tone,boolean selected,
                               boolean popup,int accent,int leading,DesktopChrome.Surface chrome,boolean pressed){
        int x=b.getX(),y=b.getY(),width=b.getWidth(),height=b.getHeight();
        boolean hot=b.active && (b.isMouseOver(mouseX,mouseY)||b.isFocused());
        int edge=b.active?(hot?ACCENT:0xff6b8989):LINE;
        int background=!b.active?0xff28393c:tone==ActionTone.DELETE?0xff793b35:
                tone==ActionTone.REMOVE?0xff795842:hot || selected?TITLE:0xff34474a;
        if(chrome!=null)DesktopChrome.surface(chrome,!b.active || selected || hot && pressed?"inset":"raised",x,y,width,height,background);
        else{
            s.rect(x,y,width,height,b.active && accent!=0 ? accent : edge);
            s.rect(x+1,y+1,width-2,height-2,background);
        }
        String label=b.getMessage().getString();
        int room=Math.max(0,width-8-leading);
        if(font.width(label)>room)label=font.plainSubstrByWidth(label,Math.max(0,room-font.width("…")))+"…";
        s.text(label,popup?x+5+leading:x+(width-font.width(label)+leading)/2,y+(height-font.lineHeight)/2+1,b.active && accent!=0 ? accent : b.active?TEXT:MUTED);
    }
    static void windowField(BasicConsole.ChromeSurface s,net.minecraft.client.gui.components.EditBox field,int x,int y,int width,int height){
        DesktopChrome.surface(s,"inset",x,y,width,height,FIELD);
        if(field.isFocused())s.rect(x+1,y+height-2,width-2,1,ACCENT);
        s.field(field);
    }
}
