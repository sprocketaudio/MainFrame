package net.sprocketgames.mainframe.cartography;

import java.util.*;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.sprocketgames.mainframe.wear.VisorArt;
import static net.sprocketgames.mainframe.cartography.Atlas.*;

/** Orthographic rasteriser with a depth and picking buffer. Runs on recorded data only. */
final class Viewport {
    final int w,h;
    final int[] pixels;
    final Spot[] picks;
    final float[] depth;
    private LongOpenHashSet occupied=new LongOpenHashSet();
    int cut=4096;
    boolean surface=true;
    double yaw=.62, pitch=.64, scale=8;
    Point centre=new Point(0,0,0);
    double shiftX,shiftY;
    // Move the projected scene by the mouse delta. Keep the sub-block remainder
    // even when the viewing angle makes the ground plane nearly edge-on.
    void pan(double dx,double dy){
        shiftX+=dx;
        shiftY+=dy;
        double sin=Math.sin(yaw),cos=Math.cos(yaw),tilt=Math.sin(pitch);
        double across=shiftX/scale,along=Math.abs(tilt)<.05?0:shiftY/(scale*tilt);
        int x=(int)Math.round(across*cos+along*sin);
        int z=(int)Math.round(along*cos-across*sin);
        centre=centre.plus(-x,0,-z);
        shiftX-=scale*(x*cos-z*sin);
        shiftY-=scale*(x*sin+z*cos)*tilt;
    }
    void zoom(double x,double y,double wheel){
        double old=scale;
        scale=Math.clamp(scale*Math.pow(1.16,wheel),2,36);
        double change=1-scale/old;
        pan((x-w*.5-shiftX)*change,(y-h*.5-shiftY)*change);
    }
    double heading;
    Plan plan=Plan.EMPTY;
    int trailTint,routeTint;
    record Style(String icon,int colour,String name,boolean visible){}
    Map<Point,Style> styles=Map.of();
    private double c,s,up,front;
    Viewport(int width,int height){
        w=width;h=height;
        pixels=new int[w*h];picks=new Spot[w*h];depth=new float[w*h];
    }
    Spot pick(int x,int y){return x<0 || y<0 || x>=w || y>=h?null:picks[y*w+x];}
    private record Vertex(double x,double y,double z){}
    private Vertex project(Point p){
        return project(p,0,0);
    }
    private Vertex project(Point p,double sx,double sz){
        double x=p.x()-centre.x()+sx,y=p.y()-centre.y(),z=p.z()-centre.z()+sz;
        double along=s*x+c*z;
        return new Vertex(w*.5+shiftX+scale*(x*c-z*s),h*.5+shiftY+scale*(along*up-y*front),along*front+y*up);
    }
    static int shade(int color,double amount){
        int r=(int)((color>>16&255)*amount),g=(int)((color>>8&255)*amount),b=(int)((color&255)*amount);
        return 0xff000000|Math.min(255,r)<<16|Math.min(255,g)<<8|Math.min(255,b);
    }
    // Use a padded key so that
    // neighbour offsets remain valid across region boundaries and negative axes.
    private static final long X=1,Z=1L<<21,Y=1L<<42;
    private static long key(Point p){return X*p.x()+Z*p.z()+Y*p.y();}

    // The chart publishes immutable scene snapshots. Only a new snapshot or slice
    // can change the exposed faces. Camera motion can reuse this surface list.
    // Grow across measured neighbours only. Vertical offsets allow the visible
    // surface to step up a hillside without adding any missing blocks.
    private static final long[] LINKS={X,-X,Z,-Z,Y,-Y,X+Y,X-Y,-X+Y,-X-Y,Z+Y,Z-Y,-Z+Y,-Z-Y};
    private final LongOpenHashSet connected=new LongOpenHashSet();
    private long[] queue=new long[0];
    private void connect(){
        connected.clear();
        if(queue.length<occupied.size())queue=new long[occupied.size()];
        int size=0;
        for(var spot:prepared)if(spot.type()==SURFACE && occupied.contains(key(spot.p())) && connected.add(key(spot.p())))
            queue[size++]=key(spot.p());
        for(var foot:footsteps){
            long p=key(foot.p());
            for(int down=0;down<=36;down++,p-=Y){
                if(!occupied.contains(p))continue;
                if(connected.add(p))queue[size++]=p;
                break;
            }
        }
        // A panned or sliced view can exclude every recorded footstep.
        if(size==0 && !occupied.isEmpty()){
            long seed=0;
            int best=Integer.MAX_VALUE;
            for(var spot:prepared){
                if(!spot.terrain() || !occupied.contains(key(spot.p())))continue;
                int distance=spot.p().distance(centre);
                if(distance<best){best=distance;seed=key(spot.p());}
            }
            connected.add(seed);queue[size++]=seed;
        }
        for(int i=0;i<size && size<occupied.size();i++)for(long offset:LINKS){
            long next=queue[i]+offset;
            if(occupied.contains(next) && connected.add(next))queue[size++]=next;
        }
    }
    private Collection<Spot> prepared;
    private int preparedCeiling;
    // One packed mask, colour and signed shade adjustment per exposed cell.
    private static final class Faces {
        Spot[] cells=new Spot[0];
        long[] style=new long[0];
        int count;
        void reset(int size){
            Arrays.fill(cells,0,count,null);
            count=0;
            if(size>cells.length){
                cells=new Spot[size];
                style=new long[size];
            }
        }
        void add(Spot spot,int mask,int colour,int tone){
            cells[count]=spot;
            style[count++]=((long)tone<<40)|((long)colour&0xffffffffL)<<8|mask;
        }
    }
    private Faces surfaces=new Faces();
    private List<Spot> markers=new ArrayList<>(),footsteps=new ArrayList<>();
    // Picking uses only the completed frame. Move its geometry to the idle
    // buffer before dispatch so that a new page only needs one preparation.
    void takeGeometry(Viewport previous){
        prepared=previous.prepared;preparedCeiling=previous.preparedCeiling;
        previous.prepared=null;
        var blocks=occupied;occupied=previous.occupied;previous.occupied=blocks;
        var faces=surfaces;surfaces=previous.surfaces;previous.surfaces=faces;
        var pins=markers;markers=previous.markers;previous.markers=pins;
        var feet=footsteps;footsteps=previous.footsteps;previous.footsteps=feet;
    }
    private void prepare(Collection<Spot> spots,int ceiling){
        if(prepared==spots && preparedCeiling==ceiling)return;
        surfaces.reset(spots.size());markers.clear();footsteps.clear();occupied.clear();
        boolean surfaceOnly=true;
        for(var spot:spots){
            if(spot.terrain() && spot.p().y()<=ceiling){
                occupied.add(key(spot.p()));
                if(spot.type()!=SURFACE)surfaceOnly=false;
            }
            else if(spot.type()==FOOT)footsteps.add(spot);
            else if(spot.type()==ORE || spot.type()==MARK)markers.add(spot);
        }
        prepared=spots;
        if(!surfaceOnly)connect();
        for(var spot:spots){
            if(!spot.terrain() || spot.p().y()>ceiling || (!surfaceOnly && !connected.contains(key(spot.p()))))continue;
            long p=key(spot.p());
            int mask=(occupied.contains(p+X)?1:0)|(occupied.contains(p-X)?2:0)
                    |(occupied.contains(p+Z)?4:0)|(occupied.contains(p-Z)?8:0)
                    |(occupied.contains(p+Y)?16:0)|(occupied.contains(p-Y)?32:0);
            if(mask!=63){
                int occlusion=0;
                if((mask&16)==0){
                    if(occupied.contains(p+Y+X))occlusion++;
                    if(occupied.contains(p+Y-X))occlusion++;
                    if(occupied.contains(p+Y+Z))occlusion++;
                    if(occupied.contains(p+Y-Z))occlusion++;
                }
                int tone=variation(spot.p())+((spot.label().hashCode()>>>4)&7)-4-occlusion*7;
                surfaces.add(spot,mask,terrainColour(spot.rgb()),tone);
            }
        }
        preparedCeiling=ceiling;
    }

    static int terrainColour(int rgb){
        int r=rgb>>16&255,g=rgb>>8&255,b=rgb&255;
        int grey=(r*3+g*6+b)/10;
        int amount=g>r && g>b?35:b>r && b>g?32:17;
        r+=(grey-r)*amount/100;
        g+=(grey-g)*amount/100;
        b+=(grey-b)*amount/100;
        return r<<16|g<<8|b;
    }
    private static int variation(Point p){
        int hash=p.x()*73428767 ^ p.y()*912931 ^ p.z()*19349663;
        hash=(hash^(hash>>>16))*0x45d9f3b;
        return (hash>>>28)-8;
    }

    // Each edge sees either an adjacent raised voxel, a level neighbour or open space.
    private int edgeLight(long p,long normal,long offset,boolean upper){
        if(occupied.contains(p+normal+offset))return -1;
        return upper && !occupied.contains(p+offset)?1:0;
    }
    private void face(Spot spot,Vertex o,Vertex a,Vertex b,int rgb,long normal,long axisA,long axisB,boolean sparse){
        double determinant=a.x*b.y-a.y*b.x;
        if(Math.abs(determinant)<.01)return;
        long p=key(spot.p());
        boolean upper=normal==Y;
        int left=edgeLight(p,normal,-axisA,upper),right=edgeLight(p,normal,axisA,upper);
        int low=edgeLight(p,normal,-axisB,upper),high=edgeLight(p,normal,axisB,upper);
        double lip=Math.min(.14,.85/scale);
        double dx=(Math.abs(a.x)+Math.abs(b.x))*.5,dy=(Math.abs(a.y)+Math.abs(b.y))*.5;
        int x0=Math.max(0,(int)(o.x-dx)),x1=Math.min(w-1,(int)(o.x+dx));
        int y0=Math.max(0,(int)(o.y-dy)),y1=Math.min(h-1,(int)(o.y+dy));
        for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){
            double px=x+.5-o.x,py=y+.5-o.y;
            double u=(px*b.y-py*b.x)/determinant,v=(py*a.x-px*a.y)/determinant;
            if(Math.abs(u)>.5001 || Math.abs(v)>.5001)continue;
            int i=y*w+x;
            float distance=(float)(o.z+u*a.z+v*b.z);
            if(distance>depth[i]){
                int sideA=u<0?left:right,sideB=v<0?low:high;
                double du=.5-Math.abs(u),dv=.5-Math.abs(v);
                double light=1;
                if(sideA<0)light-=Math.max(0,.22-du*.68);
                if(sideB<0)light-=Math.max(0,.22-dv*.68);
                if((sideA>0 && du<lip) || (sideB>0 && dv<lip))light+=.15;
                if(!upper && normal!=-Y)light+=v*.12;
                // Break the silhouette of isolated samples into faint steps in face space.
                if(sparse && scale>=6 && ((int)((u+.5)*6)+(int)((v+.5)*6))%2==0)light-=.09;
                depth[i]=distance;pixels[i]=light==1?rgb:shade(rgb,light);picks[i]=spot;
            }
        }
    }
    private static Vertex offset(Vertex o,Vertex a){
        double k=a.z<0?-.5:.5;
        return new Vertex(o.x+a.x*k,o.y+a.y*k,o.z+a.z*k);
    }
    void pin(Point p,int rgb,int r,Spot spot){
        Vertex v=project(p);
        for(int y=-r;y<=r;y++)for(int x=-r;x<=r;x++){
            int u=(int)v.x+x,t=(int)v.y+y;
            if(u>=0 && u<w && t>=0 && t<h && Math.abs(x)+Math.abs(y)<=r){
                pixels[t*w+u]=0xff000000|rgb;
                if(spot!=null)picks[t*w+u]=spot;
            }
        }
    }
    private void pixel(int x,int y,int rgb,Spot hit){
        if(x<0 || x>=w || y<0 || y>=h)return;
        int i=y*w+x;
        pixels[i]=0xff000000|rgb;
        if(hit!=null)picks[i]=hit;
    }
    private void badge(Point p,String icon,int tint,Spot hit,double angle){
        var o=project(p);
        int cx=(int)o.x,cy=(int)o.y;
        if(cx< -7 || cy< -7 || cx>=w+7 || cy>=h+7)return;
        double cos=Math.cos(angle),sin=Math.sin(angle);
        boolean player=icon.equals("heading") && hit==null;
        int radius=player?9:7;
        double size=player?1.4:1;
        for(int y=-radius;y<=radius;y++)for(int x=-radius;x<=radius;x++){
            int d=x*x+y*y;
            if(d>radius*radius)continue;
            int col=d>=radius*radius-radius?0x0b181e:d>=(radius-1)*(radius-1)-4?shade(tint,.7):0x0e2227;
            int u=4+(int)Math.round((cos*x+sin*y)/size),v=4+(int)Math.round((cos*y-sin*x)/size);
            if(u>=0 && u<=8 && v>=0 && v<=8 && (VisorArt.mask(icon,v)&(1<<(8-u)))!=0)col=tint;
            pixel(cx+x,cy+y,col,hit);
        }
    }
    void select(Point point,int tint){
        var o=project(point);
        int x=(int)o.x,y=(int)o.y;
        for(int sx=-1;sx<=1;sx+=2)for(int sy=-1;sy<=1;sy+=2){
            for(int r=8;r<=10;r++)for(int i=4;i<=10;i++){
                int col=r==9 && i>4 && i<10?tint:0x101a21;
                pixel(x+r*sx,y+i*sy,col,null);
                pixel(x+i*sx,y+r*sy,col,null);
            }
        }
    }
    private void route(List<Point> path,int radius,int tint){
        Vertex last=null;
        for(int k=0;k<path.size();k++){
            Point point=path.get(k);
            if(point.y()>cut){last=null;continue;}
            Vertex next=project(point,plan.offset(k,true),plan.offset(k,false));
            if(last==null)last=next;
            if(Math.max(next.x,last.x)<-radius || Math.min(next.x,last.x)>=w+radius
                    || Math.max(next.y,last.y)<-radius || Math.min(next.y,last.y)>=h+radius){
                last=next;
                continue;
            }
            double dx=next.x-last.x,dy=next.y-last.y;
            // Flight guidance can span the entire chart in one segment.
            int n=Math.clamp((int)Math.ceil(Math.max(Math.abs(dx),Math.abs(dy))),1,Math.max(72,w+h));
            for(int i=0;i<=n;i++){
                int x=(int)(last.x+dx*i/n),y=(int)(last.y+dy*i/n);
                for(int a=-radius;a<=radius;a++)for(int b=-radius;b<=radius;b++)
                    pixel(x+a,y+b,tint,null);
            }
            last=next;
        }
    }
    void render(Collection<Spot> spots,Point player,List<Point> route,int overlay){
        c=Math.cos(yaw);s=Math.sin(yaw);up=Math.sin(pitch);front=Math.cos(pitch);
        Arrays.fill(pixels,0xff142226);Arrays.fill(picks,null);Arrays.fill(depth,Float.NEGATIVE_INFINITY);
        int spacing=Math.max(16,(int)(scale*8));
        for(int y=0;y<h;y++){
            int start=y*w;
            if((y-h/2)%spacing==0)Arrays.fill(pixels,start,start+w,0xff1b3236);
            else for(int x=(w/2)%spacing;x<w;x+=spacing)pixels[start+x]=0xff1b3236;
        }
        var a=new Vertex(c*scale,s*up*scale,s*front);
        var b=new Vertex(-s*scale,c*up*scale,c*front);
        var d=new Vertex(0,-front*scale,up);
        int ceiling=surface?cut:Math.min(cut,centre.y()+2);
        prepare(spots,ceiling);
        long nx=a.z<0?-X:X,nz=b.z<0?-Z:Z,ny=d.z<0?-Y:Y;
        int fx=nx==X?1:2,fz=nz==Z?4:8,fy=ny==Y?16:32;
        for(int index=0;index<surfaces.count;index++){
            long style=surfaces.style[index];
            int mask=(int)style&63;
            if((mask&(fx|fy|fz))==(fx|fy|fz))continue;
            var spot=surfaces.cells[index];
            var o=project(spot.p());
            if(o.x< -scale || o.x>w+scale || o.y< -scale || o.y>h+scale)continue;
            int adjacent=Integer.bitCount(mask);
            boolean changed=overlay==2 && !spot.previous().isBlank();
            boolean equipment=overlay==3 && spot.label().startsWith("mainframe:");
            int color=changed?0xf9ac61:equipment?0x5dfbd6:(int)(style>>>8);
            double light=Math.clamp(.94+o.z*.004+(spot.p().y()-centre.y())*.009,.62,1.03);
            boolean sparse=adjacent<2 && !changed && !equipment;
            if(!changed && !equipment){
                light+=(style>>40)*.004;
                if(sparse)light*=adjacent==0?.66:.82;
            }
            if((mask&fy)==0)face(spot,offset(o,d),a,b,shade(color,light),ny,X,Z,sparse);
            if((mask&fx)==0)face(spot,offset(o,a),b,d,shade(color,.59*light),nx,Z,Y,sparse);
            if((mask&fz)==0)face(spot,offset(o,b),a,d,shade(color,.78*light),nz,X,Y,sparse);
        }
        if(overlay==1){
            int radius=scale<5?1:scale<12?2:3;
            for(var spot:footsteps)if(spot.p().y()<=cut)pin(spot.p(),shade(trailTint,.29),radius,spot);
            for(var spot:footsteps)if(spot.p().y()<=cut){
                pin(spot.p(),trailTint,radius-1,spot);
                pin(spot.p(),shade(trailTint,1.3),0,spot);
            }
        }
        route(route,2,shade(routeTint,.26));
        route(route,1,shade(routeTint,.7));
        route(route,0,shade(routeTint,1.15));
        for(var spot:markers){
            if(spot.p().y()>cut)continue;
            if(spot.type()==ORE && overlay==4)badge(spot.p(),"ore",spot.rgb(),spot,0);
            if(spot.type()==MARK){
                var style=styles.get(spot.p());
                if(style==null)badge(spot.p(),"flag",spot.rgb(),spot,0);
                else if(style.visible)badge(spot.p(),style.icon,style.colour,spot,0);
            }
        }
        if(player!=null){
            double dx=-Math.sin(heading),dz=Math.cos(heading);
            badge(player,"heading",0x84ffe3,null,Math.atan2(dx*c-dz*s,-(s*dx+c*dz)*up));
        }
    }
}
