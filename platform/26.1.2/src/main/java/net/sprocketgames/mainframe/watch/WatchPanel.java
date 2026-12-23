package net.sprocketgames.mainframe.watch;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

final class WatchPanel extends Wheel {
    WatchPanel(boolean wheel,Screen previous){super(wheel,previous);}
    static Paint paint(GuiGraphicsExtractor g){
        return new Paint(){
            public void rect(int x,int y,int w,int h,int c){g.fill(x,y,x+w,y+h,c);}
            public void label(String text,int x,int y,int c){g.text(Minecraft.getInstance().font,text,x,y,c,false);}
        };
    }
    static void install(){
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post event)->hud(paint(event.getGuiGraphics())));
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int x,int y,float tick){}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float tick){draw(paint(g),x,y);}
    @Override public boolean keyReleased(net.minecraft.client.input.KeyEvent e){
        return release(binding.matches(e)) || super.keyReleased(e);
    }
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent e){
        return release(binding.matchesMouse(e)) || super.mouseReleased(e);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent e,boolean twice){
        return e.button()==0 && click(e.x(),e.y()) || super.mouseClicked(e,twice);
    }
}
