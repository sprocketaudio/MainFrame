package net.sprocketgames.mainframe.wear;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.sprocketgames.mainframe.manufacturing.ProductionText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.hardware.wiring.WirePicture;
import net.sprocketgames.mainframe.cartography.MapClient;
import static net.sprocketgames.mainframe.wear.VisorArt.*;
import static net.sprocketgames.mainframe.wear.VisorClient.*;

public final class Overlay {
    public record Flight(double speed,double gravity,double pitch,double water){}
    private static final Map<Item,Flight> profiles=new java.util.concurrent.ConcurrentHashMap<>();
    public static void registerProjectile(Item item,Flight flight){profiles.put(item,flight);}
    record Projection(Vec3 eye,Vec3 front,Vec3 right,Vec3 up,double scale,int w,int h,Paint paint){
        // Clip the projected span before drawing horizontal or vertical pixel runs.
        void edge(Vec3 a,Vec3 b,int colour){
            double az=a.dot(front),bz=b.dot(front);
            if(az<.05 && bz<.05)return;
            if(az<.05){a=a.lerp(b,(.05-az)/(bz-az));az=.05;}
            if(bz<.05){b=b.lerp(a,(.05-bz)/(az-bz));bz=.05;}
            double x=w*.5+scale*a.dot(right)/az,y=h*.5-scale*a.dot(up)/az;
            double dx=w*.5+scale*b.dot(right)/bz-x,dy=h*.5-scale*b.dot(up)/bz-y;
            boolean vertical=Math.abs(dy)>Math.abs(dx);
            double start=vertical?y:x,cross=vertical?x:y;
            double along=vertical?dy:dx,across=vertical?dx:dy;
            if(Math.abs(along)<.5)return;
            int lo=Math.max(0,(int)Math.round(Math.min(start,start+along)));
            int hi=Math.min((vertical?h:w)-1,(int)Math.round(Math.max(start,start+along)));
            int limit=vertical?w:h;
            for(int i=lo;i<=hi;){
                int j=i;
                int v=(int)Math.round(cross+(i-start)*across/along);
                do{i++;}while(i<=hi && Math.round(cross+(i-start)*across/along)==v);
                if(v<0 || v>=limit)continue;
                if(vertical)hudSpan(v,j,1,i-j,colour);
                else hudSpan(j,v,i-j,1,colour);
            }
        }
        // Projection supplies single-pixel runs along the dominant axis. Split them around
        // the crosshair and the vanilla equipment, health and food indicators.
        void hudSpan(int x,int y,int w,int h,int c){
            int cx=this.w/2,cy=this.h/2,bottom=this.h-52;
            var g=paint;
            if(h>1){
                int end=x>=cx-120 && x<cx+120?Math.min(y+h,bottom):y+h;
                if(end<=y)return;
                if(x>=cx-9 && x<cx+9 && y<cy+9 && end>cy-9){
                    if(y<cy-9)g.box(x,y,1,cy-9-y,c);
                    if(end>cy+9)g.box(x,cy+9,1,end-cy-9,c);
                }else g.box(x,y,1,end-y,c);
            }else{
                int radius=y>=bottom?120:y>=cy-9 && y<cy+9?9:0;
                if(radius==0 || x+w<=cx-radius || x>=cx+radius)g.box(x,y,w,1,c);
                else{
                    if(x<cx-radius)g.box(x,y,cx-radius-x,1,c);
                    if(x+w>cx+radius)g.box(cx+radius,y,x+w-cx-radius,1,c);
                }
            }
        }

        void outline(AABB box,int colour){
            Vec3[] points=new Vec3[8];
            for(int i=0;i<8;i++){
                points[i]=new Vec3((i&1)==0?box.minX:box.maxX,(i&2)==0?box.minY:box.maxY,
                        (i&4)==0?box.minZ:box.maxZ).subtract(eye);
                for(int bit=1;bit<=4;bit*=2)if((i&bit)!=0)edge(points[i^bit],points[i],colour);
            }
        }
        int x(Vec3 d,double depth){return (int)Math.round(w*.5+scale*d.dot(right)/depth);}
        int y(Vec3 d,double depth){return (int)Math.round(h*.5-scale*d.dot(up)/depth);}
        void impact(Vec3 point){
            Vec3 d=point.subtract(eye);
            double z=d.dot(front);
            if(z<=.1)return;
            int x=x(d,z),y=y(d,z);
            if(x<0 || x>w || y<0 || y>h || y>=h-52 && Math.abs(x-w/2)<120)return;
            // Keep the centre transparent and the reticle on the exact collision pixel.
            double phase=((Minecraft.getInstance().player.tickCount%28)+partial)/28;
            diamond(paint,x,y,6,0x661b252c, false,1);
            diamond(paint,x,y,6,GOLD,false,0);
            diamond(paint,x,y,4-(int)(phase*3),alpha(GOLD,1-phase*.52),false,0);
            for(int sx=-1;sx<=1;sx+=2)for(int sy=-1;sy<=1;sy+=2){
                int a=x+sx*9,b=y+sy*9;
                paint.box(a-(sx>0?3:0),b,4,1,GOLD);
                paint.box(a,b-(sy>0?3:0),1,4,GOLD);
            }
        }
    }

    private static int alpha(int rgb,double opacity){
        return (rgb&0xffffff)|((int)(255*opacity)<<24);
    }
    private static void diamond(Paint g,int x,int y,int size,int colour,boolean solid,int shadow){
        for(int row=-size;row<=size;row++){
            int half=size-Math.abs(row);
            if(solid || half==0)g.box(x-half,y+row+shadow,2*half+1,1,colour);
            else{
                g.box(x-half,y+row+shadow,1,1,colour);
                g.box(x+half,y+row+shadow,1,1,colour);
            }
        }
    }

    /** Keep hand alignment in screen space, independent of the collision simulation. */
    private static final class FlightGuide {
        final double[] xs=new double[71],ys=new double[71];
        int count;
        void add(Projection v,Vec3 point){
            Vec3 d=point.subtract(v.eye);
            double z=d.dot(v.front);
            if(z<=.05)return;
            xs[count]=v.w*.5+v.scale*d.dot(v.right)/z;
            ys[count]=v.h*.5-v.scale*d.dot(v.up)/z;
            count++;
        }
        private void alignHand(Projection v,Player p){
            if(count<2 || !Minecraft.getInstance().options.getCameraType().isFirstPerson())return;
            boolean right=p.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT;
            if(p.isUsingItem() && p.getUsedItemHand()==net.minecraft.world.InteractionHand.OFF_HAND)right=!right;
            var held=p.isUsingItem()?p.getUseItem():p.getMainHandItem();
            // The charged crossbow spans the centre. Throws start further out and lower.
            boolean crossbow=held.is(Items.CROSSBOW),bow=held.is(Items.BOW);
            double reach=crossbow?.16:bow?.37:.55;
            double handX=v.w*.5+(right?1:-1)*Math.min(v.h*reach,v.w*.39);
            double handY=v.h*(bow?.60:.74);
            // Keep lateral separation until the actual last sample. A fixed cut-off
            // collapses the descending half of long shots onto the camera axis.
            for(int i=0;i<count-1;i++){
                double t=(double)i/(count-1);
                double weight=(1-t)/(1+1.5*t);
                xs[i]+=(handX-xs[i])*weight;
                ys[i]+=(handY-ys[i])*weight*weight/(1+.55*i);
            }
        }
        // Monotone Hermite segments pass through each sample without overshooting
        // either coordinate at an extremum or extending past a collision.
        private double slope(double[] values,int i){
            if(i==0)return values[1]-values[0];
            if(i==count-1)return values[i]-values[i-1];
            double a=values[i]-values[i-1],b=values[i+1]-values[i];
            return a*b<=0?0:2*a*b/(a+b);
        }
        private static double curve(double a,double b,double da,double db,double t){
            double u=1-t;
            return a+(b-a)*t*t*(3-2*t)+u*t*(u*da-t*db);
        }
        void draw(Projection v,Player p,boolean impact){
            if(count<2)return;
            alignHand(v,p);
            int tint=FieldNotes.COLOURS[device.trajectoryColour()];
            double x=xs[0],y=ys[0],length=0;
            double pulse=((p.tickCount%32)+partial)*6;
            int sample=0;
            for(int i=1;i<count;i++){
                double dx=slope(xs,i-1),ex=slope(xs,i),dy=slope(ys,i-1),ey=slope(ys,i);
                int pieces=Math.clamp((int)(Math.hypot(xs[i]-x,ys[i]-y)/4)+1,1,24);
                for(int j=1;j<=pieces;j++){
                    double t=(double)j/pieces;
                    double px=curve(xs[i-1],xs[i],dx,ex,t),py=curve(ys[i-1],ys[i],dy,ey,t);
                    double span=Math.hypot(px-x,py-y);
                    while(sample*4<length+span){
                        if(sample>512)return;
                        double at=sample*4,ratio=(at-length)/span;
                        int a=(int)Math.round(x+(px-x)*ratio),b=(int)Math.round(y+(py-y)*ratio);
                        int index=sample++;
                        if(index==0 || a<3 || b<3 || a>=v.w-3 || b>=v.h-4 || Math.abs(a-v.w/2)<8 && Math.abs(b-v.h/2)<8
                                || b>=v.h-54 && Math.abs(a-v.w/2)<122)continue;
                        if(impact && Math.hypot(a-xs[count-1],b-ys[count-1])<13)continue;
                        double distance=Math.abs(at%192-pulse);
                        double glow=Math.max(0,1-Math.min(distance,192-distance)/21);
                        double fade=Math.min(1,at/26);
                        if(index%3!=0){
                            v.paint.box(a,b,1,1,alpha(tint,fade*(.56+.44*glow)));
                            continue;
                        }
                        int radius=index%9==6?1:2;
                        diamond(v.paint,a,b,radius,alpha(0x122832,.46*fade),false,1);
                        diamond(v.paint,a,b,radius,alpha(tint,fade*(.85+.15*glow)),radius==1,0);
                        if(glow>0)diamond(v.paint,a,b,radius-1,alpha(0xf6fffc,fade*glow),true,0);
                    }
                    length+=span;x=px;y=py;
                }
            }
        }
    }
    private static final FlightGuide guide=new FlightGuide();
    private static final int[] STRUCTURE_COLOURS={0xaa59e5e8,0xbaffbb54,0xbaff5656,0xaa69ef88,0xbac29aff};
    private record Outline(BlockPos pos,AABB box,int category){}
    private static final List<Outline> outlines=new ArrayList<>();
    private static StructuralScan.Snapshot snapshot;
    private static int expires,refresh;
    static void clearStructure(){snapshot=null;outlines.clear();}
    static void receive(StructuralScan.Snapshot update){
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || !hud(StructuralScan.APP)
                || !StationPlatform.clientDimension(mc.level).equals(update.dimension()))return;
        snapshot=update;
        expires=mc.player.tickCount+45;
        refresh=0;
    }
    static Vec3 axis(org.joml.Vector3fc vector){
        return new Vec3(vector.x(),vector.y(),vector.z());
    }
    private static void structures(Minecraft mc,Paint paint,int w,int h){
        if(snapshot==null)return;
        var world=mc.level;
        var p=mc.player;
        if(!hud(StructuralScan.APP) || device.battery()<=0 || p.tickCount>=expires
                || !snapshot.dimension().equals(StationPlatform.clientDimension(world))){
            clearStructure();return;
        }
        if(p.tickCount>=refresh){
            refresh=p.tickCount+5;
            outlines.clear();
            for(long packed:snapshot.positions()){
                var pos=BlockPos.of(packed);
                if(!world.hasChunkAt(pos))continue;
                var state=world.getBlockState(pos);
                int category=StructuralScan.category(state);
                if(category<0)continue;
                var shape=state.getShape(world,pos);
                if(!shape.isEmpty())outlines.add(new Outline(pos,shape.bounds().move(pos).inflate(.008),category));
            }
        }
        if(outlines.isEmpty())return;
        var projection=NativeDisplay.structuralProjection(mc,paint,w,h);
        for(var hit:outlines)if(enabled(StructuralScan.OPTIONS.get(hit.category)) && p.position().distanceToSqr(hit.pos.getCenter())<=64)
            projection.outline(hit.box,STRUCTURE_COLOURS[hit.category]);
    }
    private static Object dimensionId;
    static void clear(){
        lastShot=null;clearStructure();MotionHud.clear();acquiredUntil=0;VisorTrail.clear();ThreatHud.live=null;
    }
    private static String specimen="",specimenIcon="";
    private static int acquiredUntil;
    static void profile(String id){
        var p=Minecraft.getInstance().player;
        if(p==null)return;
        specimen=net.minecraft.network.chat.Component.translatable("mainframe.visor.profile",Records.species(id)).getString();
        specimenIcon=id.startsWith("entity/")?"paw":"leaf";
        acquiredUntil=p.tickCount+80;
    }
    static void draw(Paint g,Minecraft mc,int w,int h){
        var p=mc.player;var world=mc.level;
        if(dimensionId!=world.dimension()){if(dimensionId!=null)clear();dimensionId=world.dimension();}
        var view=NativeDisplay.structuralProjection(mc,g,w,h);
        var layout=new HudLayout(view);
        boolean navigation=hud("navigation"),machines=hud("machine_diagnostics"),survey=hud("geological_survey");
        if(hud("cartography") || survey || navigation)MapClient.updateHud();
        structures(mc,g,w,h);
        if(machines)WirePicture.visor(-1,(a,b,c)->{
            view.edge(a.subtract(view.eye),b.subtract(view.eye),c==0xfff9ffef?INK:0xc8000000|c&0xffffff);
        });
        if(survey){
            for(var block:MapClient.surveyBlocks())view.outline(new AABB(block),0x8cc9a3ff);
        }
        if(hud("trajectory_prediction"))trajectory(view,p);
        if(navigation)NavigationHud.instruments(layout,mc);
        int mapSize=76;
        int mapY=hud("cartography")?layout.panel(true,mapSize,mapSize,AQUA):-1;
        if(mapY>=0)MapClient.miniMap(g,g::shadow,w-6-mapSize+2,mapY+2,Math.atan2(view.right.z,view.right.x));
        if(navigation)NavigationHud.coordinates(layout,mapY>=0?mapSize:0);
        if(hud("biological_analysis") && p.tickCount<acquiredUntil)layout.notice(specimenIcon,specimen,SAFE);
        if(survey)surveyPanel(layout);
        if((navigation || hud("cartography")) && !MapClient.surveyNotice()){
            String notice=MapClient.message();
            if(!notice.isEmpty())layout.notice("map",notice,SKY);
        }
        if(machines && enabled("readings") && !diagnostic.isEmpty())equipment(layout);
        OrderHud.draw(layout,mc);
        if(hud(Threats.APP))ThreatHud.draw(layout,mc,partial);
        if(hud("motion_tracking"))MotionHud.draw(layout,mc,partial);else MotionHud.clear();
        if(navigation)NavigationHud.markers(layout,mc);
        if(survey)MapClient.deposit((pos,name,c)->layout.marker(pos,"ore","",VIOLET,true));
        if(machines){
            if(enabled("faults") && fault!=null && p.tickCount<faultUntil)
                layout.marker(fault.getCenter(),"warning",tr("fault"),DANGER,false);
            if(enabled("endpoints"))WirePicture.equipment((pos,name,c)->
                layout.marker(pos,c==0xffff6868?"warning":"chip",name,c==0xffff6868?DANGER:SAFE,false));
        }
    }
    static void scanPanel(HudLayout layout,int width,String icon,String title,double progress,int tint){
        int y=layout.panel(true,width,22,tint),x=layout.width-width-6;
        if(y<0)return;
        VisorArt.icon(layout.g,icon,x+4,y+3,tint);
        layout.g.shadow(x+19,y+4,fit(title,width-24),INK);
        bar(layout.g,x+5,y+15,width-10,progress,tint);
    }
    private static void surveyPanel(HudLayout layout){
        double progress=MapClient.scanProgress();
        String result=MapClient.surveyNotice()?MapClient.message():"";
        if(progress<0 && result.isEmpty())return;
        int width=layout.materialWidth(),x=layout.width-width-6;
        layout.startMaterials();
        var g=layout.g;
        if(progress>=0){
            scanPanel(layout,width,"ore",net.minecraft.network.chat.Component.translatable("mainframe.map.scanning").getString(),progress,VIOLET);
            return;
        }
        int y=layout.panel(true,width,30,VIOLET);
        if(y<0)return;
        VisorArt.icon(g,"ore",x+4,y+15,VIOLET);
        g.shadow(x+19,y+17,fit(result,width-24),QUIET);
        if(MapClient.surveyBlocks().isEmpty()){
            g.shadow(x+19,y+5,fit(net.minecraft.network.chat.Component.translatable("mainframe.visor.no_deposit").getString(),width-24),VIOLET);
            return;
        }
        MapClient.deposit((pos,name,c)->{
            var view=layout.view;
            var delta=pos.subtract(view.eye);
            String distance=Math.round(delta.length())+" m";
            NavigationHud.pointer(g,x+9,y+8,Math.atan2(delta.dot(view.right),delta.dot(view.front)),VIOLET);
            g.shadow(x+19,y+5,fit(name,width-28-layout.textWidth(distance)),INK);
            g.shadow(x+width-5-layout.textWidth(distance),y+5,distance,VIOLET);
        });
    }
    private static String lastReading;
    private static String[] readings;
    private static void equipment(HudLayout layout){
        if(!diagnostic.equals(lastReading)){
            lastReading=diagnostic;
            readings=diagnostic.split("\n");
            for(int i=0;i<readings.length;i++){
                String[] cells=readings[i].split("  +");
                boolean job=i>0 && cells.length>=2 && cells[0].contains(":");
                for(int j=0;j<cells.length;j++){
                    String value=cells[j];
                    if(job && j==1){
                        cells[j]=cells.length>2?ProductionText.state(value):ProductionText.synthesisStatusLabel(value);
                        continue;
                    }
                    if(i==0 && j==1 && (value.equals("Basic Computer") || value.equals("Disconnected") || value.equals("MainFrame"))){
                        cells[j]=ProductionText.host(value).getString();
                        continue;
                    }
                    if(value.startsWith("- "))value=value.substring(2);
                    if(value.matches("[a-z_]+:[a-z0-9_/.-]+"))
                        value=net.sprocketgames.mainframe.manufacturing.MaterialRouteText.item(value).getString();
                    if(value.matches("[a-z_]+") && !value.isBlank()){
                        String key="mainframe.station.production."+(i==0?"machine_status.":"")+value;
                        value=net.minecraft.network.chat.Component.translatableWithFallback(key,readable(value)).getString();
                    }
                    cells[j]=value;
                }
                readings[i]=String.join("  ",cells);
            }
        }
        int width=215;
        for(int i=0;i<readings.length;i++)width=Math.max(width,layout.textWidth(readings[i])+(i==0?23:9));
        width=Math.min(width,layout.width/2-12);
        int rows=Math.min(readings.length,(layout.bottom-layout.yAfter(false,width)-8)/11);
        if(rows<=0)return;
        int y=layout.panel(false,width,rows*11+8,AQUA);
        if(y<0)return;
        VisorArt.icon(layout.g,"chip",10,y+3,AQUA);
        for(int i=0;i<rows;i++){
            int dx=i==0?19:5;
            int space=width-dx-4,colour=i==0?AQUA:INK;
            float scale=(float)space/Math.max(1,layout.textWidth(readings[i]));
            if(scale<1 && scale>=.72f)layout.g.scaledShadow(6+dx,y+6+i*11,readings[i],colour,scale);
            else layout.g.shadow(6+dx,y+5+i*11,fit(readings[i],space),colour);
        }
    }
    // Compare horizontal travel with the line to the player. Wider exit angle
    // prevents lateral steering corrections from changing the symbol every tick.
    static boolean incoming(double vx,double vz,double dx,double dz,boolean previous){
        double toward=vx*dx+vz*dz;
        return toward>0 && Math.abs(vx*dz-vz*dx)<=toward*(previous?.5:.32);
    }
    // Cache world samples only. Hand placement, camera projection and pulse
    // animation still follow every rendered frame.
    private record Shot(int shooter,int tick,long time,Vec3 start,Vec3 velocity,
                        double gravity,double water,boolean arrow){}
    private static Shot lastShot;
    private static final Vec3[] flightPoints=new Vec3[71];
    private static int flightCount;
    private static Vec3 landing;
    private static void trajectory(Projection view,Player p){
        view=NativeOutgoing.view(view);
        var held=p.isUsingItem()?p.getUseItem():p.getMainHandItem();
        if(!enabled(held.is(Items.BOW)||held.is(Items.CROSSBOW)?"bow":held.is(Items.TRIDENT)?"trident":"throwables"))return;
        double speed=1.5,gravity=.03,pitch=0,water=.8;
        if(held.is(Items.BOW)){
            if(!p.isUsingItem())return;
            float power=BowItem.getPowerForTime(p.getTicksUsingItem());
            if(power<.1f)return;
            speed=3f*power;gravity=.05;water=.6;
        }
        else if(held.is(Items.CROSSBOW)){
            var shot=held.get(net.minecraft.core.component.DataComponents.CHARGED_PROJECTILES);
            if(shot==null || shot.isEmpty() || shot.contains(Items.FIREWORK_ROCKET))return;
            speed=3.15;gravity=.05;water=.6;
        }
        else if(held.is(Items.TRIDENT)){speed=2.5;gravity=.05;water=.99;}
        else if(held.is(Items.SPLASH_POTION) || held.is(Items.LINGERING_POTION)){speed=.5;gravity=.05;pitch=-20;}
        else if(held.is(Items.EXPERIENCE_BOTTLE)){speed=.7;gravity=.07;pitch=-20;}
        else if(!held.is(Items.ENDER_PEARL) && !held.is(Items.EGG) && !held.is(Items.SNOWBALL)){
            var flight=profiles.get(held.getItem());
            if(flight==null)return;
            speed=flight.speed();gravity=flight.gravity();pitch=flight.pitch();water=flight.water();
        }
        if(speed<.2)return;
        boolean arrow=held.is(Items.BOW) || held.is(Items.CROSSBOW) || held.is(Items.TRIDENT);
        // Launch from the current shooter pose. Only the camera is interpolated.
        // The server samples random spread at release, so show the centre ray.
        Vec3 at=new Vec3(p.getX(),p.getEyeY()-.1f,p.getZ());
        Vec3 velocity=Outgoing.launch(p.getXRot(),p.getYRot(),(float)pitch,(float)speed,
                held.is(Items.CROSSBOW)?Vec3.ZERO:p.getKnownMovement(),p.onGround());
        var level=p.level();
        boolean path=enabled("path");
        guide.count=0;
        var key=new Shot(p.getId(),p.tickCount,level.getGameTime(),at,velocity,gravity,water,arrow);
        if(!key.equals(lastShot)){
            predict(p,at,velocity,gravity,water,arrow);
            lastShot=key;
        }
        if(path){
            for(int i=0;i<flightCount;i++)guide.add(view,flightPoints[i]);
            guide.draw(view,p,landing!=null && enabled("impact"));
        }
        if(landing!=null && enabled("impact"))view.impact(landing);
    }
    private static void predict(Player p,Vec3 at,Vec3 velocity,double gravity,double water,boolean arrow){
        var level=p.level();
        flightCount=0;landing=null;
        for(int i=0;i<70;i++){
            boolean wet=level.getFluidState(BlockPos.containing(at)).is(net.minecraft.tags.FluidTags.WATER);
            double drag=wet?(float)water:.99f;
            velocity=NativeOutgoing.before(velocity,arrow,wet,drag,gravity);
            var next=at.add(velocity);
            BlockPos start=BlockPos.containing(at),finish=BlockPos.containing(next);
            if(!level.hasChunksAt(Math.min(start.getX(),finish.getX()),Math.min(start.getZ(),finish.getZ()),
                    Math.max(start.getX(),finish.getX()),Math.max(start.getZ(),finish.getZ())))break;
            var hit=level.clip(new ClipContext(at,next,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
            var end=hit.getType()==HitResult.Type.MISS?next:hit.getLocation();
            var entity=Outgoing.hit(p,at,end,NativeOutgoing.margin(i));
            if(i==0){
                Vec3 first=(entity==null?end:entity).subtract(at);
                if(first.lengthSqr()>.25)flightPoints[flightCount++]=at.add(first.normalize().scale(.5));
            }
            if(entity!=null || hit.getType()!=HitResult.Type.MISS){
                landing=entity==null?end:entity;
                flightPoints[flightCount++]=landing;
                break;
            }
            flightPoints[flightCount++]=next;
            at=next;
            velocity=NativeOutgoing.after(velocity,arrow,wet,drag,gravity);
        }

    }
}
