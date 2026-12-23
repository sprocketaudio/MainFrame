package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.terminal.StationScreenBase.App;
import net.sprocketgames.mainframe.terminal.StationScreenBase.Paint;

final class DesktopStartMenu {
    enum Folder {
        INDUSTRY(App.MANUFACTURING,App.ORDERS,App.MINING,App.CATALOGUE),
        AUTOMATION(App.DEVICES,App.PROGRAMS),
        MONITORING(App.MONITOR,App.ANALYTICS,App.DISPLAYS),
        APPLICATIONS(App.CARTOGRAPHY),
        SYSTEM(App.HARDWARE_ACCESS,App.HARDWARE,App.PROCESSES,App.SETTINGS);

        final List<App> apps;
        Folder(App... apps){this.apps=List.of(apps);}
        String label(){return Component.translatable("mainframe.station.menu."+name().toLowerCase(java.util.Locale.ROOT)).getString();}
    }
    private static final int ROW=18,PAD=3,GAP=2,SEPARATOR=5;
    private record Entry(Button button,String text,Folder folder,App app,Runnable action){}
    private record Panel(int x,int y,int w,int h,List<Entry> rows){
        boolean contains(double px,double py){return px>=x && px<x+w && py>=y && py<y+h;}
    }
    final DesktopShortcuts shortcuts=new DesktopShortcuts();
    private Panel root,child;
    private Folder folder,pending;
    private boolean hoverPending,leftward;
    private long hoverAt,childStarted;
    private int bottom;
    private double lastX=Double.NaN,lastY=Double.NaN;

    void reset(){folder=null;hoverPending=false;lastX=lastY=Double.NaN;}
    Folder folder(){return folder;}
    void select(Folder next,long now){
        hoverPending=false;
        if(next!=folder){folder=next;childStarted=now;}
    }
    static int childX(int parentX,int parentWidth,int childWidth,int screenWidth){
        int right=parentX+parentWidth+GAP;
        if(right+childWidth<=screenWidth-1)return right;
        return Math.max(1,parentX-childWidth-GAP);
    }
    void layout(int anchorX,int width,int bottom,Font font,App restricted,boolean hardwareAccess,Function<App,String> name,
                Consumer<Button> register,Consumer<Folder> choose,Consumer<App> launch){
        this.bottom=bottom;
        var folders=Folder.values();
        int rootWidth=restricted==null?108:Math.max(90,font.width(name.apply(restricted))+46);
        int longest=0;
        if(restricted==null)for(var group:folders){
            rootWidth=Math.max(rootWidth,font.width(group.label())+35);
            for(var app:group.apps)longest=Math.max(longest,font.width(name.apply(app)));
        }
        int childWidth=Math.max(106,longest+46);
        // Leave room for both panes even at very large GUI scales.
        if(restricted==null && rootWidth+childWidth+GAP+3>width){
            rootWidth=Math.min(rootWidth,Math.max(1,(width-GAP-3)/2));
            childWidth=Math.min(childWidth,Math.max(1,width-rootWidth-GAP-3));
        }
        int rootHeight=2*PAD+(restricted==null?(folders.length+1)*ROW+SEPARATOR:ROW);
        int y=bottom-rootHeight;
        var entries=new ArrayList<Entry>();
        int rootX=Math.clamp(anchorX,1,Math.max(1,width-rootWidth-1));
        if(restricted==null && rootX+rootWidth+GAP+childWidth>width-1 && rootX-childWidth-GAP<1)
            rootX=anchorX<width/2?1:width-rootWidth-1;
        int x=childX(rootX,rootWidth,childWidth,width);
        leftward=x<rootX;
        root=new Panel(rootX,y,rootWidth,rootHeight,entries);
        y+=PAD;
        if(restricted==null){
            for(var group:folders){
                add(root,y,group.label(),group,null,()->choose.accept(group),font,register);
                y+=ROW;
            }
            y+=SEPARATOR;
        }
        App direct=restricted==null?App.HELP:restricted;
        add(root,y,name.apply(direct),null,direct,()->launch.accept(direct),font,register);
        child=null;
        if(restricted!=null || folder==null)return;
        var apps=hardwareAccess?folder.apps:folder.apps.stream().filter(app->app!=App.HARDWARE_ACCESS).toList();
        int height=apps.size()*ROW+2*PAD;
        int top=Math.clamp(root.y+folder.ordinal()*ROW,0,Math.max(0,bottom-height));
        child=new Panel(x,top,childWidth,height,new ArrayList<>());
        y=top+PAD;
        for(var app:apps){
            add(child,y,name.apply(app),null,app,()->launch.accept(app),font,register);
            y+=ROW;
        }
    }
    private static void add(Panel panel,int y,String title,Folder group,App app,Runnable action,Font font,Consumer<Button> register){
        var b=Button.builder(Component.literal(title),unused->action.run())
                .bounds(panel.x+PAD,y,panel.w-2*PAD,ROW-1).build();
        int room=Math.max(1,b.getWidth()-(group==null?38:30));
        String text=font.width(title)<=room?title:font.plainSubstrByWidth(title,Math.max(0,room-font.width("…")))+"…";
        panel.rows.add(new Entry(b,text,group,app,action));register.accept(b);
    }
    private double childFraction(long now){
        double t=Math.clamp((now-childStarted)/125_000_000.0,0,1);
        return 1-(1-t)*(1-t);
    }
    private int slide(long now){return (leftward?1:-1)*(int)Math.round(5*(1-childFraction(now)));}
    private static int lift(double fraction){return (int)Math.round((1-fraction)*5);}
    private static Entry hit(Panel panel,double x,double y){
        for(var row:panel.rows)if(row.button.isMouseOver(x,y))return row;
        return null;
    }
    void hover(double x,double y,long now,double fraction){
        if(root==null || (x==lastX && y==lastY))return;
        lastX=x;lastY=y;
        double py=y-lift(fraction);
        if(child!=null && child.contains(x-slide(now),py)){hoverPending=false;return;}
        var row=root.contains(x,py)?hit(root,x,py):null;
        if(row==null || row.folder==folder){hoverPending=false;return;}
        if(!hoverPending || pending!=row.folder){hoverAt=now+120_000_000L;pending=row.folder;hoverPending=true;}
    }
    boolean advance(long now){
        if(!hoverPending || now<hoverAt)return false;
        select(pending,now);return true;
    }
    private static boolean heart(Entry row,double x){
        return row.app!=null && x>=row.button.getX()+row.button.getWidth()-17;
    }
    String heartTip(double x,double y,long now,double fraction){
        if(root==null || fraction<=0)return null;
        double py=y-lift(fraction);
        boolean sub=child!=null && child.contains(x-slide(now),py);
        double px=sub?x-slide(now):x;
        var row=hit(sub?child:root,px,py);
        if(row==null || !heart(row,px))return null;
        return Component.translatable(shortcuts.contains(row.app)?"mainframe.station.menu.remove":"mainframe.station.menu.add").getString();
    }
    boolean click(double x,double y,int button,long now,double fraction,boolean active){
        if(root==null || y>=bottom)return false;
        double py=y-lift(fraction);
        boolean sub=child!=null && child.contains(x-slide(now),py);
        if(!sub && !root.contains(x,py))return false;
        Entry row=sub?hit(child,x-slide(now),py):hit(root,x,py);
        if(active && button==0 && row!=null){
            if(heart(row,sub?x-slide(now):x))shortcuts.toggle(row.app);
            else row.action.run();
        }
        return true;
    }
    void paint(Paint p,int mx,int my,DesktopPalette theme,long now,double fraction,boolean active){
        if(root==null || fraction<=0)return;
        int dy=lift(fraction);
        p.clip(0,0,Math.max(root.x+root.w,child==null?0:child.x+child.w+5),bottom);
        draw(p,root,0,dy,mx,my,theme,fraction,active);
        if(child!=null)draw(p,child,slide(now),dy,mx,my,theme,fraction*childFraction(now),active);
        p.unclip();
    }
    private void draw(Paint p,Panel panel,int dx,int dy,int mx,int my,DesktopPalette theme,double opacity,boolean active){
        int x=panel.x+dx,y=panel.y+dy;
        p.rect(x,y,panel.w,panel.h,DesktopPalette.PANEL);
        p.sprite("frame",x,y,panel.w,panel.h);
        for(var entry:panel.rows){
            var b=entry.button;
            int bx=b.getX()+dx,by=b.getY()+dy;
            boolean selected=entry.folder!=null && folder==entry.folder;
            boolean hover=active && b.isMouseOver(mx-dx,my-dy);
            p.rect(bx,by,b.getWidth(),b.getHeight(),hover || selected || b.isFocused()?theme.title:DesktopPalette.CONTROL);
            if(entry.folder!=null){
                p.sprite("folder",bx+4,by+3,12,12);
                p.text(leftward?"‹":"›",bx+b.getWidth()-10,by+4,DesktopPalette.TEXT);
            }else{
                p.icon(entry.app,bx+4,by+3,12);
                int hx=bx+b.getWidth()-17;
                if(hover && heart(entry,mx-dx))p.rect(hx,by,17,b.getHeight(),0x33ffffff);
                p.sprite(shortcuts.contains(entry.app)?"heart_full":"heart",hx+4,by+4,9,8);
            }
            p.text(entry.text,bx+20,by+4,DesktopPalette.TEXT);
            if(entry.app==App.HELP && panel.rows.size()>1)p.rect(bx,by-3,b.getWidth(),1,0xff526568);
        }
        if(opacity<1)p.rect(x,y,panel.w,panel.h,((int)((1-opacity)*245)<<24)|(theme.background&0xffffff));
    }
}
