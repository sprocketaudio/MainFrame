package net.sprocketgames.mainframe.terminal;

/** Shared native-pixel window and button surfaces. */
public final class DesktopChrome {
    public static final int TITLE_CONTROL_Y=4, TITLE_CONTROL_WIDTH=14, TITLE_CONTROL_HEIGHT=12;
    public static final int CLOSE_FROM_RIGHT=18, HELP_FROM_RIGHT=35;
    public interface Surface {void rect(int x,int y,int w,int h,int color);void sprite(String id,int x,int y,int w,int h);}
    private DesktopChrome(){}
    public static int minutes(long time){return (int)((Math.floorMod(time,24000L)*60/1000+360)%1440);}
    public static String clock(int minutes){
        return String.format(java.util.Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);
    }
    public enum Sky {SUN,MOON,RAIN,THUNDER}
    public static Sky sky(int minutes,boolean raining,boolean thundering){
        if(thundering)return Sky.THUNDER;
        if(raining)return Sky.RAIN;
        return minutes<360 || minutes>=1080?Sky.MOON:Sky.SUN;
    }
    public static void weather(Surface p,int x,int y,Sky sky){
        if(sky==Sky.RAIN || sky==Sky.THUNDER){
            p.rect(x,y+2,12,4,0xffb7ccd1);p.rect(x+3,y,6,3,0xffb7ccd1);
            if(sky==Sky.THUNDER){p.rect(x+6,y+5,3,3,0xffffce62);p.rect(x+4,y+8,3,2,0xffffce62);}
            else {p.rect(x+2,y+7,1,3,0xff72bcee);p.rect(x+8,y+7,1,3,0xff72bcee);}
        }else if(sky==Sky.MOON){
            int moon=0xffcad8eb;
            p.rect(x+4,y-1,3,1,moon);
            p.rect(x+3,y,3,1,moon);
            p.rect(x+2,y+1,3,1,moon);
            p.rect(x+1,y+2,4,3,moon);
            p.rect(x+1,y+5,5,1,moon);
            p.rect(x+10,y+4,1,2,moon);
            p.rect(x+2,y+6,9,1,moon);
            p.rect(x+3,y+7,7,1,moon);
            p.rect(x+4,y+8,5,1,moon);
        }else{
            p.rect(x+3,y+1,6,6,0xffffcd67);p.rect(x+5,y-2,2,2,0xffffcd67);
            p.rect(x+5,y+8,2,2,0xffffcd67);p.rect(x,y+3,2,2,0xffffcd67);p.rect(x+10,y+3,2,2,0xffffcd67);
        }
    }
    public static void surface(Surface p,String type,int x,int y,int w,int h,int fill){p.rect(x,y,w,h,fill);p.sprite(type,x,y,w,h);}
    public static void window(Surface p,int x,int y,int width,int height,int panel,int title,int accent){
        surface(p,"frame",x,y,width,height,panel);
        p.rect(x+2,y+2,width-4,16,title);
        p.rect(x+2,y+18,width-4,1,accent);
    }
    public static void progress(Surface p,int x,int y,int width,int height,double fraction,int colour){
        p.rect(x,y,width,height,DesktopPalette.FIELD);
        int fill=(int)Math.round(Math.clamp(fraction,0,1)*width);
        if(fill>0)p.rect(x,y,fill,height,colour);
    }
    public static void iconButton(Surface p,String icon,int x,int y,int width,int height,boolean hot,boolean pressed,int normal,int hover){
        surface(p,hot && pressed?"inset":"raised",x,y,width,height,hot?hover:normal);
        icon(p,icon,x,y,width,height);
    }
    public static void icon(Surface p,String icon,int x,int y,int width,int height){
        if(icon.equals("rename")){
            int l=x+(width-8)/2,t=y+(height-8)/2,ink=0xffdceade;
            for(int i=0;i<5;i++)p.rect(l+5-i,t+1+i,2,1,ink);
            p.rect(l,t+7,8,1,ink);
            return;
        }
        p.sprite(icon,x+(width-12)/2,y+(height-12)/2,12,12);
    }
}

