package net.sprocketgames.basecontrol.terminal;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Dimensions in unzoomed canvas pixels, shared by drawing, links and picking. */
record NodeLayout(int width,int height,List<FormattedCharSequence> title,List<FormattedCharSequence> detail) {
    static final int PADDING=4, GAP=1, MIN_WIDTH=66, MAX_WIDTH=152, MIN_HEIGHT=26;
    static NodeLayout measure(Font font,String title,String detail){
        return measure(font,title,detail,MAX_WIDTH);
    }
    static NodeLayout measure(Font font,String title,String detail,int available){
        int width=Math.clamp(Math.max(font.width(title),font.width(detail))+2*PADDING,MIN_WIDTH,Math.min(MAX_WIDTH,available));
        var heading=font.split(Component.literal(title),width-2*PADDING);
        var lines=font.split(Component.literal(detail),width-2*PADDING);
        int height=2*PADDING+GAP+font.lineHeight*(heading.size()+lines.size())+2;
        return new NodeLayout(width,Math.max(MIN_HEIGHT,height),heading,lines);
    }
    boolean contains(double x,double y){return x>=0 && y>=0 && x<width && y<height;}
}
