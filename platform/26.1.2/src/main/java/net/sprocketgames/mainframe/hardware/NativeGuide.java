package net.sprocketgames.mainframe.hardware;

import net.sprocketgames.mainframe.client.ScreenFrame;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class NativeGuide extends BoardGuide {
    NativeGuide(BoardLayout layout,net.minecraft.core.BlockPos anchor,net.minecraft.client.gui.screens.Screen parent){
        super(layout,anchor,parent);
    }
    void transmit(BoardPacket packet){net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(packet);}
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent e,boolean twice){return super.mouseClicked(e,twice)||pick(e.x(),e.y(),e.button());}
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent e,double dx,double dy){return drag(e.x(),e.y(),e.button(),dx,dy)||super.mouseDragged(e,dx,dy);}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float tick){
        var surface=new ScreenFrame.Surface(){
            public void rect(int x,int y,int w,int h,int color){g.fill(x,y,x+w,y+h,color);}
            public void text(net.minecraft.util.FormattedCharSequence value,int x,int y,int color){g.text(font,value,x,y,color,false);}
        };
        background(surface);
        if(!materials)GuideScene.render(this,g);
        labels(surface::text);
        chrome(surface,x,y);
        super.extractRenderState(g,x,y,tick);
    }
}
