package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.sprocketgames.mainframe.client.DiagnosticIcon;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis.Severity;

/** Transient feedback belongs to the desktop, independently of its open windows. */
final class DesktopNotifications {
    enum Type { INFORMATION, WARNING, ERROR }
    private static final int MAX_VISIBLE=4, RECENT_LIMIT=16;
    private static final long DURATION=4000, SLIDE=180, DEDUPLICATE=1500;
    private record Notice(StationScreenBase.App app,Type type,String heading,String message){}
    private static final class Entry {
        final Notice notice;
        final long started;
        long ends;
        int x,y,width,height,measuredWidth;
        boolean visible;
        List<FormattedCharSequence> message=List.of(),heading=List.of();
        Entry(Notice notice,long started,long ends){
            this.notice=notice;this.started=started;this.ends=ends;
        }
        void measure(Font font,int width){
            if(measuredWidth==width)return;
            measuredWidth=width;
            message=font.split(Component.literal(notice.message),width-18);
            heading=font.split(Component.literal(notice.heading),width-51);
            height=28+Math.min(4,message.size())*(font.lineHeight+2);
        }
    }
    private final ArrayList<Entry> entries=new ArrayList<>(MAX_VISIBLE);
    private final LinkedHashMap<Notice,Long> recent=new LinkedHashMap<>();
    void post(StationScreenBase.App app,Type type,String heading,String message,long now){
        post(app,type,heading,message,now,DURATION);
    }
    void post(StationScreenBase.App app,Type type,String heading,String message,long now,long duration){
        var notice=new Notice(app,type,heading,message);
        if(recent.getOrDefault(notice,Long.MIN_VALUE)>now-DEDUPLICATE ||
                entries.stream().anyMatch(entry->entry.notice.equals(notice) && entry.ends>now))return;
        recent.remove(notice);
        recent.put(notice,now);
        if(recent.size()>RECENT_LIMIT)recent.pollFirstEntry();
        if(entries.size()==MAX_VISIBLE)entries.removeFirst();
        entries.add(new Entry(notice,now,now+Math.max(SLIDE,duration)));
    }
    void paint(StationScreenBase.Paint p,Font font,DesktopPalette theme,int screenWidth,int taskbarY,
               int mouseX,int mouseY,long now,boolean animate){
        for(int i=entries.size()-1;i>=0;i--)if(now>=entries.get(i).ends+(animate?SLIDE:0))entries.remove(i);
        if(entries.isEmpty() || screenWidth<100)return;
        int bottom=taskbarY-6;
        int width=Math.min(202,screenWidth-12);
        p.layer();
        p.clip(0,0,screenWidth,taskbarY);
        for(int i=entries.size()-1;i>=0;i--){
            var entry=entries.get(i);
            entry.measure(font,width);
            entry.visible=bottom-entry.height>=4 && (animate || now<entry.ends);
            if(!entry.visible)continue;
            double motion=animate?Math.clamp(Math.max((entry.started+SLIDE-now)/(double)SLIDE,(now-entry.ends)/(double)SLIDE),0,1):0;
            double eased=now<entry.ends?1-StationScreenBase.easeOut(1-motion):StationScreenBase.easeOut(motion);
            entry.width=width;entry.x=screenWidth-width-6+(int)Math.round(eased*(width+8));
            entry.y=bottom-entry.height;
            bottom=entry.y-5;
            int x=entry.x,y=entry.y;
            var severity=switch(entry.notice.type){
                case INFORMATION -> Severity.NORMAL;
                case WARNING -> Severity.WARNING;
                case ERROR -> Severity.ERROR;
            };
            int accent=severity.colourOr(theme.accent);
            p.rect(x+2,y+2,width,entry.height,0x55000000);
            p.rect(x,y,width,entry.height,theme.accent);
            p.rect(x+1,y+1,width-2,entry.height-2,DesktopPalette.PANEL);
            p.rect(x+1,y+1,2,entry.height-2,accent);
            if(entry.notice.app!=null)p.icon(entry.notice.app,x+9,y+7,11);
            else if(severity==Severity.NORMAL)p.text("i",x+12,y+9,accent);
            else DiagnosticIcon.paint(p,x+9,y+8,severity);
            if(!entry.heading.isEmpty())p.nodeText(entry.heading.getFirst(),x+26,y+9,DesktopPalette.TEXT);
            boolean hover=dismissBounds(entry,mouseX,mouseY);
            if(hover)p.rect(x+width-20,y+5,15,15,DesktopPalette.CONTROL);
            p.text("×",x+width-16,y+8,hover?DesktopPalette.TEXT:DesktopPalette.MUTED);
            int lineY=y+23;
            for(int j=0;j<Math.min(4,entry.message.size());j++){
                p.nodeText(entry.message.get(j),x+9,lineY,DesktopPalette.TEXT);
                lineY+=font.lineHeight+2;
            }
        }
        p.unclip();
    }
    private static boolean dismissBounds(Entry entry,double x,double y){
        return x>=entry.x+entry.width-20 && x<entry.x+entry.width-5 && y>=entry.y+5 && y<entry.y+20;
    }
    boolean click(double x,double y,int button,long now){
        for(var entry:entries){
            if(button==0 && entry.visible && now<entry.ends && dismissBounds(entry,x,y)){
                entry.ends=now;
                return true;
            }
        }
        return false;
    }
}
