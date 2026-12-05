package net.sprocketgames.mainframe.client;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Scrollable single-selection popup for compact equipment screens. */
final class ConsoleDropdown<T> {
    private static final int ROW=18;
    private final List<T> choices;
    private final Function<T,Component> label,tip;
    private final Consumer<T> pick;
    private final int x,y,width,shown;
    private final T selected;
    private int first,cursor;

    ConsoleDropdown(Button anchor,int top,int bottom,List<T> choices,T selected,
                    Function<T,Component> label,Function<T,Component> tip,Consumer<T> pick){
        this.choices=List.copyOf(choices);
        this.label=label;this.tip=tip;this.pick=pick;this.selected=selected;
        x=anchor.getX();width=anchor.getWidth();
        int below=anchor.getY()+anchor.getHeight()+2;
        int roomBelow=bottom-below,roomAbove=anchor.getY()-top-2;
        boolean down=roomBelow>=choices.size()*ROW+4 || roomBelow>=roomAbove;
        shown=Math.min(choices.size(),Math.max(1,(Math.max(roomBelow,roomAbove)-4)/ROW));
        y=down?below:anchor.getY()-shown*ROW-6;
        cursor=selected==null?0:Math.max(0,choices.indexOf(selected));
        first=Math.min(cursor,choices.size()-shown);
    }

    boolean contains(double px,double py){return px>=x && px<x+width && py>=y && py<y+shown*ROW+4;}

    boolean scroll(double amount){
        if(amount==0)return false;
        first=Math.clamp(first-(int)Math.signum(amount),0,choices.size()-shown);
        cursor=Math.clamp(cursor,first,first+shown-1);
        return true;
    }

    void click(double px,double py){
        int row=(int)(py-y-2)/ROW;
        if(py<y+2 || row<0 || row>=shown)return;
        if(shown<choices.size() && px>=x+width-7){
            first=Math.clamp((int)((py-y-2)*(choices.size()-shown)/(shown*ROW-1)),0,choices.size()-shown);
            cursor=first;
        }else pick.accept(choices.get(first+row));
    }

    boolean key(int key){
        if(key==257 || key==335 || key==32){pick.accept(choices.get(cursor));return true;}
        int next=switch(key){
            case 264->cursor+1;case 265->cursor-1;
            case 268->0;case 269->choices.size()-1;
            case 266->cursor-shown;case 267->cursor+shown;
            default->-1;
        };
        if(next==-1 && key!=265 && key!=266)return false;
        cursor=Math.clamp(next,0,choices.size()-1);
        first=Math.clamp(first,cursor-shown+1,cursor);
        return true;
    }

    void paint(BasicConsole.Surface surface,Font font,int mouseX,int mouseY){
        surface.rect(x,y,width,shown*ROW+4,ScreenFrame.ACCENT);
        surface.rect(x+1,y+1,width-2,shown*ROW+2,ScreenFrame.FIELD);
        for(int i=0;i<shown;i++){
            var choice=choices.get(first+i);
            int rowY=y+2+i*ROW;
            boolean hover=contains(mouseX,mouseY) && mouseY>=rowY && mouseY<rowY+ROW;
            if(hover || first+i==cursor)surface.rect(x+2,rowY,width-4,ROW,ScreenFrame.TITLE);
            if(choice.equals(selected))surface.rect(x+3,rowY+4,2,ROW-8,ScreenFrame.ACCENT);
            String name=label.apply(choice).getString();
            surface.text(BasicConsole.fit(font,name,width-16),x+8,rowY+5,ScreenFrame.TEXT);
            if(hover){
                var hint=tip.apply(choice);
                if(hint!=null)surface.tooltip(hint,mouseX,mouseY);
                else if(font.width(name)>width-16)surface.tooltip(Component.literal(name),mouseX,mouseY);
            }
        }
        if(shown<choices.size()){
            int track=shown*ROW;
            int thumb=Math.max(8,track*shown/choices.size());
            surface.rect(x+width-5,y+2,3,track,ScreenFrame.PANEL);
            surface.rect(x+width-5,y+2+(track-thumb)*first/(choices.size()-shown),3,thumb,ScreenFrame.ACCENT);
        }
    }
}
