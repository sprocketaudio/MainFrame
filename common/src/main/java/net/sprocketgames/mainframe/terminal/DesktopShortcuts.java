package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.sprocketgames.mainframe.terminal.StationScreenBase.App;
import net.sprocketgames.mainframe.terminal.StationScreenBase.Paint;

/** Stable column-major slots. Removing a shortcut leaves a hole until the next favourite. */
final class DesktopShortcuts {
    private final List<App> slots=new ArrayList<>();
    private final List<Link> links=new ArrayList<>();
    private DesktopPositions preferences;
    private int source=-1,destination=-1;
    private double startX,startY;
    private boolean dragging;
    private record Link(App app,int x,int y,int width,int height,List<String> lines){
        boolean hit(double mx,double my){return mx>=x && mx<x+width && my>=y && my<y+height;}
    }

    void load(DesktopPositions positions){
        preferences=positions;
        var allowed=new ArrayList<App>();
        for(var folder:DesktopStartMenu.Folder.values())allowed.addAll(folder.apps);
        allowed.add(App.HELP);
        String[] saved=positions.favourites().split(",",-1);
        for(int i=0;i<allowed.size();i++){
            App app=null;
            if(i<saved.length && !saved[i].isEmpty()){
                try{app=App.valueOf(saved[i]);}catch(IllegalArgumentException ignored){}
            }
            slots.add(allowed.contains(app) && !slots.contains(app)?app:null);
        }
    }
    boolean contains(App app){return slots.contains(app);}
    void toggle(App app){
        int slot=slots.indexOf(app);
        if(slot>=0)slots.set(slot,null);
        else if(slots.contains(null))slots.set(slots.indexOf(null),app);
        save();
        links.clear();
    }
    private void save(){
        preferences.favourites(String.join(",",slots.stream().map(a->a==null?"":a.name()).toList()));
    }

    void layout(int width,int height,Font font,Function<App,String> label,App restricted,boolean hardwareAccess){
        source=destination=-1;dragging=false;
        links.clear();
        int columns=Math.max(1,(width-8)/78);
        int rows=Math.max(1,(height-8)/58);
        int needed=(slots.size()+columns-1)/columns;
        rows=Math.max(rows,Math.min(needed,Math.max(1,(height-8)/48)));
        int w=Math.min(88,(width-8)/columns),h=Math.min(58,(height-8)/rows);
        for(int i=0;i<slots.size();i++){
            var app=slots.get(i);
            if(app==null || app==App.HARDWARE_ACCESS && !hardwareAccess || restricted!=null && restricted!=app)continue;
            int index=restricted==null?i:0;
            String name=label.apply(app);
            var lines=font.width(name)<=w-4?List.of(name):Arrays.asList(name.split(" ",2));
            links.add(new Link(app,6+index/rows*w,5+index%rows*h,w-2,h-2,lines));
        }
    }

    App at(double x,double y){
        for(var link:links)if(link.hit(x,y))return link.app;
        return null;
    }
    boolean press(double x,double y){
        App app=at(x,y);
        source=-1;
        for(int i=0;i<links.size();i++)if(links.get(i).app==app){
            source=destination=i;
            startX=x;startY=y;dragging=false;
            return true;
        }
        return false;
    }
    boolean captured(){return source>=0;}
    void move(double x,double y,boolean clear){
        if(!dragging && Math.hypot(x-startX,y-startY)<4)return;
        dragging=true;
        destination=-1;
        if(clear)for(int i=0;i<links.size();i++)if(links.get(i).hit(x,y)){destination=i;break;}
    }
    private Link preview(int i){
        if(!dragging || destination<0)return links.get(i);
        if(i==destination)return links.get(source);
        if(source<=i && i<destination)return links.get(i+1);
        if(destination<i && i<=source)return links.get(i-1);
        return links.get(i);
    }
    App release(double x,double y,boolean clear){
        move(x,y,clear);
        App open=null;
        if(!dragging && clear && links.get(source).hit(x,y))open=links.get(source).app;
        if(dragging && destination>=0 && destination!=source){
            // Reorder occupied cells only, preserving holes left by removed favourites.
            for(int i=0,index=0;i<slots.size();i++)if(slots.get(i)!=null)slots.set(i,preview(index++).app);
            save();
        }
        source=destination=-1;dragging=false;
        return open;
    }
    void paint(Paint p,Font font,int mx,int my,boolean interactive){
        for(int i=0;i<links.size();i++){
            var link=links.get(i);
            var content=preview(i);
            int centre=link.x+link.width/2;
            if(dragging && i==destination){
                p.rect(link.x,link.y,link.width,link.height,0x526fd9cf);
                p.rect(link.x,link.y,link.width,1,0xff8bcbbb);
            }else if(interactive && link.hit(mx,my))p.rect(link.x,link.y,link.width,link.height,0x286fd9cf);
            int y=link.y+(link.height-45)/2;
            p.icon(content.app,centre-12,y,24);
            y+=27;
            for(String line:content.lines){
                p.text(line,centre-font.width(line)/2,y,DesktopPalette.TEXT);
                y+=10;
            }
        }
    }
}
