package net.sprocketgames.mainframe.client;

import java.util.List;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.*;
import static net.sprocketgames.mainframe.hardware.ControlRoomLibrary.DisplayOption.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board;
import net.sprocketgames.mainframe.core.StarterRule.Reading;

/** Uses logical dashboard pixels for both the desktop and physical panel. */
public final class DashboardPainter {
    public interface Surface {
        void rect(int x,int y,int w,int h,int color);
        default void background(Board board){rect(0,0,board.width(),board.height(),board.background());}
        void text(String label,int x,int y,int color);
        default void item(String id,int x,int y){}
        default void item(String id,int x,int y,int size){item(id,x,y);}
        default void text(String label,int x,int y,int color,int scale){text(label,x,y,color);}
    }
    public static Surface viewport(Surface surface,net.sprocketgames.mainframe.hardware.display.DisplayProfile.Mapping map,int brightness){
        return new Surface(){
            public void item(String id,int x,int y,int size){
                if(x>=map.left() && y>=map.top() && x+size<=map.right() && y+size<=map.bottom())surface.item(id,x,y,size);
            }
            private int tone(int c){return c&0xff000000 | (c>>>16&255)*brightness/100<<16 | (c>>>8&255)*brightness/100<<8 | (c&255)*brightness/100;}
            public void rect(int x,int y,int w,int h,int c){
                int left=Math.max(x,map.left()),top=Math.max(y,map.top());
                int right=Math.min(x+w,map.right()),bottom=Math.min(y+h,map.bottom());
                if(right>left && bottom>top)surface.rect(left,top,right-left,bottom-top,tone(c));
            }
            public void text(String s,int x,int y,int c){text(s,x,y,c,1);}
            public void text(String s,int x,int y,int c,int scale){
                if(y<map.top() || y+9*scale>map.bottom() || x>=map.right())return;
                var font=Minecraft.getInstance().font;
                if(x<map.left()){
                    int cut=font.plainSubstrByWidth(s,(map.left()-x)/scale).length();
                    if(cut<s.length())cut++;x+=scale*font.width(s.substring(0,cut));s=s.substring(cut);
                }
                if(x<map.right())surface.text(font.plainSubstrByWidth(s,(map.right()-x)/scale),x,y,tone(c),scale);
            }
        };
    }
    private static String format(net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Widget widget,long value){
        var options=widget.format();
        boolean percent=widget.percentage();
        boolean temperature=widget.source()!=null && widget.source().input().circuitTemperature();
        var number=java.math.BigDecimal.valueOf(value,percent?2:temperature?1:0);
        String units = options.units() && widget.source() != null
                ? net.sprocketgames.mainframe.hardware.ControlRoomLibrary.units(widget.source()) : "";
        units=net.sprocketgames.mainframe.core.NumberText.unit(units,value);
        boolean storage = units.equals("MB");
        if (storage && options.abbreviated() && value >= 1024) {
            number = number.divide(java.math.BigDecimal.valueOf(net.sprocketgames.mainframe.core.ComputingResources.MB_PER_GB));
            if (options.digits() < 0) number = number.setScale(2, java.math.RoundingMode.HALF_UP);
            units = "GB";
        }
        int scale=0;
        if(options.abbreviated() && !storage)while(scale<4 && number.abs().compareTo(java.math.BigDecimal.valueOf(1000))>=0){
            number=number.movePointLeft(3);scale++;
        }
        String digits=options.digits()<0?net.sprocketgames.mainframe.core.NumberText.compact(
                scale==0?number:number.setScale(1,java.math.RoundingMode.HALF_UP))
                :net.sprocketgames.mainframe.core.NumberText.plain(number.setScale(options.digits(),java.math.RoundingMode.HALF_UP));
        String suffix=switch(scale){case 1->"k";case 2->"M";case 3->"G";case 4->"T";default->"";};
        return digits+suffix+(options.units()?(percent?"%":units.isEmpty()?"":" "+units):"");
    }
    private DashboardPainter(){}
    private static final Reading MISSING=Reading.missing();
    private static final int TRACK=0xff17292d, RIM=0xff51656a, NEUTRAL=0xff98a5a7;
    private static final int DIAL=40;
    private static final int[] OUTER=new int[DIAL],INNER=new int[DIAL];
    static {
        for(int i=0;i<DIAL;i++){
            double x=i+.5-DIAL/2;
            OUTER[i]=(int)Math.round(Math.sqrt(400-x*x));
            INNER[i]=(int)Math.round(Math.sqrt(Math.max(0,225-x*x)));
        }
    }
    private static String label(String key){return Component.translatable("mainframe.station."+key).getString();}
    private static void fitted(Surface p,String text,int x,int y,int width,int height,int colour,int limit,Alignment align){
        if(width<2 || height<9 || text.isEmpty())return;
        var font=Minecraft.getInstance().font;
        int measured=font.width(text);
        int scale=Math.max(1,Math.min(limit,Math.min(height/9,width/Math.max(1,measured))));
        if(measured*scale>width){text=font.plainSubstrByWidth(text,Math.max(0,width/scale-font.width("…")))+"…";measured=font.width(text);}
        int spare=width-measured*scale;
        int offset=align==Alignment.CENTRE?spare/2:align==Alignment.RIGHT?spare:0;
        p.text(text,x+offset,y+(height-9*scale)/2,colour,scale);
    }
    private static void textBlock(Surface surface,String title,int x,int y,int width,int height,int colour,Format format){
        var font=Minecraft.getInstance().font;
        int requested=format.textSize();
        int scale=requested==0?Math.clamp(Math.min(width/Math.max(1,font.width(title)),height/9),1,4):requested;
        java.util.List<net.minecraft.network.chat.FormattedText> lines;
        while(true){
            lines=font.getSplitter().splitLines(title,Math.max(1,width/scale),net.minecraft.network.chat.Style.EMPTY);
            if(scale==1 || lines.size()*font.lineHeight*scale<=height)break;
            scale--;
        }
        int lineHeight=font.lineHeight*scale;
        int count=Math.min(lines.size(),height/lineHeight);
        int top=y+(height-count*lineHeight)/2;
        for(int i=0;i<count;i++){
            String line=lines.get(i).getString();
            if(i+1==count && count<lines.size())line=font.plainSubstrByWidth(line,Math.max(0,width/scale-font.width("…")))+"…";
            fitted(surface,line,x,top+i*lineHeight,width,lineHeight,colour,scale,format.alignment());
        }
    }
    private static void lamp(Surface p,int x,int y,int size,int colour){
        int cut=Math.max(1,size/5);
        p.rect(x+cut,y,size-2*cut,size,TRACK);p.rect(x,y+cut,size,size-2*cut,TRACK);
        p.rect(x+cut,y+1,size-2*cut,size-2,colour);p.rect(x+1,y+cut,size-2,size-2*cut,colour);
        p.rect(x+cut,y+cut,Math.max(1,size/4),1,0xffd2dfdb);
    }
    private static void gauge(Surface p,int x,int y,int width,int height,double fraction,int colour,int track){
        int bottom=y+height, filled=(int)Math.round((1-Math.cos(Math.PI*fraction))*DIAL/2);
        for(int i=0;i<DIAL;i++){
            int left=x+i*width/DIAL,right=x+(i+1)*width/DIAL;
            int outer=(OUTER[i]*height+10)/20,inner=(INNER[i]*height+10)/20;
            if(right>left && outer>inner)p.rect(left,bottom-outer,right-left,outer-inner,i<filled?colour:track);
        }
    }
    private static int muted(Board board){return board.lightSurface()?0xff52646a:NEUTRAL;}
    private static void commands(Surface p,Board board,Widget widget,Reading reading,int hovered,boolean pressed){
        int count=widget.kind()==Kind.PULSE?1:3,inner=widget.width()-6,h=widget.controlHeight(),y=widget.controlTop();
        boolean available=widget.output()!=null && reading.available();
        for(int i=0;i<count;i++){
            int x=count==1?widget.x()+3:widget.segmentEdge(i),w=count==1?inner:widget.segmentEdge(i+1)-x-1;
            boolean hot=available && hovered==(count==1?1:i);
            boolean down=available && (count==1?reading.value()==1:reading.value()==i) || hot && pressed;
            p.rect(x,y,w,h,TRACK);
            if(h<4)continue;
            int face=!available?0xff354347:down?board.accent():hot?0xff607578:0xff43565b;
            p.rect(x+1,y+1,w-2,h-2,face);
            p.rect(x+1,y+1,w-2,1,down?TRACK:RIM);
            String key=count==1?"pulse":i==0?"auto":i==1?"on_short":"off_short";
            fitted(p,label(key),x+1,y+(down?1:0),w-2,h,down?(board.lightSurface()?0xfff7fbfa:TRACK):available?0xffe2eeea:NEUTRAL,1,Alignment.CENTRE);
        }
        int foot=y+h+2,remaining=widget.y()+widget.height()-foot-1,x=widget.x()+4;
        if(widget.kind()==Kind.INDICATOR && remaining>=6){
            int size=Math.min(9,remaining);
            lamp(p,x,foot,size,!available || reading.capacity()==0?NEUTRAL:reading.stored()>0?board.accent():RIM);x+=size+3;
        }
        if(!widget.format().has(HIDE_STATUS) && remaining>=9){
            String key=widget.output()==null?"unbound":!available?"unavailable":reading.value()==3?"overridden":widget.kind()==Kind.INDICATOR && reading.capacity()>0?
                    (reading.stored()>0?"output_on":"output_off"):reading.value()==1?"manual_on":reading.value()==2?"manual_off":"auto";
            String status=label(key);
            if(available && reading.interval()>0)status+=" · "+Math.ceilDiv(reading.interval(),20)+"s";
            fitted(p,status,x,foot,widget.x()+widget.width()-x-3,remaining,available?board.skin().text():muted(board),1,Alignment.LEFT);
        }
    }
    public static void draw(Board board,List<Reading> values,java.util.Map<java.util.UUID,ChartFrame> charts,Surface target){
        draw(board,values,charts,target,-1,false);
    }
    public static void draw(Board board,List<Reading> values,java.util.Map<java.util.UUID,ChartFrame> charts,Surface target,int hovered,boolean pressed){
        target.background(board);
        for(int i=0;i<board.widgets().size();i++){
            Widget widget=board.widgets().get(i);
            Reading reading=i<values.size()?values.get(i):MISSING;
            boolean sampled=i<values.size();
            int hot=hovered>=0 && hovered/3==i?hovered%3:-1;
            if(widget.kind()==Kind.CHART){
                drawWidget(board,widget,reading,sampled,charts,target,hot,pressed);
                continue;
            }
            var drawing=DRAWINGS.get(widget);
            if(drawing==null){
                drawing=new Drawing();DRAWINGS.put(widget,drawing);
            }
            if(!drawing.matches(board,reading,sampled,hot,pressed && hot>=0)){
                drawing.reset(board,reading,sampled,hot,pressed && hot>=0);
                drawWidget(board,widget,reading,sampled,charts,drawing,hot,pressed);
            }
            drawing.paint(target);
        }
    }
    private static final java.util.Map<Widget,Drawing> DRAWINGS=new java.util.LinkedHashMap<>(128,.75f,true){
        protected boolean removeEldestEntry(java.util.Map.Entry<Widget,Drawing> eldest){return size()>512;}
    };
    private record Stroke(int x,int y,int width,int height,int colour,String text,String item){}
    private static final class Drawing implements Surface{
        final java.util.ArrayList<Stroke> strokes=new java.util.ArrayList<>();
        Skin skin;
        Object language;
        int accent,background,hover;
        boolean sampled,pressed,available;
        long value,stored,capacity,seconds;
        boolean matches(Board b,Reading r,boolean sample,int hot,boolean down){
            return skin!=null && skin.equals(b.skin()) && accent==b.accent() && background==b.background() && language==net.minecraft.locale.Language.getInstance()
                    && sampled==sample && hover==hot && pressed==down && available==r.available() && value==r.value()
                    && stored==r.stored() && capacity==r.capacity() && seconds==Math.ceilDiv(r.interval(),20);
        }
        void reset(Board b,Reading r,boolean sample,int hot,boolean down){
            strokes.clear();skin=b.skin();accent=b.accent();background=b.background();language=net.minecraft.locale.Language.getInstance();
            sampled=sample;hover=hot;pressed=down;available=r.available();value=r.value();stored=r.stored();capacity=r.capacity();seconds=Math.ceilDiv(r.interval(),20);
        }
        public void rect(int x,int y,int w,int h,int colour){if(w>0 && h>0)strokes.add(new Stroke(x,y,w,h,colour,null,null));}
        public void item(String id,int x,int y,int size){strokes.add(new Stroke(x,y,size,0,0,null,id));}
        public void text(String label,int x,int y,int colour){text(label,x,y,colour,1);}
        public void text(String label,int x,int y,int colour,int scale){strokes.add(new Stroke(x,y,scale,0,colour,label,null));}
        void paint(Surface p){
            for(int i=0;i<strokes.size();i++){
                var s=strokes.get(i);
                if(s.text!=null)p.text(s.text,s.x,s.y,s.colour,s.width);
                else if(s.item!=null)p.item(s.item,s.x,s.y,s.width);
                else p.rect(s.x,s.y,s.width,s.height,s.colour);
            }
        }
    }
    private static void drawWidget(Board board,Widget widget,Reading reading,boolean sampled,java.util.Map<java.util.UUID,ChartFrame> charts,
                                   Surface target,int hovered,boolean pressed){
        Kind kind=widget.kind();Format fmt=widget.format();
        int x=widget.x(),y=widget.y(),w=widget.width(),h=widget.height();
        if(kind!=Kind.TEXT){
            if(!board.skin().transparent())target.rect(x,y,w,h,board.skin().widget());
            if(board.skin().border())target.rect(x,y,2,h,board.accent());
        }
        int left=x+4,top=y+3,width=w-8,height=h-6;
        String title=widget.title().isBlank()?label("widget."+kind.name().toLowerCase(java.util.Locale.ROOT)):widget.title();
        if(kind==Kind.TEXT){
            textBlock(target,title,left,top,width,height,board.skin().heading(),fmt);return;
        }
        if(!fmt.has(HIDE_TITLE)){
            fitted(target,title,left,top,width,9,board.skin().heading(),1,Alignment.LEFT);top+=11;height-=11;
        }
        if(height<1)return;
        boolean valid=reading.available() && widget.source()!=null;
        if(widget.control()){commands(target,board,widget,reading,hovered,pressed);return;}
        if(kind==Kind.ICON){
            int size=Math.min(96,Math.min(width,height));
            if(!widget.icon().isBlank())target.item(widget.icon(),left+(width-size)/2,top+(height-size)/2,size);
            else fitted(target,label("unbound"),left,top,width,height,muted(board),1,Alignment.CENTRE);
            return;
        }
        if(kind==Kind.CHART){
            var plot=widget.output()==null?null:charts.get(widget.output());
            if(plot!=null)ChartPainter.dashboard(target,plot,left,top,width,height);
            else fitted(target,label(widget.output()==null?"unbound":"unavailable"),left,top,width,height,muted(board),1,Alignment.CENTRE);
            return;
        }
        boolean hardware=widget.usesHardwareCapacity();
        long amount=hardware?reading.stored():reading.value();
        if(valid && hardware && widget.percentage()){
            valid=reading.capacity()>0;
            if(valid)amount=Math.round(10000.0*reading.stored()/reading.capacity());
        }
        String value=valid?format(widget,amount):label(widget.source()==null?"unbound":sampled?"unavailable":"no_reading_yet");
        var tones=fmt.tones();
        int colour=!valid?muted(board):widget.matches(amount,true)?tones.criticalColour(board.lightSurface()):widget.matches(amount,false)?tones.warningColour(board.lightSurface()):tones.normal(board.accent());
        long minimum=widget.sampleUnits(widget.minimum()),maximum=widget.sampleUnits(widget.maximum());
        double fraction=hardware?(reading.capacity()>0?Math.clamp(reading.stored()/(double)reading.capacity(),0,1):0):
                valid?Math.clamp((amount-(double)minimum)/(maximum-(double)minimum),0,1):0;
        if(kind==Kind.VALUE){fitted(target,value,left,top,width,height,colour,valid?4:1,Alignment.LEFT);return;}
        if(kind==Kind.STATUS){
            int size=Math.max(4,Math.min(24,Math.min(width,height)));
            boolean text=!fmt.has(HIDE_STATUS);
            if(text && !valid)size=Math.clamp(width-Minecraft.getInstance().font.width(value)-4,4,size);
            lamp(target,text?left:left+(width-size)/2,top+(height-size)/2,size,colour);
            if(text)fitted(target,valid?label(reading.value()>=maximum?"threshold_met":"below_threshold"):value,left+size+4,top,width-size-4,height,valid?board.skin().text():muted(board),valid?2:1,Alignment.LEFT);
            return;
        }
        boolean show=!fmt.has(HIDE_VALUE) || !valid;
        if(kind==Kind.BAR){
            int labelHeight=show && height>=14?Math.min(22,height/2+2):0;
            if(labelHeight>0)fitted(target,value,left,top,width,labelHeight,valid?board.skin().text():muted(board),valid?2:1,Alignment.LEFT);
            int barY=top+labelHeight,barH=height-labelHeight;
            target.rect(left,barY,width,barH,valid?RIM:NEUTRAL);
            if(barH>=3){
                target.rect(left+1,barY+1,width-2,barH-2,board.lightSurface()?0xffcdd7d8:TRACK);
                int fill=(int)Math.round((width-2)*fraction);
                if(fill>0)target.rect(left+1,barY+1,fill,barH-2,colour);
            }
        }else if(kind==Kind.GAUGE){
            if(!valid && height>=20){
                fitted(target,value,left,top+height-10,width,10,muted(board),1,Alignment.CENTRE);
                height-=12;show=false;
            }
            int dialW=Math.min(width,height*2),dialH=Math.max(1,dialW/2);
            int gx=left+(width-dialW)/2,gy=top+(height-dialH)/2;
            gauge(target,gx,gy,dialW,dialH,fraction,colour,board.lightSurface()?0xffbcc9cc:RIM);
            if(show)fitted(target,value,gx+dialW/6,gy+dialH/2,dialW*2/3,Math.max(9,dialH/2),valid?board.skin().text():muted(board),valid?3:1,Alignment.CENTRE);
        }
    }
}
