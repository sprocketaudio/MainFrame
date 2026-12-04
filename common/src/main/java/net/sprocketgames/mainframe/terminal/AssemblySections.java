package net.sprocketgames.mainframe.terminal;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.sprocketgames.mainframe.client.DiagnosticIcon;
import net.sprocketgames.mainframe.client.ScreenFrame;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis.Severity;

/** Shared disclosure behaviour and header for desktop hardware and direct BIOS inspection. */
public final class AssemblySections {
    private final Set<String> expanded=new HashSet<>();
    public boolean open(String key){return expanded.contains(key);}
    public void toggle(String key){if(!expanded.remove(key))expanded.add(key);}
    public void retain(String prefix,Set<String> installed){expanded.removeIf(key->key.startsWith(prefix) && !installed.contains(key));}
    public record Header(String key,String name,String summary,String status,int statusColor,Severity severity) {
        int height(){return summary.isEmpty()?18:26;}
        private int iconWidth(){return severity==Severity.NORMAL?0:DiagnosticIcon.WIDTH+4;}
        private String fittedStatus(Font font,int width){return fit(font,status,width/2-iconWidth()-9);}
        private int nameWidth(Font font,int width){
            return width-24-iconWidth()-font.width(fittedStatus(font,width));
        }
        boolean clipsName(Font font,int width){return font.width(name)>nameWidth(font,width);}
    }
    public void paint(DesktopTable.Surface p,Font font,Header header,int x,int y,int width,int background,int accent){
        int height=header.height(), textY=y+(header.summary.isEmpty()?5:3);
        p.rect(x,y,width,height,background);
        if(open(header.key))p.rect(x,y+height-1,width,1,ScreenFrame.LINE);
        p.sprite(open(header.key)?"table_open":"table_closed",x+3,textY+1,8,8);
        p.text(fit(font,header.name,header.nameWidth(font,width)),x+15,textY,ScreenFrame.TEXT);
        String status=header.fittedStatus(font,width);
        int right=x+width-5-font.width(status);
        DiagnosticIcon.paint(p,right-header.iconWidth(),textY-1,header.severity);
        p.text(status,right,textY,header.statusColor==0?accent:header.statusColor);
        if(!header.summary.isEmpty())p.text(fit(font,header.summary,width-21),x+15,y+14,ScreenFrame.MUTED);
    }
    private static String fit(Font font,String text,int width){
        if(font.width(text)<=width)return text;
        return width<font.width("…")?"":font.plainSubstrByWidth(text,width-font.width("…"))+"…";
    }
}
