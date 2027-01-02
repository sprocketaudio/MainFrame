package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** A local colour draft. Only choosing a preset, Default or Done changes the property. */
final class DesktopColourPicker {
    static final int[] PRESETS={0xff85d6bd,0xffe6ae70,0xffa5a0df,0xff54913c,0xffdf8795,0xff8dbdea,0xffe18676,0xfffaf3df};
    private static final int SERIES_COLOUR_COUNT=6;
    static int seriesColour(int index){return PRESETS[index%SERIES_COLOUR_COUNT];}
    final List<AbstractWidget> controls=new ArrayList<>();
    final String title;
    final boolean inherited;
    final Consumer<Integer> choose;
    final Runnable cancel;
    int x,y,colour,channel=-1;
    String hex;
    EditBox input;
    Button done;
    static final int WIDTH=180,HEIGHT=136;
    DesktopColourPicker(String title,int colour,boolean inherited,Consumer<Integer> choose,Runnable cancel){
        this.title=title;this.colour=colour;this.inherited=inherited;this.choose=choose;this.cancel=cancel;hex=hex(colour);
    }
    private static String hex(int rgb){return String.format(Locale.ROOT,"%06X",rgb&0xffffff);}
    private static String label(String key){return Component.translatable("mainframe.station."+key).getString();}
    void layout(Font font,int x,int y){
        this.x=x;this.y=y;controls.clear();
        for(int i=0;i<PRESETS.length;i++){
            int preset=PRESETS[i];
            add(i<SERIES_COLOUR_COUNT?label("series_colour."+i):label(i==6?"widget_colour.red":"widget_colour.white"),8+i*21,20,17,15,()->choose.accept(preset));
        }
        input=new DesktopField(font,x+30,y+91,76,10,Component.translatable("mainframe.station.rgb"));
        input.setBordered(false);input.setMaxLength(7);input.setValue(hex);controls.add(input);
        if(inherited)add(label("colour_default"),7,115,49,15,()->choose.accept(null));
        add(label("cancel"),67,115,50,15,cancel);
        done=add(label("done"),121,115,50,15,()->choose.accept(colour));
        parse(hex);input.setResponder(this::parse);
    }
    private void parse(String text){
        hex=text;String value=text.startsWith("#")?text.substring(1):text;
        done.active=value.length()==6 && value.chars().allMatch(c->Character.digit(c,16)>=0);
        if(done.active)colour=0xff000000|Integer.parseInt(value,16);
    }
    private Button add(String title,int dx,int dy,int w,int h,Runnable action){
        Button b=Button.builder(Component.literal(title),ignored->action.run()).bounds(x+dx,y+dy,w,h).build();controls.add(b);return b;
    }
    boolean begin(double mx,double my){
        if(mx<x+24 || mx>=x+170 || my<y+39 || my>=y+84)return false;
        channel=(int)(my-y-39)/15;move(mx);return true;
    }
    void move(double mx){
        int shift=(2-channel)*8;
        int value=Math.clamp((int)Math.round((mx-x-24)*255/145),0,255);
        input.setValue(hex((colour & ~(255<<shift))|value<<shift));
    }
    void paint(StationScreenBase.Paint p,Font font,DesktopPalette theme,int mx,int my){
        p.rect(x,y,WIDTH,HEIGHT,DesktopPalette.PANEL);p.sprite("frame",x,y,WIDTH,HEIGHT);p.text(title,x+8,y+6,DesktopPalette.TEXT);
        for(int i=0;i<8;i++){
            var b=controls.get(i);p.rect(b.getX(),b.getY(),17,15,b.isMouseOver(mx,my)||PRESETS[i]==colour?theme.accent:DesktopPalette.TRACK);
            p.rect(b.getX()+2,b.getY()+2,13,11,PRESETS[i]);
        }
        for(int i=0;i<3;i++){
            int v=(colour>>((2-i)*8))&255,ry=y+40+i*15;
            p.text(i==0?"R":i==1?"G":"B",x+9,ry,DesktopPalette.TEXT);
            p.rect(x+24,ry+2,146,6,DesktopPalette.TRACK);
            p.rect(x+24,ry+2,v*145/255+1,6,i==0?0xffca837b:i==1?0xff87b991:0xff899dc4);
            p.rect(x+24+v*145/255,ry,2,10,DesktopPalette.TEXT);
        }
        p.text("#",x+10,y+91,DesktopPalette.MUTED);p.rect(x+116,y+86,54,17,colour);
    }
}
