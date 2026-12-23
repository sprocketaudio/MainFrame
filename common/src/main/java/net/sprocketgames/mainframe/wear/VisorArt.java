package net.sprocketgames.mainframe.wear;

import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import static java.util.Map.entry;

public final class VisorArt {
    private VisorArt(){}
    static final int INK=0xfff1faf9, QUIET=0xffb2cecc, GRAPHITE=0xd6101c21, DARK=0xff07151a,
            AQUA=0xff86edd6, SKY=0xff79c6ff, DANGER=0xffff786f, SAFE=0xff8fe89a, GOLD=0xffffc675, VIOLET=0xffd4abff;
    // Nine pixel masks, with a one pixel transparent gutter on each side.
    private static final Map<String,int[]> ART=Map.ofEntries(
        entry("home",new int[]{16,56,124,254,511,198,238,238,238}),
        entry("pickaxe",new int[]{120,252,14,31,59,113,224,192,128}),
        entry("mountain",new int[]{0,32,112,112,170,175,283,511,511}),
        entry("diamond",new int[]{124,170,273,511,170,170,68,40,16}),
        entry("skull",new int[]{124,254,511,313,313,495,254,84,84}),
        entry("warning",new int[]{16,56,108,108,238,238,511,495,511}),
        entry("flag",new int[]{256,484,508,508,284,256,256,256,448}),
        entry("portal",new int[]{254,130,186,170,170,170,186,130,254}),
        entry("plus",new int[]{0,16,16,16,254,16,16,16,0}),
        entry("trash",new int[]{56,511,130,170,170,170,170,130,254}),
        entry("open",new int[]{0,96,48,24,12,24,48,96,0}),
        entry("settings",new int[]{0,96,511,96,0,12,511,12,0}),
        entry("biome",new int[]{16,56,124,56,124,254,511,16,56}),
        entry("dimension",new int[]{16,124,387,124,273,124,273,124,16}),
        entry("clock",new int[]{124,130,273,273,285,257,257,130,124}),
        entry("light",new int[]{16,130,56,124,381,124,56,130,16}),
        entry("chip",new int[]{84,254,215,158,413,158,215,254,84}),
        entry("heart",new int[]{0,198,495,511,511,254,124,56,16}),
        entry("leaf",new int[]{7,63,126,246,238,222,188,112,128}),
        entry("paw",new int[]{68,238,238,273,313,381,254,254,198}),
        entry("impact",new int[]{56,146,257,16,313,16,257,146,56}),
        entry("ore",new int[]{4,14,110,254,254,125,254,124,56}),
        entry("order",new int[]{56,238,130,190,130,190,130,162,254}),
        entry("up",new int[]{0,16,56,108,198,16,56,108,198}),
        entry("down",new int[]{198,108,56,16,198,108,56,16,0}),
        entry("map",new int[]{1,99,413,329,329,329,371,396,256}),
        entry("crate",new int[]{0,511,257,511,273,257,257,511,0}),
        entry("target",new int[]{124,198,387,273,313,273,387,198,124}),
        entry("heading",new int[]{16,16,56,56,124,124,238,198,130})
    );
    public static int mask(String id,int y){return ART.getOrDefault(id,ART.get("flag"))[y];}
    public static void icon(DesktopChrome.Surface g,String id,int x,int y,int colour){
        for(int row=0;row<9;row++){
            int bits=mask(id,row);
            while(bits!=0){
                int skip=Integer.numberOfTrailingZeros(bits),length=Integer.numberOfTrailingZeros(~(bits>>skip));
                g.rect(x+10-skip-length,y+1+row,length,1,colour);
                bits&=~(((1<<length)-1)<<skip);
            }
        }
    }
    public static String readable(String id){
        String path=id.substring(id.indexOf(':')+1).replace('_',' ').replace('/',' ');
        var name=new StringBuilder(path.length());
        boolean upper=true;
        for(int i=0;i<path.length();i++){
            char c=path.charAt(i);
            name.append(upper?Character.toUpperCase(c):c);
            upper=c==' ';
        }
        return name.toString();
    }
    public static String dimension(String id){
        String fallback=switch(id){
            case "minecraft:the_nether"->"Nether";
            case "minecraft:the_end"->"The End";
            default->readable(id);
        };
        return Component.translatableWithFallback("dimension."+id.replace(':','.').replace('/','.'),fallback).getString();
    }
    static String fit(String s,int w){
        var f=Minecraft.getInstance().font;
        return f.width(s)<=w?s:f.plainSubstrByWidth(s,Math.max(0,w-f.width("...")))+"...";
    }
    static void plate(DesktopChrome.Surface g,int x,int y,int w,int h,int accent){
        if(w<6 || h<6)return;
        g.rect(x+1,y,w-2,h,GRAPHITE);
        g.rect(x,y+1,1,h-2,0xdf456568);
        g.rect(x+w-1,y+1,1,h-2,0xdf456568);
        g.rect(x+1,y,w-2,1,0xb14d7577);
        g.rect(x+1,y+h-1,w-2,1,0xba446368);
        g.rect(x+1,y,5,1,accent);
        g.rect(x,y+1,1,3,accent);
        g.rect(x+w-6,y+h-1,5,1,accent);
    }
    static void bar(DesktopChrome.Surface g,int x,int y,int width,double fraction,int colour){
        g.rect(x,y,width,3,0xff33494e);
        int fill=Math.clamp((int)Math.round(fraction*width),0,width);
        if(fill>0)g.rect(x,y,fill,3,colour);
    }
    // Rasterise a shaded dart into horizontal runs so rotation does not depend on font support.
    public static void arrow(DesktopChrome.Surface g,int cx,int cy,double angle,int size,int colour){
        double s=Math.sin(angle),c=Math.cos(angle);
        int shade=(colour&0xff000000)|((colour&0xfcfcfc)>>>2)*3;
        for(int y=-size;y<=size;y++){
            int last=0,start=-size;
            for(int x=-size;x<=size+1;x++){
                double side=x*c+y*s,depth=-x*s+y*c,ax=Math.abs(side);
                double edge=Math.min((depth+size*.82)*.43-ax,size*.33+ax*.60-depth);
                int pixel=x>size || edge< -1?0:edge<0?DARK:side<-.65?colour:side<.55?INK:shade;
                if(pixel!=last){
                    if(last!=0)g.rect(cx+start,cy+y,x-start,1,last);
                    start=x;last=pixel;
                }
            }
        }
    }
}
