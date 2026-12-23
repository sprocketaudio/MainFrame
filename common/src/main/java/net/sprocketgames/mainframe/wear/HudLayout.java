package net.sprocketgames.mainframe.wear;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import static net.sprocketgames.mainframe.wear.VisorArt.*;
import static net.sprocketgames.mainframe.wear.VisorClient.*;

/** Reserve instruments first, then admit projected labels in priority order. */
final class HudLayout {
    final Overlay.Projection view;
    final Paint g;
    final int width,height,bottom,side,centre;
    private final int[] occupied=new int[4*96];
    private int count;
    int left=6,right=6,top=6;

    HudLayout(Overlay.Projection view){
        this.view=view;g=view.paint();width=view.w();height=view.h();
        bottom=height-48;
        centre=Math.min(194,Math.max(130,width-188))&~1;
        side=Math.min(172,(width-centre)/2-11);
        reserve(width/2-8,height/2-8,16,16);
        reserve(width/2-100,height-58,200,58);
    }
    void reserve(int x,int y,int w,int h){
        if(count>=occupied.length)return;
        occupied[count++]=x-2;occupied[count++]=y-2;occupied[count++]=x+w+2;occupied[count++]=y+h+2;
    }
    boolean clear(int x,int y,int w,int h){
        if(x<4 || y<4 || x+w>width-4 || y+h>height-5 || count==occupied.length)return false;
        for(int i=0;i<count;i+=4)
            if(x<occupied[i+2] && y<occupied[i+3] && x+w>occupied[i] && y+h>occupied[i+1])return false;
        return true;
    }
    void centre(int w,int h,int tint){
        int x=(width-w)/2;
        plate(g,x,top,w,h,tint);reserve(x,top,w,h);top+=h+3;
    }
    int textWidth(String value){return Minecraft.getInstance().font.width(value);}
    void centred(int x,int y,String text,int colour){g.shadow(x-textWidth(text)/2,y,text,colour);}
    int panel(boolean east,int w,int h,int tint){
        int y=east?right:left,x=east?width-w-6:6;
        if(w>side)y=Math.max(y,top);
        if(y+h>bottom)return -1;
        plate(g,x,y,w,h,tint);reserve(x,y,w,h);
        if(east)right=y+h+4;else left=y+h+4;
        return y;
    }
    int materialWidth(){return Math.min(184,width/2-10);}
    void startMaterials(){
        // Leave the map and coordinates in place even when both readouts are active.
        right=Math.max(right,Math.min(height*7/20,bottom-136));
    }
    int yAfter(boolean east,int w){return Math.max(east?right:left,w>side?top:6);}
    void notice(String symbol,String value,int tint){
        int w=Math.min(width-14,textWidth(value)+26),x=(width-w)/2;
        for(int y=height-78;y>height/2+10;y-=19){
            if(!clear(x,y,w,17))continue;
            reserve(x,y,w,17);plate(g,x,y,w,17,tint);
            VisorArt.icon(g,symbol,x+4,y+3,tint);g.shadow(x+19,y+5,fit(value,w-23),INK);
            break;
        }
    }
    void brackets(int x,int y,int rx,int ry,int color){
        int n=Math.clamp(rx/2,3,8);
        for(int i=0;i<4;i++){
            int sx=(i&1)==0?1:-1,sy=(i&2)==0?1:-1;
            int a=x-rx*sx,b=y-ry*sy;
            g.box(a-(sx<0?n-1:0)-1,b-1,n+2,3,0x97081115);
            g.box(a-1,b-(sy<0?n-1:0)-1,3,n+2,0x97081115);
            g.box(a-(sx<0?n-1:0),b,n,1,color);g.box(a,b-(sy<0?n-1:0),1,n,color);
        }
    }
    void marker(Vec3 pos,String glyph,String title,int tint,boolean elevation){
        marker(pos,glyph,title,tint,elevation,1,0);
    }
    void marker(Vec3 pos,String glyph,String title,int tint,boolean elevation,int rows,int row){
        Vec3 d=pos.subtract(view.eye());
        double z=d.dot(view.front());
        if(z<.1)return;
        int x=view.x(d,z),y=view.y(d,z);
        if(x<0 || x>width || y<0 || y>height)return;
        boolean above=d.y>3,below=d.y< -3;
        if(elevation && !title.isBlank()){
            String distance=Math.round(d.length())+" m";
            String name=fit(title,Math.min(width/3,108));
            int details=14+textWidth(distance)+(above || below?13:0);
            int w=Math.max(textWidth(name),details)+10,h=28;
            if(w>width-10)return;
            int a=Math.clamp(x-w/2,5,width-w-5);
            // Keep the plate above its anchor. Slide to the edge of an obstacle
            // instead of alternating between complete rows above and below it.
            int b=Math.min(y-h-11,height-60-h);
            int gap=Math.abs(x-width/2)-w/2-10;
            if(gap<32){
                double weight=1-Math.max(0,gap)/32.;
                int limit=height/2-10-h;
                if(b>limit)b-=(int)Math.ceil((b-limit)*weight);
            }
            int stackHeight=h+(rows-1)*32;
            int stackTop=Math.max(top+2,b-stackHeight+h);
            // On short displays a whole stack may only fit beside the crosshair.
            if(rows>1 && top+2+stackHeight>height/2-10 && Math.abs(x-width/2)<70){
                a=width/2+11;
                stackTop=Math.max(top+2,Math.min(y-11-stackHeight,height-60-stackHeight));
            }
            int preferred=stackTop+(rows-1-row)*32;
            for(int pass=0;pass<(rows==1?2:1);pass++){
                b=preferred;
                for(int i=0;i<count;i+=4){
                    if(a>=occupied[i+2] || a+w<=occupied[i] || b>=occupied[i+3] || b+h<=occupied[i+1])continue;
                    b=pass==0?occupied[i+1]-h-1:occupied[i+3]+1;
                    i=-4;
                }
                if(!clear(a,b,w,h))continue;
                reserve(a,b,w,h);
                plate(g,a,b,w,h,tint);
                centred(a+w/2,b+4,name,INK);
                int left=a+(w-details)/2;
                VisorArt.icon(g,glyph,left,b+15,tint);
                g.shadow(left+14,b+17,distance,tint);
                if(above || below)VisorArt.icon(g,above?"up":"down",left+details-11,b+15,tint);
                return;
            }
            return;
        }
        boolean visible=clear(x-7,y-7,15,15);
        if(visible){
            reserve(x-7,y-7,15,15);
            plate(g,x-7,y-7,15,15,tint);
            VisorArt.icon(g,glyph,x-5,y-5,tint);
        }
        if(title.isBlank())return;
        String dist=Math.round(d.length())+" m";
        String name=fit(title,Math.min(width/3,z>150?70:108));
        int w=textWidth(name)+textWidth(dist)+15+(visible?0:14);
        if(w>width-10)return;
        int a=Math.clamp(x-w/2,5,width-w-5);
        for(int i=0;i<6;i++){
            int b=y+((i&1)==0?-25:11)+(i%2==0?-19:19)*(i/2);
            if(i==4 || i==5){
                a=i==4?x-w-43:x+43;
                b=y-7;
            }
            if(!clear(a,b,w,15))continue;
            reserve(a,b,w,15);
            plate(g,a,b,w,15,tint);
            int start=a+5;
            if(!visible){VisorArt.icon(g,glyph,start-1,b+2,tint);start+=14;}
            g.shadow(start,b+4,name,INK);
            g.shadow(a+w-5-textWidth(dist),b+4,dist,tint);
            return;
        }
    }
}
