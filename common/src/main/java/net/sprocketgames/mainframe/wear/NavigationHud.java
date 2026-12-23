package net.sprocketgames.mainframe.wear;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.cartography.MapClient;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.terminal.DesktopChrome;
import static net.sprocketgames.mainframe.wear.VisorClient.*;
import static net.sprocketgames.mainframe.wear.VisorArt.*;

final class NavigationHud {
    private static final String[] HEADINGS={"N","NE","E","SE","S","SW","W","NW"};
    private static final int[] bearings=new int[20];
    private static final String[] icons={"biome","dimension","light","clock","weather"};
    private static final String[] env=new String[icons.length];
    private static DesktopChrome.Sky sky;
    private static final String[] AXES={"X","Y","Z"};
    private static final String[] values=new String[3];
    private static String here="";
    private static int readingTick=-1;
    private static Object world;
    private static BlockPos last;
    private static double bearing(Vec3 v){return Math.atan2(v.x,-v.z);}
    private static double wrap(double a){return a-360*Math.floor((a+180)/360);}
    static void instruments(HudLayout layout,Minecraft mc){
        var view=layout.view;
        var g=view.paint();
        var p=mc.player;
        var at=p.blockPosition();
        if(world!=mc.level.dimension() || !at.equals(last) || readingTick!=p.tickCount){
            world=mc.level.dimension();readingTick=p.tickCount;last=at;
            here=StationPlatform.clientDimension(mc.level);
            values[0]=Integer.toString(at.getX());
            values[1]=Integer.toString(at.getY());
            values[2]=Integer.toString(at.getZ());
            env[0]=enabled("biome")?mc.level.getBiome(at).unwrapKey().map(key->{
                String id=NativeDisplay.biome(key);
                return Component.translatableWithFallback("biome."+id.replace(':','.').replace('/','.'),readable(id)).getString();
            }).orElse(null):null;
            env[1]=enabled("dimension")?VisorArt.dimension(here):null;
            env[2]=enabled("light")?tr("light")+"  "+mc.level.getMaxLocalRawBrightness(at):null;
            long time=NativeDisplay.time();
            int minutes=DesktopChrome.minutes(time);
            env[3]=enabled("time_day")?DesktopChrome.clock(minutes)+" · "+
                    Component.translatable("mainframe.station.day",Math.floorDiv(time,24000L)+1).getString():null;
            sky=DesktopChrome.sky(minutes,mc.level.isRaining(),mc.level.isThundering());
            env[4]=enabled("weather")?tr(switch(sky){
                case SUN,MOON->"weather.clear";
                case RAIN->"weather.rain";
                case THUNDER->"weather.thunder";
            }):null;
        }
        int cx=view.w()/2,half=layout.centre/2;
        double facing=Math.atan2(view.right().z,view.right().x);
        if(enabled("compass")){
            int y=layout.top;
            layout.centre(layout.centre,22,AQUA);
            int n=0;
            for(var note:VisorTrail.points(mc)){
                double angle=bearing(BlockPos.of(note.pos()).getCenter().subtract(view.eye()));
                int x=(int)Math.round(wrap(Math.toDegrees(angle-facing))*1.25);
                if(Math.abs(x)>half-7)continue;
                boolean clash=false;
                for(int i=0;i<n;i++)if(Math.abs(x-bearings[i])<12){clash=true;break;}
                if(clash)continue;
                bearings[n++]=x;
                VisorArt.icon(g,VisorClient.icon(note),cx+x-5,y+1,markerTint(note));
                if(n==bearings.length)break;
            }
            double yaw=Math.toDegrees(facing);
            for(int angle=0;angle<360;angle+=5){
                int dx=(int)Math.round(wrap(angle-yaw)*1.25);
                if(Math.abs(dx)>half-4)continue;
                int len=angle%45==0?5:angle%15==0?3:1;
                if(len==5 && Math.abs(dx)<half-8){
                    String heading=HEADINGS[angle/45];
                    int margin=(layout.textWidth(heading)+1)/2+7;
                    boolean clear=true;
                    for(int i=0;i<n;i++)if(Math.abs(dx-bearings[i])<margin){clear=false;break;}
                    if(clear)layout.centred(cx+dx,y+3,heading,angle%90==0?INK:QUIET);
                }
                g.box(cx+dx,y+17-len,1,len,len==5?AQUA:0xff7fa39f);
            }
            for(int i=0;i<4;i++)g.box(cx-i,y+16+i,2*i+1,1,AQUA);

        }
        if(target!=null && here.equals(dimension)){
            if(!MapClient.guiding() && at.distSqr(target)<=4){cancelNavigation();}
            else if(enabled("route_guidance") && (selection==null || visible(selection))){
                var vector=target.getCenter().subtract(p.position());
                int dy=target.getY()-at.getY();
                String distance=Math.round(MapClient.guiding()?MapClient.remaining():vector.length())+" m";
                boolean slope=Math.abs(dy)>2;
                int gap=33+layout.textWidth(distance)+(slope?13:0);
                String name=destination;
                int available=layout.centre-gap;
                float scale=Math.min(1f,(float)available/Math.max(1,layout.textWidth(name)));
                if(scale<.68f && MapClient.guiding()){
                    name=MapClient.compactGoal();
                    scale=Math.min(1f,(float)available/Math.max(1,layout.textWidth(name)));
                }else if(scale<.68f){
                    scale=.68f;
                    name=fit(name,(int)(available/scale));
                }
                int width=gap+Math.round(layout.textWidth(name)*scale),x=cx-width/2,y=layout.top;
                int tint=routeTint();
                layout.centre(width,22,tint);
                pointer(g,x+10,y+10,bearing(vector)-facing,tint);
                g.scaledShadow(x+21,y+11-Math.round(4*scale),name,INK,scale);
                int dx=x+width-5-layout.textWidth(distance);
                if(slope)VisorArt.icon(g,dy>0?"up":"down",dx-13,y+5,tint);
                g.shadow(dx,y+7,distance,tint);
            }
        }
        int lines=0,w=0;
        for(String s:env)if(s!=null){lines++;w=Math.max(w,layout.textWidth(s));}
        if(lines==0)return;
        w=Math.min(env[3]!=null || env[4]!=null?layout.width-12:layout.side,w+24);
        int y=layout.panel(false,w,5+13*lines,AQUA);
        if(y<0)return;
        for(int i=0;i<env.length;i++)if(env[i]!=null){
            if(i==4)DesktopChrome.weather(g,10,y+5,sky);
            else VisorArt.icon(g,icons[i],10,y+3,i==2?GOLD:AQUA);
            g.shadow(25,y+5,fit(env[i],w-23),INK);y+=13;
        }
    }
    static void coordinates(HudLayout layout,int mapWidth){
        if(!enabled("coordinates"))return;
        int width=mapWidth>0?mapWidth:76;
        int y=layout.panel(true,width,15,AQUA);
        if(y<0)return;
        int x=layout.width-6-width,cell=(width-4)/3;
        int widest=0;
        for(int i=0;i<3;i++)
            widest=Math.max(widest,layout.textWidth(AXES[i])+layout.textWidth(values[i]));
        float scale=Math.min(.8f,(cell-6f)/widest);
        if(scale<.55f){
            layout.g.compactCoordinates(x,y,width,values);
            return;
        }
        int top=y+Math.round((15-8*scale)/2);
        for(int i=0;i<3;i++){
            int axis=Math.round(layout.textWidth(AXES[i])*scale);
            int span=axis+2+Math.round(layout.textWidth(values[i])*scale);
            int left=x+width/2+(i-1)*cell-span/2;
            layout.g.scaledShadow(left,top,AXES[i],AQUA,scale);
            layout.g.scaledShadow(left+axis+2,top,values[i],INK,scale);
        }
    }

    // Half-scale four-pixel digits preserve every sign and digit at the world border.
    private static final int[] DIGITS={0x6999996,0x2622227,0x691248f,0xe11611e,0x1359f11,
            0xf88e11e,0x688e996,0xf112244,0x6996996,0x6997116};
    static void compactCoordinates(Paint g,int width,String[] numbers){
        // The three centres stay fixed as the player crosses digit and sign boundaries.
        for(int i=0;i<3;i++){
            int left=width+(i-1)*45-(7+numbers[i].length()*5)/2;
            digit(g,left,i==0?0x9996999:i==1?0x9996222:0xf11248f,AQUA);
            left+=7;
            for(int j=0;j<numbers[i].length();j++){
                char c=numbers[i].charAt(j);
                digit(g,left,c=='-'?0x000f000:DIGITS[c-'0'],INK);
                left+=5;
            }
        }
    }
    private static void digit(Paint g,int x,int mask,int tint){
        for(int row=0;row<7;row++){
            int bits=(mask>>((6-row)*4))&15;
            for(int i=0;i<4;i++)if((bits&(8>>i))!=0)g.box(x+i,11+row,1,1,tint);
        }
    }
    private static int markerTint(FieldNotes.Note note){
        return note.equals(selection) && enabled("route_guidance")?routeTint():colour(note);
    }

    static void pointer(Paint g,int cx,int cy,double angle,int tint){
        double s=Math.sin(angle),c=Math.cos(angle);
        for(int y=-6;y<=6;y++)for(int x=-6;x<=6;x++){
            double side=Math.abs(x*c+y*s),depth=y*c-x*s;
            // Flat pixel silhouette with a cut-out tail.
            if(side<=(depth+6)*.46 && depth<=1+side*.68)
                g.box(cx+x,cy+y,1,1,tint);
        }
    }

    static void markers(HudLayout layout,Minecraft mc){
        var points=VisorTrail.points(mc);
        for(int i=0;i<points.size();){
            int end=i+1;
            while(end<points.size() && points.get(end).pos()==points.get(i).pos())end++;
            int rows=end-i;
            for(;i<end;i++){
                var note=points.get(i);
                var pos=BlockPos.of(note.pos());
                layout.marker(pos.getCenter(),VisorClient.icon(note),
                        note.equals(selection) && enabled("route_guidance")?"":waypointName(note),markerTint(note),true,rows,end-i-1);
            }
        }
        if(target!=null && selection==null && enabled("route_guidance") && here.equals(dimension))
            layout.marker((MapClient.guiding()?MapClient.destinationBlock():target).getCenter(),"flag","",routeTint(),true);
    }
}
