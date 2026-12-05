package net.sprocketgames.mainframe.terminal;

import java.util.LinkedHashSet;
import java.util.UUID;
import net.sprocketgames.mainframe.terminal.StationScreenBase.Bounds;

/** A player inventory anchored to one interactive slot. */
final class InventoryFlyover {
    static final int CELL=18;
    final UUID machine;
    final String job;
    final boolean input;
    final int tableIndex;
    final LinkedHashSet<Integer> gesture=new LinkedHashSet<>();
    int button, buffer;
    boolean shift, opening;

    InventoryFlyover(UUID machine,String job,int buffer,int tableIndex){
        this.machine=machine;
        this.job=job;
        this.input=(buffer&1)==0;
        this.tableIndex=tableIndex;
    }

    record Layout(Bounds panel,Bounds close,int columns){
        Bounds slot(int inventoryIndex){
            boolean hotbar=inventoryIndex<9;
            int cell=hotbar?inventoryIndex:inventoryIndex-9;
            int top=panel.y()+18+(hotbar?Math.ceilDiv(27,columns)*CELL+3:0);
            return new Bounds(panel.x()+4+(cell%columns)*CELL,top+(cell/columns)*CELL,CELL,CELL);
        }
        int target(double x,double y){
            for(int i=0;i<36;i++)if(slot(i).contains(x,y))return i+1;
            return -1;
        }
        void paintBody(StationScreenBase.Paint p,DesktopPalette theme,String title){
            int x=panel.x(),y=panel.y(),w=panel.w(),h=panel.h();
            p.rect(x,y,w,h,DesktopPalette.PANEL);
            p.sprite("frame",x,y,w,h);
            p.rect(x+2,y+2,w-4,13,theme.title);
            p.rect(x+2,y+15,w-4,1,theme.accent);
            p.text(title,x+5,y+5,DesktopPalette.TEXT);
        }
        void paint(StationScreenBase.Paint p,DesktopPalette theme,String title,boolean hoverClose){
            paintBody(p,theme,title);
            p.rect(close.x(),close.y(),close.w(),close.h(),hoverClose?theme.title:DesktopPalette.CONTROL);
            p.sprite("raised",close.x(),close.y(),close.w(),close.h());
            p.text("×",close.x()+4,close.y()+2,DesktopPalette.TEXT);
        }
    }

    static Layout place(Bounds anchor,int screenWidth,int screenHeight){
        int columns=9;
        int w=columns*CELL+8,h=4*CELL+25;
        int spaceLeft=anchor.x()-3,spaceRight=screenWidth-anchor.x()-anchor.w()-3;
        int spaceAbove=anchor.y()-3,spaceBelow=screenHeight-anchor.y()-anchor.h()-3;
        if(Math.max(spaceLeft,spaceRight)<w && Math.max(spaceAbove,spaceBelow)<h){
            columns=6;
            w=columns*CELL+8;
            h=(Math.ceilDiv(27,columns)+Math.ceilDiv(9,columns))*CELL+25;
        }
        int x=Math.clamp(anchor.x()+(anchor.w()-w)/2,0,Math.max(0,screenWidth-w));
        int y=Math.clamp(anchor.y()+(anchor.h()-h)/2,0,Math.max(0,screenHeight-h));
        if(spaceRight>=w)x=anchor.x()+anchor.w()+3;
        else if(spaceLeft>=w)x=spaceLeft-w;
        else if(spaceBelow>=h)y=anchor.y()+anchor.h()+3;
        else y=spaceAbove-h;
        return new Layout(new Bounds(x,y,w,h),new Bounds(x+w-16,y+2,13,12),columns);
    }
}
