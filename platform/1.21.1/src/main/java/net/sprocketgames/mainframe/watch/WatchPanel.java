package net.sprocketgames.mainframe.watch;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

final class WatchPanel extends Wheel {
    WatchPanel(boolean wheel,Screen previous){super(wheel,previous);}
    static Paint paint(GuiGraphics g){
        return new Paint(){
            public void rect(int x,int y,int w,int h,int c){g.fill(x,y,x+w,y+h,c);}
            public void label(String text,int x,int y,int c){g.drawString(Minecraft.getInstance().font,text,x,y,c,false);}
        };
    }
    static void install(){
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post event)->hud(paint(event.getGuiGraphics())));
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float tick){}
    @Override public void render(GuiGraphics g,int x,int y,float tick){draw(paint(g),x,y);}
    @Override public boolean keyReleased(int k,int scan,int modifiers){
        return release(binding.matches(k,scan)) || super.keyReleased(k,scan,modifiers);
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        return release(binding.matchesMouse(button)) || super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        return button==0 && click(x,y) || super.mouseClicked(x,y,button);
    }
}
