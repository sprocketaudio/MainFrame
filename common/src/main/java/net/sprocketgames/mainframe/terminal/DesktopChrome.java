package net.sprocketgames.mainframe.terminal;

/** Shared native-pixel window and button surfaces. */
public final class DesktopChrome {
    public static final int TITLE_CONTROL_Y=4, TITLE_CONTROL_WIDTH=14, TITLE_CONTROL_HEIGHT=12;
    public static final int CLOSE_FROM_RIGHT=18, HELP_FROM_RIGHT=35;
    public interface Surface {void rect(int x,int y,int w,int h,int color);void sprite(String id,int x,int y,int w,int h);}
    private DesktopChrome(){}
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
        p.sprite(icon,x+(width-12)/2,y+(height-12)/2,12,12);
    }
}

