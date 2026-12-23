package net.sprocketgames.mainframe.wear;

import net.sprocketgames.mainframe.cartography.MapClient;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.terminal.StationPlatform;

import static net.sprocketgames.mainframe.wear.VisorClient.*;

/** Client-only footsteps. Cartography and the visor's saved waypoints have independent lifetimes. */
public final class VisorTrail {
    private VisorTrail(){}
    private static final int LENGTH=256, WAYPOINT_LIMIT=32;
    private static Object level;
    private static Vec3 previous,resume;
    private static boolean paused;
    private static double travelled;
    private static int next;
    private static final List<Step> steps=new ArrayList<>(LENGTH);
    private static Step[] snapshot={};

    // Anchor and metre belong to the recorded path. Extents describe the tread under the cluster.
    record Step(Vec3 point,int metre,Vec3 back,double start,double end,List<Section> link,boolean bright){}
    // A horizontal run follows back. A riser has an outward normal and signed vertical length.
    record Section(Vec3 origin,Vec3 normal,double length){}
    private static final double ANCHOR_HEIGHT=.115, LIFT=.032;

    private static List<Step> guidance=List.of();
    private static int firstRouteStep=-1;
    private static BlockPos goal;

    private static void updateRoute(Minecraft mc){
        if(!hud("navigation") || !enabled("route_guidance") || device.battery()<=0 || !MapClient.guiding() || MapClient.flightRoute()){
            guidance=List.of();
            goal=null;
            return;
        }
        int first=MapClient.routeIndex();
        BlockPos end=MapClient.destinationBlock();
        if(first==firstRouteStep && end.equals(goal) && mc.player.tickCount%20!=0)return;
        firstRouteStep=first;
        goal=end;
        var links=new ArrayList<Step>();
        Vec3 start=null;
        for(int i=first;i<=first+32;i++){
            BlockPos pos=MapClient.routePoint(i);
            if(pos==null || !mc.level.hasChunkAt(pos))break;
            Vec3 at=surface(mc,Vec3.atBottomCenterOf(pos).add(MapClient.routeOffset(i,true),0,MapClient.routeOffset(i,false)));
            if(start!=null){
                Vec3 axis=new Vec3(at.x-start.x,0,at.z-start.z).normalize();
                links.add(new Step(start,i-1,axis,0,0,trace(mc,start,at,1.42),
                        mc.level.getMaxLocalRawBrightness(pos)>=11));
            }
            start=at;
        }
        guidance=List.copyOf(links);
    }

    static void clear(){
        goal=null;
        guidance=List.of();
        level=null;
        previous=resume=null;
        paused=false;
        travelled=next=0;
        steps.clear();
        snapshot=new Step[0];
        displayed=List.of();
        source=null;
        settings=null;
        selected=null;
    }

    static void tick(Minecraft mc){
        if(mc.level==null || mc.player==null || device==null
                || level!=null && level!=mc.level){
            if(previous!=null)clear();
            return;
        }
        updateRoute(mc);
        if(device.battery()<=0 || !device.running().contains("navigation") || !enabled("breadcrumbs")){
            paused=previous!=null;
            return;
        }
        Vec3 feet=mc.player.position();
        if(paused){
            paused=false;
            if(previous.distanceToSqr(feet)>.01){
                // The next recorded metre starts here, irrespective of the distance walked while paused.
                previous=feet;
                resume=surface(mc,feet);
                return;
            }
        }
        if(level!=mc.level || previous==null || previous.distanceToSqr(feet)>9){
            clear();
            level=mc.level;
            previous=feet;
            sample(mc,surface(mc,feet));
            return;
        }
        double distance=previous.distanceTo(feet);
        if(distance<.0001)return;
        // Integrate each tick's actual movement, including bends shorter than one metre.
        while(next<=travelled+distance){
            Vec3 at=previous.lerp(feet,(next-travelled)/distance);
            sample(mc,surface(mc,at));
        }
        travelled+=distance;
        previous=feet;
    }

    private static Vec3 surface(Minecraft mc,Vec3 feet){
        // Step-up motion can put an interpolated foot inside a stair or above a slab.
        if(mc.level.hasChunkAt(BlockPos.containing(feet))){
            var floor=mc.level.clip(new ClipContext(feet.add(0,.62,0),feet.add(0,-1.35,0),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
            if(floor.getType()==HitResult.Type.BLOCK)feet=floor.getLocation();
        }
        return feet.add(0,ANCHOR_HEIGHT,0);
    }

    private static void sample(Minecraft mc,Vec3 at){
        Vec3 back=null;
        if(resume!=null || !steps.isEmpty()){
            Vec3 delta=(resume!=null?resume:steps.getLast().point).subtract(at);
            if(delta.horizontalDistanceSqr()>.01)back=new Vec3(delta.x,0,delta.z).normalize();
            if(resume==null && next==1 && back!=null){
                Step first=steps.getFirst();
                steps.set(0,project(mc,first.point,first.metre,back));
            }
        }
        if(steps.size()==LENGTH)steps.removeFirst();
        Step fresh=project(mc,at,next++,back);
        // A crossing can share a light, but both paths still need their links.
        if(fresh.end-fresh.start>=.15){
            for(int i=0;i<steps.size();i++){
                Step old=steps.get(i);
                boolean sameLight=old.end-old.start>=.15 && old.point.distanceToSqr(at)<.56*.56;
                boolean repeated=i>0 && resume==null && !fresh.link.isEmpty() && !old.link.isEmpty()
                        && sameSpan(old.point,steps.get(i-1).point,at,steps.getLast().point);
                if(sameLight || repeated)
                    steps.set(i,new Step(old.point,old.metre,old.back,sameLight?0:old.start,
                            sameLight?0:old.end,repeated?List.of():old.link,old.bright));
            }
        }
        steps.add(fresh);
        resume=null;
        snapshot=steps.toArray(Step[]::new);
    }

    // Only suppress a retraced span if the new projection covers both ends.
    private static boolean sameSpan(Vec3 a,Vec3 b,Vec3 c,Vec3 d){
        return a.distanceToSqr(c)<.0025 && b.distanceToSqr(d)<.0025
                || a.distanceToSqr(d)<.0025 && b.distanceToSqr(c)<.0025;
    }

    // Cache the tread and any step faces when recording, never during rendering.
    private static Step project(Minecraft mc,Vec3 at,int metre,Vec3 back){
        if(back==null || !supports(mc,at))return new Step(at,metre,null,0,0,List.of(),false);
        double start=-extent(mc,at,back,-1),end=extent(mc,at,back,1);
        Step older=steps.isEmpty()?null:steps.getLast();
        var link=resume!=null?trace(mc,at,resume):older!=null && older.metre==metre-1
                ? trace(mc,at,older.point) : List.<Section>of();
        return new Step(at,metre,back,start,end,link,mc.level.getMaxLocalRawBrightness(BlockPos.containing(at))>=11);
    }

    private static List<Section> trace(Minecraft mc,Vec3 at,Vec3 older){
        return trace(mc,at,older,1.01);
    }
    private static List<Section> trace(Minecraft mc,Vec3 at,Vec3 older,double limit){
        Vec3 from=at.add(0,-ANCHOR_HEIGHT,0),to=older.add(0,-ANCHOR_HEIGHT,0);
        double span=from.subtract(to).horizontalDistance();
        if(span<.1 || span>limit || Math.abs(to.y-from.y)>1.01)return List.of();
        // Short chords are normal on corners. Reject missing ground or obstructions
        // instead of using the straight-line distance as a proxy for continuity.
        double top=Math.max(from.y,to.y)+.125,bottom=Math.min(from.y,to.y)-.125;
        int samples=(int)Math.ceil(span*10);
        List<Section> parts=new ArrayList<>();
        Vec3 start=from,prev=from;
        for(int i=1;i<=samples;i++){
            Vec3 p=from.lerp(to,(double)i/samples);
            if(!mc.level.hasChunkAt(BlockPos.containing(p)))return List.of();
            var hit=mc.level.clip(new ClipContext(new Vec3(p.x,top,p.z),new Vec3(p.x,bottom,p.z),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
            if(hit.getType()!=HitResult.Type.BLOCK || hit.isInside())return List.of();
            Vec3 floor=hit.getLocation();
            double rise=floor.y-prev.y;
            if(Math.abs(rise)>.025){
                if(Math.abs(rise)>1.01 || rise*(to.y-from.y)<=0)return List.of();
                // Cast from the exposed side to locate the actual vertical face,
                // including the half-block inset on the upper half of a stair.
                Vec3 low=rise>0?prev:floor,high=rise>0?floor:prev;
                // Include a face that falls exactly on a sample boundary.
                Vec3 across=new Vec3(high.x-low.x,0,high.z-low.z).normalize().scale(.001);
                var face=mc.level.clip(new ClipContext(low.add(0,Math.abs(rise)*.5,0).subtract(across),
                        high.add(0,-Math.abs(rise)*.5,0).add(across),
                        ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
                if(face.getType()!=HitResult.Type.BLOCK || face.isInside() || face.getDirection().getStepY()!=0)
                    return List.of();
                Vec3 edge=new Vec3(face.getLocation().x,prev.y,face.getLocation().z);
                Vec3 normal=new Vec3(face.getDirection().getStepX(),0,face.getDirection().getStepZ());
                parts.add(new Section(start,Vec3.ZERO,start.distanceTo(edge)));
                parts.add(new Section(edge,normal,rise));
                start=edge.add(0,rise,0);
            }
            prev=floor;
        }
        if(Math.abs(prev.y-to.y)>.025)return List.of();
        parts.add(new Section(start,Vec3.ZERO,start.distanceTo(to)));
        return List.copyOf(parts);
    }
    private static double extent(Minecraft mc,Vec3 at,Vec3 back,int sign){
        for(int i=3;i>0;i--){
            double length=i*.10;
            if(supports(mc,at.add(back.scale(length*sign))))return length;
        }
        return 0;
    }
    private static boolean supports(Minecraft mc,Vec3 at){
        if(!mc.level.hasChunkAt(BlockPos.containing(at)))return false;
        var floor=mc.level.clip(new ClipContext(at.add(0,.5,0),at.add(0,-.19,0),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
        return floor.getType()==HitResult.Type.BLOCK && Math.abs(floor.getLocation().y-at.y+ANCHOR_HEIGHT)<.025;
    }

    static Step[] visibleSteps(Minecraft mc){
        return level==mc.level && mc.player!=null && mc.screen==null && !mc.options.hideGui
                && hud("navigation") && enabled("breadcrumbs") && device.battery()>0 ? snapshot : null;
    }

    private static List<FieldNotes.Note> source,displayed=List.of();
    private static FieldNotes.Note selected;
    private static FieldNotes.View settings;
    private static BlockPos origin;
    private static String here;

    public interface WaypointStyle {
        void accept(BlockPos pos,String icon,int colour,String name,boolean visible);
    }

    /** Copy presentation to recorded map annotations on the client thread only. */
    public static void styles(String dimension,WaypointStyle style){
        for(var note:markers)if(note.type().equals("mark") && dimension.equals(note.dimension()))
            style.accept(BlockPos.of(note.pos()),icon(note),colour(note),waypointName(note),visible(note));
    }

    static List<FieldNotes.Note> points(Minecraft mc){
        var pos=mc.player.blockPosition();
        var dim=StationPlatform.clientDimension(mc.level);
        if(source!=markers || selected!=selection || device!=settings || !pos.equals(origin) || !dim.equals(here)){
            source=markers;
            selected=selection;
            settings=device;
            origin=pos;
            here=dim;
            displayed=markers.stream().filter(n->dim.equals(n.dimension()) && visible(n))
                    .sorted(Comparator.comparingDouble(n->n.equals(selection)?-1:pos.distSqr(BlockPos.of(n.pos()))))
                    .limit(WAYPOINT_LIMIT)
                    // Distance determines admission, never the stacking order.
                    .sorted(Comparator.comparingLong(FieldNotes.Note::pos)
                            .thenComparingLong(FieldNotes.Note::time)
                            .thenComparing(FieldNotes.Note::type)
                            .thenComparing(FieldNotes.Note::title)).toList();
        }
        return displayed;
    }

    // Capture the immutable waypoint list on the client thread before deferred geometry submission.
    record Scene(Step[] trail,List<FieldNotes.Note> markers,Vec3 player,int floor,int ceiling,double seconds,int trailColour,List<Step> route,int routeColour){
        void draw(Vec3 eye,Vertex out){
            for(var note:markers){
                Vec3 centre=BlockPos.of(note.pos()).getCenter();
                beacon(out,centre.subtract(eye),centre.distanceTo(player),floor-eye.y,ceiling-eye.y,colour(note),seconds);
            }
            if(trail!=null)render(trail,eye,seconds*4,trailColour,out);
            for(Step step:route){
                double fade=Math.clamp((32-step.point.distanceTo(eye))/8,0,1);
                if(fade>0)links(step,eye,seconds*4-step.metre,fade,step.bright?DAYLIGHT[routeColour]:INKS[routeColour],out,true);
            }
        }
    }

    static Scene scene(Minecraft mc,int floor){
        if(mc.player==null || mc.level==null || mc.screen!=null || mc.options.hideGui
                || !hud("navigation") || device.battery()<=0)return null;
        var path=visibleSteps(mc);
        var pins=points(mc);
        var route=enabled("route_guidance") && MapClient.guiding()?guidance:List.<Step>of();
        return (path==null || path.length==0) && pins.isEmpty() && route.isEmpty()?null:
                new Scene(path,pins,mc.player.position(),floor,floor+mc.level.getHeight(),
                        System.nanoTime()*1e-9,device.trailColour(),route,device.routeColour());
    }

    // Vertical camera-facing ribbons share the terrain depth test with the trail.
    // Keep the glow continuous and anchor each short bright segment to world height.
    static void beacon(Vertex out,Vec3 point,double distance,double low,double high,int tint,double seconds){
        double range=point.horizontalDistance();
        if(distance<=6 || range<.35)return;
        double fade=Math.min(1,(distance-6)/10);
        fade=fade*fade*(3-2*fade);
        double width=Math.clamp(range*.0058,.068,1.12);
        double x=-point.z/range*width,z=point.x/range*width;
        int centre=alpha(tint,.48*fade/(1+distance/240)),clear=tint&0xffffff;
        strip(out,point,x,z,low,high,-4.8,0,clear,centre);
        strip(out,point,x,z,low,high,0,4.8,centre,clear);
        int core=alpha(tint,.93*fade);
        strip(out,point,x,z,low,high,-.66,.66,core,core);

        // Large, overlapping squares stay legible against the sky.
        double pitch=width*8;
        int pale=blend(tint,0xffffff,.48);
        for(int i=0;low+(i+1)*pitch<high;i++){
            double y=low+(i+.5)*pitch;
            double t=Math.IEEEremainder(i-seconds*4.8,12);
            double pulse=Math.round(6*Math.max(0,1-Math.abs(t)/(t>0?1.4:3.7)))/6.;
            int k=i%6;
            double side=switch(k){case 0->-.85;case 2->.98;case 3->-.56;case 5->.52;default->0;};
            double r=switch(k){case 0,2->2.05;case 4->1.7;case 3->1.44;default->1.15;};
            int face=alpha(blend(tint,pale,pulse),fade*(.88+pulse*.12));
            strip(out,point,x,z,y-r*width,y+r*width,side-r,side+r,face,face);
            if(k==0 || k==2 || k==4){
                double a=side<0?1.32:-1.32;
                int echo=alpha(tint,fade*(.64+.26*pulse));
                strip(out,point,x,z,y+.5*width,y+3.26*width,a-1.38,a+1.38,echo,echo);
                int hot=alpha(pale,fade*(.72+.28*pulse));
                strip(out,point,x,z,y-.95*width,y+.95*width,-.95,.95,hot,hot);
            }
        }
    }

    private static void strip(Vertex out,Vec3 p,double x,double z,double bottom,double top,
                              double a,double b,int left,int right){
        float ax=(float)(p.x+a*x),az=(float)(p.z+a*z),bx=(float)(p.x+b*x),bz=(float)(p.z+b*z);
        out.add(ax,(float)bottom,az,left);
        out.add(ax,(float)top,az,left);
        out.add(bx,(float)top,bz,right);
        out.add(bx,(float)bottom,bz,right);
    }

    interface Vertex { void add(float x,float y,float z,int colour); }

    // The phase travels towards smaller metre indices across flat runs and risers.
    // Six metres of offset frames. Each row runs from the current step towards
    // its predecessor. The pulse follows recorded distance across pattern seams.
    private static final int[][] OFFSETS={
        {-5, 3, 6,-1,-6, 1, 5, 2},
        { 4,-2,-6, 1, 4, 7,-1,-5},
        {-1,-7, 3, 6, 1,-5,-2, 6},
        { 5, 2,-5,-8,-3, 4,-1,-6},
        {-4, 4, 7, 2,-6, 1, 7, 3},
        { 2,-5,-1, 5,-3,-7, 2, 6}
    };
    private static final int[] SIZES={78,48,66,35,54,74,40,59,44,70,56,36};

    record Ink(int core,int pixel,int frame,int glass,int peak){
        Ink daylight(){
            return new Ink(saturate(core),saturate(pixel),saturate(frame),saturate(glass),peak);
        }
        private static int saturate(int rgb){
            int r=rgb>>16&255,g=rgb>>8&255,b=rgb&255;
            int high=Math.max(r,Math.max(g,b));
            return Math.max(0,r-(high-r)/5)<<16 | Math.max(0,g-(high-g)/5)<<8 | Math.max(0,b-(high-b)/5);
        }
    }
    static final Ink[] INKS=new Ink[FieldNotes.COLOURS.length];
    private static final Ink[] DAYLIGHT=new Ink[INKS.length];
    static {
        INKS[0]=new Ink(0xb2e2dd,0x75bfc4,0x60b5c4,0x5798ac,0xc1fcf6);
        for(int i=1;i<INKS.length;i++){
            int colour=FieldNotes.COLOURS[i];
            INKS[i]=new Ink(blend(colour,0xffffff,.32),colour,blend(colour,0x223138,.16),
                    blend(colour,0x223138,.28),blend(colour,0xffffff,.48));
        }
        for(int i=0;i<INKS.length;i++)DAYLIGHT[i]=INKS[i].daylight();
    }

    static void render(Step[] path,Vec3 eye,double wave,int colour,Vertex out){
        if(path.length==0)return;
        int newest=path[path.length-1].metre;
        for(int i=0;i<path.length;i++){
            Step step=path[i];
            if(step.back==null)continue;
            double distance=step.point.distanceTo(eye);
            if(distance>=32)continue;
            double fade=Math.min(1,(LENGTH-newest+step.metre)/48.0)*Math.min(1,(32-distance)/8);
            Vec3 p=step.point.subtract(eye).add(0,LIFT-ANCHOR_HEIGHT,0);
            Ink ink=step.bright?DAYLIGHT[colour]:INKS[colour];
            double phase=wave+step.metre;
            int row=Math.floorMod(step.metre,OFFSETS.length);
            int[] offset=OFFSETS[row];
            if(step.end-step.start>=.15){
                double scale=Math.min(1,(step.end-step.start)/.44);
                double mid=(step.start+step.end)*.5;
                double side=offset[0]*.01;
                cell(out,p,step.back,ink,mid+.052*scale,side*scale,.076*scale,phase-.052,fade,false);
                cell(out,p,step.back,ink,mid-.048*scale,-side*scale,.058*scale,phase+.048,fade,false);
                cell(out,p,step.back,ink,mid+.105*scale,-.074*scale,.020*scale,phase-.105,fade,true);
                cell(out,p,step.back,ink,mid,.0,.034*scale,phase,fade,true);
            }
            if(step.link.isEmpty() || i==0 || path[i-1].metre!=step.metre-1)continue;
            links(step,eye,phase,fade,ink,out,false);
        }
    }

    private static void links(Step step,Vec3 eye,double phase,double fade,Ink ink,Vertex out,boolean route){
        int row=Math.floorMod(step.metre,OFFSETS.length);
        int[] offset=OFFSETS[row];
        double distance=step.point.distanceTo(eye);
        double length=0,along=0;
        for(Section section:step.link)length+=Math.abs(section.length);
        for(Section section:step.link){
            double run=Math.abs(section.length);
            if(run>=.07){
                boolean vertical=section.normal!=Vec3.ZERO;
                Vec3 origin=section.origin.subtract(eye);
                Vertex surface=out;
                Vec3 axis=step.back;
                if(vertical){
                    Vec3 n=section.normal;
                    double sign=Math.signum(section.length);
                    Vec3 base=origin.add(n.scale(LIFT));
                    surface=(x,y,z,c)->out.add((float)(base.x+n.z*sign*z),(float)(base.y+sign*x),
                            (float)(base.z-n.x*sign*z),c);
                    origin=Vec3.ZERO;
                    axis=X_AXIS;
                }else origin=origin.add(0,LIFT,0);
                if(route){
                    int cells=Math.max(1,(int)Math.round(run*10));
                    for(int j=0;j<cells;j++){
                        double a=run*(j+.5)/cells;
                        double side=(j%2==0?1:-1)*.096;
                        double scan=phase-(along+a)/length;
                        cell(surface,origin,axis,ink,a,side,Math.min(.041,run/cells*.45),scan,fade,true);
                        cell(surface,origin,axis,ink,a,-side,.021,scan,fade*.84,true);
                        if(Math.abs(Math.IEEEremainder(scan,10))<1.4)
                            cell(surface,origin,axis,ink,a,0,.027,scan,fade*Math.max(0,1-Math.abs(Math.IEEEremainder(scan,10))/1.4),true);
                    }
                    along+=run;
                    continue;
                }
                boolean flat=step.link.size()==1;
                int count=Math.max(1,(int)Math.round(run*8)-(flat?1:0));
                for(int j=0;j<count;j++){
                    double a=run*(flat?(j+1.)/(count+1):(j+.5)/count);
                    double fraction=(along+a)/length;
                    int k=Math.clamp((int)Math.round(fraction*8),0,7);
                    double sideOffset=offset[k]*.011;
                    int size=SIZES[(row*7+k)%SIZES.length];
                    if(distance>16 && size<48)continue;
                    double radius=Math.min(size*.001,Math.min(a,run-a));
                    cell(surface,origin,axis,ink,a,sideOffset,radius,phase-fraction,fade,false);
                    if(size>=48){
                        double centre=Math.clamp(a+(k%2==0?.037:-.039),.031,run-.031);
                        cell(surface,origin,axis,ink,centre,-.68*sideOffset,size*.00039,phase-fraction,fade,true);
                    }
                }
            }
            along+=run;
        }
    }
    private static final Vec3 X_AXIS=new Vec3(1,0,0);

    private static void cell(Vertex out,Vec3 p,Vec3 back,Ink ink,double a,double b,double r,
                             double phase,double fade,boolean filled){
        double t=Math.IEEEremainder(phase,10);
        double pulse=Math.round(6*Math.max(0,1-Math.abs(t)/(t<0?.54:1.65)))/6.;
        boolean core=filled && r>=.032;
        double opacity=core?.88:filled?.54:r>.060?.52:.39;
        int hue=blend(core?ink.core:filled?ink.pixel:ink.frame,core?0xf0fffc:ink.peak,pulse);
        double light=fade*Math.min(1,opacity+pulse*(core?.12:.60));
        int tint=alpha(hue,light);
        edge(out,p,back,a,b,r,alpha(0x103e43,.22*fade));
        if(filled){
            band(out,p,back,a-r,a+r,b-r,b+r,tint,tint);
            return;
        }
        double h=r-Math.min(.010,r*.20);
        int glass=alpha(ink.glass,light*(.20+pulse*.32));
        band(out,p,back,a-h,a+h,b-h,b+h,glass,glass);
        band(out,p,back,a-r,a+r,b-r,b-h,tint,tint);
        band(out,p,back,a-r,a+r,b+h,b+r,tint,tint);
        band(out,p,back,a-r,a-h,b-h,b+h,tint,tint);
        band(out,p,back,a+h,a+r,b-h,b+h,tint,tint);
    }
    private static int blend(int a,int b,double t){
        int rgb=0;
        for(int i=0;i<24;i+=8){
            int x=a>>i&255,y=b>>i&255;
            rgb|=(int)(x+(y-x)*t)<<i;
        }
        return rgb;
    }
    private static void edge(Vertex out,Vec3 p,Vec3 back,double x,double z,double r,int colour){
        double pad=Math.min(.005,r*.16);
        for(int sx=-1,sz=-1,i=0;i<4;i++){
            int tx=-sz,tz=sx;
            vertex(out,p,back,x+sx*r,z+sz*r,colour);
            vertex(out,p,back,x+tx*r,z+tz*r,colour);
            vertex(out,p,back,x+tx*(r+pad),z+tz*(r+pad),colour);
            vertex(out,p,back,x+sx*(r+pad),z+sz*(r+pad),colour);
            sx=tx;sz=tz;
        }
    }
    private static int alpha(int colour,double fraction){
        return (int)Math.round(255*fraction)<<24 | colour&0xffffff;
    }
    private static void vertex(Vertex out,Vec3 p,Vec3 back,double along,double across,int tint){
        out.add((float)(p.x+back.x*along-back.z*across),(float)p.y,
                (float)(p.z+back.z*along+back.x*across),tint);
    }
    private static void band(Vertex out,Vec3 p,Vec3 back,double a,double b,double left,double right,int c0,int c1){
        vertex(out,p,back,a,left,c0);
        vertex(out,p,back,b,left,c0);
        vertex(out,p,back,b,right,c1);
        vertex(out,p,back,a,right,c1);
    }
}
