package net.sprocketgames.mainframe.client;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary;
import net.sprocketgames.mainframe.core.StarterRule;
import net.minecraft.client.Minecraft;
import net.sprocketgames.mainframe.core.RecordingPool.Bucket;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary.*;

/** Coordinates may use decimals. Extrema and inspected values retain their original precision. */
public final class ChartPainter {
    private ChartPainter(){}
    private static final int CACHE_LIMIT=12;
    private static final List<Geometry> cache=new ArrayList<>(CACHE_LIMIT);
    private record Stroke(int x,int y,int width,int height,int colour,String label){}
    private record Column(int left,int right,int top,int bottom,int series,int sample){}
    private static final class Geometry implements DashboardPainter.Surface{
        final WeakReference<List<List<Bucket>>> series;
        final WeakReference<Chart> chart;
        final long from,to;
        final String state;
        final int width,height;
        final boolean axes,legend,annotated;
        int plotLeft,plotRight,plotTop,plotBottom;
        int hoverX=-1;
        Probe probe;
        final List<Stroke> strokes=new ArrayList<>();
        final List<Column> columns=new ArrayList<>();
        Geometry(ChartFrame frame,int width,int height,boolean axes,boolean legend,boolean annotated){
            series=new WeakReference<>(frame.series());chart=new WeakReference<>(frame.chart());
            state=frame.state();from=frame.from();to=frame.to();this.width=width;this.height=height;this.axes=axes;this.legend=legend;this.annotated=annotated;
        }
        public void rect(int x,int y,int w,int h,int colour){strokes.add(new Stroke(x,y,w,h,colour,null));}
        public void text(String s,int x,int y,int colour){strokes.add(new Stroke(x,y,0,0,colour,s));}
    }
    private static Geometry prepared(ChartFrame frame,int w,int h,boolean axes,boolean legend,boolean annotated){
        for(int i=cache.size()-1;i>=0;i--){
            var g=cache.get(i);
            if(g.series.refersTo(null) || g.chart.refersTo(null)){cache.remove(i);continue;}
            if(g.series.refersTo(frame.series()) && g.chart.refersTo(frame.chart()) && java.util.Objects.equals(g.state,frame.state()) && g.from==frame.from()
                    && g.to==frame.to() && g.width==w && g.height==h && g.axes==axes && g.legend==legend && g.annotated==annotated)return g;
        }
        var geometry=new Geometry(frame,w,h,axes,legend,annotated);
        int plotHeight=h;
        if(legend && !frame.chart().series().isEmpty()){
            plotHeight-=12;
            int x=0;
            var font=Minecraft.getInstance().font;
            for(var series:frame.chart().series()){
                String name=net.minecraft.network.chat.Component.translatable("gui.mainframe.input."+series.key().input().ordinal()).getString();
                if(!series.key().resource().isEmpty())name+=" ("+series.key().resource()+")";
                int available=w-x-10;
                if(available<font.width("…"))break;
                if(font.width(name)>available)name=font.plainSubstrByWidth(name,available-font.width("…"))+"…";
                geometry.rect(x,plotHeight+5,6,2,series.color());
                geometry.text(name,x+8,plotHeight+2,0xffb9c9c7);
                x+=font.width(name)+16;
            }
        }
        build(geometry,frame,w,plotHeight,axes);
        if(cache.size()==CACHE_LIMIT)cache.removeFirst();
        cache.add(geometry);
        return geometry;
    }
    private static Bucket hit(Geometry g,ChartFrame frame,int x,int y){
        if(x<g.plotLeft || x>g.plotRight || y<g.plotTop || y>g.plotBottom)return null;
        Column best=null;int distance=Integer.MAX_VALUE;
        for(var c:g.columns){
            if(x<c.left || x>=c.right)continue;
            int dy=Math.max(0,Math.max(c.top-y,y-c.bottom));
            if(dy<distance){best=c;distance=dy;}
        }
        return best==null?null:frame.series().get(best.series).get(best.sample);
    }
    public static Bucket pick(ChartFrame frame,int w,int h,int x,int y){
        return hit(prepared(frame,w,h,true,false,annotations(w,h)),frame,x,y);
    }
    private static double difference(long high,long low){
        long diff=high-low;
        return high>=low && diff<0 || high<low && diff>0?(double)high-low:diff;
    }
    private static int level(long value,long low,long high,int height){
        return high==low?height/2:(int)Math.round(height*Math.clamp(difference(value,low)/difference(high,low),0,1));
    }
    public static Bucket draw(DashboardPainter.Surface p,ChartFrame frame,int x,int y,int w,int h,int mouseX,int mouseY,boolean axes){
        return draw(p,frame,x,y,w,h,mouseX,mouseY,axes,false);
    }
    static void dashboard(DashboardPainter.Surface p,ChartFrame frame,int x,int y,int w,int h){
        draw(p,frame,x,y,w,h,-1,-1,w>=160 && h>=64,true);
    }
    private static Bucket draw(DashboardPainter.Surface p,ChartFrame frame,int x,int y,int w,int h,int mouseX,int mouseY,boolean axes,boolean dashboard){
        int gw=dashboard?Math.min(w,512):axes?w:Math.min(w,256);
        int gh=dashboard?Math.min(h,256):axes?h:Math.min(h,128);
        var geometry=prepared(frame,gw,gh,axes,dashboard && w>=144 && h>=72,!dashboard && axes && annotations(gw,gh));
        for(var stroke:geometry.strokes){
            int left=stroke.x*w/geometry.width,top=stroke.y*h/geometry.height;
            if(stroke.label==null){
                int right=(stroke.x+stroke.width)*w/geometry.width,bottom=(stroke.y+stroke.height)*h/geometry.height;
                p.rect(x+left,y+top,right-left,bottom-top,stroke.colour);
            }else p.text(stroke.label,x+left,y+top,stroke.colour);
        }
        int mx=mouseX-x,my=mouseY-y;
        if(geometry.annotated && mx>=geometry.plotLeft && mx<=geometry.plotRight && my>=geometry.plotTop && my<=geometry.plotBottom){
            int ink=0xff82969a;
            for(int yy=geometry.plotTop;yy<=geometry.plotBottom;yy+=4)p.rect(mouseX,y+yy,1,Math.min(2,geometry.plotBottom-yy+1),ink);
            for(int xx=geometry.plotLeft;xx<=geometry.plotRight;xx+=4)p.rect(x+xx,mouseY,Math.min(2,geometry.plotRight-xx+1),1,ink);
        }
        return axes?hit(geometry,frame,mx,my):null;
    }
    public record Probe(long tick,List<Bucket> samples){}
    private static boolean annotations(int w,int h){return w>=190 && h>=49;}
    /** Samples belong to the time bin under the pointer. A null entry means no sample in that series. */
    public static Probe probe(ChartFrame frame,int w,int h,int x,int y){
        var g=prepared(frame,w,h,true,false,annotations(w,h));
        if(!g.annotated || x<g.plotLeft || x>g.plotRight || y<g.plotTop || y>g.plotBottom || frame.to()<=frame.from())return null;
        if(x==g.hoverX && g.probe!=null)return g.probe;
        long span=frame.to()-frame.from();
        long tick=frame.from()+(x-g.plotLeft)*span/(g.plotRight-g.plotLeft+1);
        var samples=new ArrayList<Bucket>();
        for(int i=0;i<Math.min(frame.chart().series().size(),6);i++){
            Bucket match=null;
            if(i<frame.series().size()){
                var buckets=frame.series().get(i);int low=0,high=buckets.size();
                while(low<high){int mid=(low+high)>>>1;if(buckets.get(mid).end()<=tick)low=mid+1;else high=mid;}
                if(low<buckets.size()){var b=buckets.get(low);if(b.start()<=tick && b.count()>0)match=b;}
            }
            samples.add(match);
        }
        g.hoverX=x;return g.probe=new Probe(tick,java.util.Collections.unmodifiableList(samples));
    }
    private static String tickLabel(long tick,long span,boolean showDay){
        long minutes=Math.floorMod(tick,24000)*1440/24000;
        String time=String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);
        if(span<420)time+=String.format(Locale.ROOT,":%02d",Math.floorMod(tick,24000)*86400/24000%60);
        if(!showDay && span<96000)return time;
        String day=Component.translatable("mainframe.station.axis_day",tick/24000+1).getString();
        return span>=96000?day:day+" "+time;
    }
    private static void grid(Geometry g,ChartFrame frame,int divisions){
        int horizontal=Math.clamp((g.plotRight-g.plotLeft)/65,2,6);
        var font=Minecraft.getInstance().font;int lastLabelEnd=-3;long labelledDay=-1;
        for(int i=0;i<=horizontal;i++){
            int x=g.plotLeft+(g.plotRight-g.plotLeft)*i/horizontal;
            g.rect(x,g.plotTop,1,g.plotBottom-g.plotTop+1,0xff26383b);
            long tick=frame.from()+Math.round((frame.to()-frame.from())*(double)i/horizontal);
            long day=tick/24000;
            String label=tickLabel(tick,frame.to()-frame.from(),day!=labelledDay);int width=font.width(label);
            int labelX=Math.clamp(x-width/2,0,Math.max(0,g.width-width));
            if(labelX>lastLabelEnd+2){g.text(label,labelX,g.plotBottom+3,0xff91a7a7);lastLabelEnd=labelX+width;labelledDay=day;}
        }
        for(int i=0;i<=divisions;i++){
            int y=g.plotBottom-(g.plotBottom-g.plotTop)*i/divisions;
            g.rect(g.plotLeft,y,g.plotRight-g.plotLeft+1,1,0xff304246);
        }
    }
    private static String tickValue(StarterRule.Input input,long value,int space){
        String full=input.format(value);var font=Minecraft.getInstance().font;
        if(font.width(full)<=space)return full;
        double scaled=value/(double)input.sampleDivisor();
        String[] suffix={"","k","M","G","T","P","E"};int unit=0;
        while(Math.abs(scaled)>=1000 && unit<suffix.length-1){scaled/=1000;unit++;}
        String reduced=String.format(Locale.ROOT,"%.2f",scaled).replaceAll("\\.?0+$","")+suffix[unit]+(input.percentage()?"%":"");
        if(font.width(reduced)>space)reduced=Math.round(scaled)+suffix[unit]+(input.percentage()?"%":"");
        return reduced;
    }
    private static void line(Geometry p,int x0,int y0,int x1,int y1,int colour){
        int dx=x1-x0,dy=Math.abs(y1-y0),rise=Integer.signum(y1-y0);
        if(dx==0){p.rect(x0,Math.min(y0,y1),1,dy+1,colour);return;}
        if(dy==0){p.rect(x0,y0,dx+1,1,colour);return;}
        boolean shallow=dx>=dy;
        int major=shallow?dx:dy,minor=shallow?dy:dx,first=0;
        for(int i=0;i<=minor;i++){
            int last=i==minor?major:Math.ceilDiv((2*i+1)*major,2*minor)-1;
            if(shallow)p.rect(x0+first,y0+rise*i,last-first+1,1,colour);
            else p.rect(x0+i,y0+rise*(rise>0?first:last),1,last-first+1,colour);
            first=last+1;
        }
    }
    private static int bucketBoundary(long tick,long from,long span,int width){
        return (int)Math.ceilDiv((tick-from)*width,span);
    }
    private static void fillArea(Geometry p,int x0,int y0,int x1,int y1,int zero,int colour){
        if(x0>=x1)return;
        int run=x0,y=y0;
        for(int x=x0+1;x<x1;x++){
            int next=y0+(int)Math.round((y1-y0)*(double)(x-x0)/(x1-x0));
            if(next==y)continue;
            p.rect(run,Math.min(zero,y),x-run,Math.abs(zero-y)+1,colour);
            run=x;y=next;
        }
        p.rect(run,Math.min(zero,y),x1-run,Math.abs(zero-y)+1,colour);
    }
    private static boolean joins(Bucket a,Bucket b){
        return a!=null && b!=null && a.count()>0 && b.count()>0 && !a.gap() && !b.gap() && a.end()==b.start();
    }
    private static int rangeColour(int colour){
        // Use a muted version of the series colour over the plot background.
        return 0xff000000 | ((colour&0xfefefe)+(0xff182a2c&0xfefefe))/2;
    }
    private static void build(Geometry p,ChartFrame frame,int w,int h,boolean axes){
        int x=0,y=p.annotated?11:0;
        var chart=frame.chart();int pad=axes?Math.min(50,w/6):0;
        int left=x+pad,right=x+w-1-pad,bottom=h-1-(p.annotated?12:0);int width=Math.max(1,right-left),height=Math.max(1,bottom-y);
        p.plotLeft=left;p.plotRight=right;p.plotTop=y;p.plotBottom=bottom;
        p.rect(left,y,width+1,height+1,0xff182a2c);
        int divisions=Math.clamp(height/24,1,5);
        if(p.annotated)grid(p,frame,divisions);
        long[] low={Long.MAX_VALUE,Long.MAX_VALUE},high={Long.MIN_VALUE,Long.MIN_VALUE};
        Series[] labels=new Series[2];
        int[] seriesCount=new int[2];
        for(var line:chart.series())seriesCount[line.right()?1:0]++;
        int readySeries=Math.min(chart.series().size(),frame.series().size());
        for(int i=0;i<readySeries;i++){
            var series=chart.series().get(i);int a=series.right()?1:0;
            if(labels[a]==null || !labels[a].key().input().circuitTemperature())labels[a]=series;
        }
        // Whole-degree hardware and tenths-degree coolant series can share a Celsius axis.
        for(int i=0;i<readySeries;i++){
            var series=chart.series().get(i);int a=series.right()?1:0;
            var axis=labels[a].key().input();
            boolean scale=axis.circuitTemperature() && !series.key().input().circuitTemperature();
            for(var b:frame.series().get(i))if(b.count()>0){
                low[a]=Math.min(low[a],scale?axis.sampleUnits(b.min()):b.min());
                high[a]=Math.max(high[a],scale?axis.sampleUnits(b.max()):b.max());
            }
        }
        if(!chart.series().isEmpty() && high[0]<low[0] && high[1]<low[1]){
            boolean pending=readySeries<chart.series().size() || frame.series().stream().anyMatch(List::isEmpty);
            var key=frame.state()!=null?frame.state():pending?"chart_loading":"chart_no_readings";
            var message=net.minecraft.network.chat.Component.translatable("mainframe.station."+key).getString();
            p.text(Minecraft.getInstance().font.plainSubstrByWidth(message,Math.max(0,width-4)),left+2,y+2,0xffb9c9c7);
            return;
        }
        for(int a=0;a<2;a++)if(labels[a]!=null){
            var cfg=a==0?chart.left():chart.right();
            var axis=labels[a].key().input();
            if(!cfg.automatic()){low[a]=axis.sampleUnits(cfg.low());high[a]=axis.sampleUnits(cfg.high());}
            else if(labels[a].key().input().percentage() && high[a]>=low[a]){low[a]=Math.min(0,low[a]);high[a]=Math.max(10000,high[a]);}
            if(high[a]<low[a])continue;
            if(cfg.automatic() && chart.style()==PlotStyle.BAR){
                low[a]=Math.min(0,low[a]);high[a]=Math.max(0,high[a]);
            }
            int axisInk=seriesCount[a]>1?0xffb9c9c7:labels[a].color();
            if(axes){
                int labelX=a==0?x:right+3;var font=Minecraft.getInstance().font;
                var input=labels[a].key().input();
                if(p.annotated){
                    String unit=ControlRoomLibrary.units(labels[a].key());
                    p.text(unit,labelX,0,axisInk);
                    long previous=0;
                    for(int i=0;i<=divisions;i++){
                        long value=i==0?low[a]:i==divisions?high[a]:Math.round(low[a]+difference(high[a],low[a])*i/divisions);
                        if(i>0 && previous==value)continue;
                        previous=value;
                        String label=tickValue(input,value,pad-4);
                        int yy=high[a]==low[a]?y+height/2:bottom-height*i/divisions;
                        int tx=a==0?left-3-font.width(label):labelX;
                        p.text(label,tx,Math.clamp(yy-4,y,Math.max(y,bottom-8)),axisInk);
                    }
                }else{
                    p.text(font.plainSubstrByWidth(input.format(high[a]),pad-3),labelX,y,axisInk);
                    p.text(font.plainSubstrByWidth(input.format(low[a]),pad-3),labelX,bottom-8,axisInk);
                }
            }
            long threshold=cfg.threshold()==null?0:axis.sampleUnits(cfg.threshold());
            if(cfg.threshold()!=null && threshold>=low[a] && threshold<=high[a]){
                int yy=bottom-level(threshold,low[a],high[a],height);
                if(axes)p.text(Minecraft.getInstance().font.plainSubstrByWidth((cfg.label().isBlank()?"":cfg.label()+" ")+axis.format(threshold),width-6),left+3,Math.clamp(yy-9,y,Math.max(y,bottom-9)),axisInk);
                for(int xx=left;xx<right;xx+=6)p.rect(xx,yy,Math.min(3,right-xx),1,axisInk);
            }
        }
        long span=Math.max(1,frame.to()-frame.from());
        var barEdges=new java.util.BitSet();
        if(chart.style()==PlotStyle.BAR){
            // Use the same time subdivisions for all bars, even when loggers have different cadences.
            for(int i=0;i<readySeries;i++){
                for(var b:frame.series().get(i))if(b.count()>0){
                    barEdges.set(bucketBoundary(b.start(),frame.from(),span,width+1));
                    barEdges.set(bucketBoundary(b.end(),frame.from(),span,width+1));
                }
            }
        }
        for(int i=0;i<readySeries;i++){
            var s=chart.series().get(i);int a=s.right()?1:0;
            var axis=labels[a].key().input();
            boolean scale=axis.circuitTemperature() && !s.key().input().circuitTemperature();
            int lastX=-1,lastY=0;
            Bucket previous=null;
            var readings=frame.series().get(i);
            for(int index=0;index<readings.size();index++){
                var b=readings.get(index);
                if(b.count()==0){lastX=-1;previous=b;continue;}
                int xx=left+bucketBoundary(b.start(),frame.from(),span,width+1);
                int endX=left+bucketBoundary(b.end(),frame.from(),span,width+1);
                int sample=left+(int)(Math.clamp(b.sampleAt()-frame.from(),0,span-1)*(width+1)/span);
                sample=xx<endX?Math.clamp(sample,xx,endX-1):Math.min(right,xx);
                int max=bottom-level(scale?axis.sampleUnits(b.max()):b.max(),low[a],high[a],height);
                int min=bottom-level(scale?axis.sampleUnits(b.min()):b.min(),low[a],high[a],height);
                int mean=bottom-level(Math.round(b.mean()*(scale?axis.sampleDivisor():1)),low[a],high[a],height);
                int zero=bottom-level(0,low[a],high[a],height);
                if(chart.style()!=PlotStyle.BAR && s.showMinMax() && min>max)
                    p.rect(sample,max,1,min-max+1,rangeColour(s.color()));
                if(chart.style()==PlotStyle.BAR){
                    for(int start=xx-left;start<endX-left;){
                        int end=barEdges.nextSetBit(start+1);
                        int groupWidth=end-start;
                        if(groupWidth>Math.max(4,chart.series().size()))groupWidth--;
                        int barLeft=left+start+groupWidth*i/chart.series().size();
                        int barRight=left+start+groupWidth*(i+1)/chart.series().size();
                        if(barLeft<barRight){
                            p.rect(barLeft,Math.min(zero,mean),barRight-barLeft,Math.abs(zero-mean)+1,s.color());
                            if(s.showMinMax() && min>max)p.rect((barLeft+barRight-1)/2,max,1,min-max+1,s.color());
                            if(axes)p.columns.add(new Column(barLeft,barRight,max,min,i,index));
                        }
                        start=end;
                    }
                }else if(chart.style()==PlotStyle.AREA){
                    int fill=(s.color()&0xffffff)|0x55000000;
                    boolean connected=joins(previous,b);
                    Bucket next=index+1<readings.size()?readings.get(index+1):null;
                    if(connected){
                        fillArea(p,lastX,lastY,sample,mean,zero,fill);
                        line(p,lastX,lastY,sample,mean,s.color());
                    }else{
                        fillArea(p,xx,mean,sample,mean,zero,fill);
                        if(xx<=sample)line(p,xx,mean,sample,mean,s.color());
                    }
                    if(!joins(b,next)){
                        fillArea(p,sample,mean,endX,mean,zero,fill);
                        if(sample<endX)line(p,sample,mean,endX-1,mean,s.color());
                    }
                }else{
                    if(!b.gap() && lastX>=0)line(p,lastX,lastY,sample,mean,s.color());
                    p.rect(sample,mean,1,1,s.color());
                }
                if(axes && chart.style()!=PlotStyle.BAR && xx<endX)p.columns.add(new Column(xx,endX,mean,mean,i,index));
                previous=b;lastX=b.gap()?-1:sample;lastY=mean;
            }
        }
    }
}
