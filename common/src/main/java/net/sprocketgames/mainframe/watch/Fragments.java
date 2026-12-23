package net.sprocketgames.mainframe.watch;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static net.sprocketgames.mainframe.watch.WatchEffects.Burst;

/** Small world-space projections. Only immutable frame inputs enter the geometry queue. */
final class Fragments {
    private Fragments(){}
    private record Cue(Burst burst,long start,int ticks,Vec3 origin,boolean local){}
    private record Shock(int id,long start){}
    private record Field(Vec3 base,double radius,double height,double age){}
    private static final List<Shock> shocks=new ArrayList<>();
    private static final List<Cue> cues=new ArrayList<>();
    private static java.lang.ref.WeakReference<Object> dimension=new java.lang.ref.WeakReference<>(null);
    private static void sync(Minecraft mc){
        if(dimension.get()!=mc.level){
            cues.clear();
            shocks.clear();
            dimension=new java.lang.ref.WeakReference<>(mc.level);
        }
    }
    static void receive(Burst b){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null)return;
        sync(mc);
        if(b.phase()==WatchEffects.LOCKDOWN){
            shocks.removeIf(shock->shock.id==b.player());
            if(shocks.size()>=24)shocks.remove(0);
            shocks.add(new Shock(b.player(),mc.level.getGameTime()));
            return;
        }
        if(b.player()==mc.player.getId() && (b.phase()==0 || b.phase()==3))Wheel.flash(b.ability());
        if(Wheel.reduced() && b.phase()==4 || b.ability()==Ability.EXTENDED_REACH && b.phase()!=5)return;
        int ticks=switch(b.ability()){
            case DISCHARGE -> 9;
            case RECOVERY -> 22;
            case BLINK -> 12;
            case RECALL -> 16;
            case EXTENDED_REACH -> 6;
            case TEMPORAL_ACCELERATION -> b.phase()==4?8:13;
        };
        if(cues.size()>=32)cues.remove(0);
        cues.add(new Cue(b,System.nanoTime(),ticks,wrist(mc,b),mc.player.getId()==b.player() && mc.options.getCameraType().isFirstPerson()));
    }
    private static Vec3 wrist(Minecraft mc,Burst b){
        if(!(mc.level.getEntity(b.player()) instanceof Player p))return b.from().add(0,1,0);
        Vec3 forward=p.getLookAngle(),side=Vec3.directionFromRotation(0,p.getYRot()-90);
        int hand=p.getMainArm()==HumanoidArm.RIGHT?1:-1;
        if(p==mc.player && mc.options.getCameraType().isFirstPerson())
            return p.getEyePosition().add(forward.scale(.56)).add(side.scale(.51*hand)).add(forward.cross(side).scale(-.32));
        return p.position().add(0,p.getBbHeight()*.55,0).add(side.scale(.34*hand)).add(forward.scale(.17));
    }

    interface Vertex {void add(float x,float y,float z,int colour);}
    static Scene scene(Minecraft mc){
        sync(mc);
        Vec3 target=Wheel.target();
        if(cues.isEmpty() && shocks.isEmpty() && target==null)return null;
        long now=System.nanoTime();
        cues.removeIf(c->now-c.start>=50_000_000L*c.ticks);
        List<Field> fields=shocks.isEmpty()?List.of():new ArrayList<>();
        for(var iter=shocks.iterator();iter.hasNext();){
            var shock=iter.next();
            var entity=mc.level.getEntity(shock.id);
            long age=mc.level.getGameTime()-shock.start;
            if(age>=68 || entity==null || !entity.isAlive()){iter.remove();continue;}
            if(entity!=mc.player || !mc.options.getCameraType().isFirstPerson())
                fields.add(new Field(entity.position(),entity.getBbWidth()*.66,entity.getBbHeight(),age));
        }
        if(cues.isEmpty() && fields.isEmpty() && target==null)return null;
        return new Scene(List.copyOf(cues),now,Wheel.reduced(),target,Wheel.selection(),fields);
    }
    record Scene(List<Cue> active,long now,boolean reduced,Vec3 target,Ability selection,List<Field> fields){
        void draw(Vec3 eye,Vertex vertex){
            var g=new Squares(eye,vertex,reduced);
            if(target!=null)g.preview(target,selection,now);
            for(int i=active.size()-1;i>=0 && g.budget>0;i--){
                var cue=active.get(i);
                double t=(now-cue.start)/(50_000_000.0*cue.ticks);
                g.draw(cue,t);
            }
            for(var field:fields)if(g.budget>0)g.lockdown(field);
        }
    }

    private static final class Squares {
        final Vec3 eye;
        final Vertex out;
        final int stride;
        int budget,hue;
        double fade;
        Squares(Vec3 eye,Vertex out,boolean reduced){
            this.eye=eye;this.out=out;
            stride=reduced?3:1;
            budget=reduced?128:512;
        }
        private static double noise(int i){
            int n=(i*0x45d9f3b)^0x1ac38;
            return ((n^(n>>>16))*0x45d9f3b & 65535)/65536.;
        }
        private static Vec3 around(Vec3 p,double a,double r,double y){
            return p.add(Math.cos(a)*r,y,Math.sin(a)*r);
        }
        void lockdown(Field f){
            double t=f.age,scatter=Math.max(0,(t-60)/8);
            hue=0xb06aff;
            fade=.94*(1-scatter);
            double sweep=(t%19)/13;
            for(int i=0;i<38;i+=stride){
                double h=noise(i+117),a=i*2.4+t*.023;
                double r=f.radius+.06+noise(i)*.09+scatter*(.35+noise(i)*.6);
                double flash=Math.max(0,1-6*Math.abs(sweep-h));
                if(noise(i*17+(int)t/2)<.24 && flash==0)continue;
                Vec3 p=around(f.base,a,r,h*f.height+scatter*(h-.4));
                cell(p,(.019+.029*noise(i+8))*(1-scatter),flash,i%4==0);
            }
            if(scatter>0 || t%8>=4)return;
            for(int i=0;i<3;i+=stride){
                double angle=i*2.1+Math.floor(t/8)*1.7;
                for(int j=0;j<30;j++){
                    double u=j/29.,zig=noise((int)t/2+i*41+j/4)-.5;
                    double a=angle+u*.78+zig*.45;
                    Vec3 p=around(f.base,a,f.radius+.09,f.height*(.08+.84*u));
                    cell(p,.031,.75+.25*noise(j),true);
                }
            }
        }

        void preview(Vec3 p,Ability a,long now){
            hue=Wheel.effectTint(a);
            fade=.82+.17*Math.sin(now*1.e-8);
            for(int i=0;i<4;i++){
                double x=(i%2==0?1:-1),z=(i<2?1:-1);
                if(a==Ability.BLINK){
                    for(int j=0;j<4;j++){
                        cell(p.add(x*(.36-.056*j),.048,z*.36),.024,1,true);
                        if(j>0)cell(p.add(x*.36,.048,z*(.36-.056*j)),.024,1,true);
                    }
                }else {
                    Vec3 d=p.subtract(eye).normalize();
                    Vec3 side=new Vec3(d.z,0,-d.x).normalize();
                    cell(p.add(side.scale(x*.14)).add(d.cross(side).scale(z*.14)).subtract(d.scale(.05)),.048,.7,false);
                }
            }
        }
        void draw(Cue cue,double t){
            Burst b=cue.burst;
            hue=Wheel.effectTint(b.ability());
            fade=Math.min(1,(1-t)*3)*(stride==1?1:.72);
            Vec3 a=b.from(),z=b.to();
            switch(b.ability()){
                case BLINK -> {
                    if(t<.54)body(a,t*1.85,false,30);
                    stream(a.add(0,.87,0),z.add(0,.87,0),t*1.6,.19,86);
                    if(t>.32)body(z,(t-.32)/.68,true,40);
                }
                case RECALL -> {
                    boolean arrival=b.phase()==3;
                    body(a,t,arrival,64);
                    var world=net.minecraft.client.Minecraft.getInstance().level;
                    if(arrival && world!=null && world.getBlockState(net.minecraft.core.BlockPos.containing(a.add(0,-.01,0)))
                            .getBlock() instanceof net.sprocketgames.mainframe.hardware.RecallPad){
                        int amber=hue;hue=0x92eed9;
                        for(int i=0;i<36;i+=stride){
                            double x=(i%9-4)*.105,edge=(i/9%2==0?1:-1)*.42;
                            double rise=Math.max(0,t-noise(i)*.55);
                            cell(a.add(i<18?x:edge,.025+rise*rise*.86,i<18?edge:x),.024,1-rise,i%3!=0);
                            cell(a.add(x,.02,(t-.5)*.9+i/9*.018),.014,.78,true);
                        }
                        hue=amber;
                    }
                    double k=arrival?1-t:t;
                    ring(a.add(0,.14+1.5*k,0),.35+k*1.13,t,56);
                }
                case RECOVERY -> {
                    for(int i=0;i<48;i+=stride){
                        double k=(i/48.+t*1.4)%1;
                        cell(around(a,i*2.399+t*5,.52+.24*k,1.95*k),.018+.037*noise(i),
                                Math.sin(k*Math.PI),i%4==0);
                    }
                }
                case TEMPORAL_ACCELERATION -> {
                    if(b.phase()==4){
                        for(int i=0;i<10;i++){
                            double side=(i%2==0?1:-1)*(i<4?.36:.15);
                            cell(a.add(side,noise(i)*1.35+.05,.12*noise(i+3)),.033*(1-t),.4,i%3==0);
                        }
                    }else ring(cue.origin,(b.phase()==1?1-t:t)*1.42,t,38);
                }
                case DISCHARGE -> {
                    if(cue.local)project(cue.origin,z,t,true);
                    else stream(cue.origin,z,t*1.8,.065,110);
                    if(!cue.local && stride==1)for(int i=1;i<=3;i++){
                        Vec3 fork=cue.origin.lerp(z,.23*i);
                        stream(fork,fork.add(noise(i)-.5,noise(i+1)-.5,noise(i+4)-.5),
                                t*1.7,.037,12);
                    }
                    if(t>.22)for(int i=0;i<36;i+=stride){
                        double r=(t-.22)*(.26+noise(i));
                        cell(around(z,i*2.4,r,(noise(i+17)-.5)*r*2),.018+.046*noise(i+8),1-t,i%3==0);
                    }
                }
                case EXTENDED_REACH -> {
                    if(cue.local)project(cue.origin,z,t,false);
                    else stream(cue.origin,z,t*1.42,.009,36);
                }
            }
        }
        void body(Vec3 base,double t,boolean inward,int n){
            double k=inward?1-t:t;
            for(int i=0;i<n;i+=stride){
                double r=.32+noise(i)*(.13+k*.64);
                cell(around(base,i*2.4+t,r,noise(i+21)*1.76+k*.55),
                        .02+.055*noise(i+6),1-k,i%3==1);
            }
        }
        void ring(Vec3 base,double r,double t,int n){
            for(int i=0;i<n;i+=stride)
                cell(around(base,i*Math.PI*2/n+t*.4,r,noise(i)*.13),.03+.025*noise(i+9),1-t,i%3==0);
        }
        // Sample in inverse depth so the portion nearest the wrist stays visible
        // while distant pixels remain distinct at long interaction distances.
        void project(Vec3 wrist,Vec3 hit,double t,boolean discharge){
            double ratio=Math.max(1,eye.distanceTo(hit)/.56);
            Vec3 cross=hit.subtract(eye).cross(wrist.subtract(eye)).normalize();
            int count=discharge?52:34;
            for(int i=0;i<count;i+=stride){
                double u=i/(double)count;
                double lag=t*1.48-u;
                if(lag<-.13 || lag>1.18)continue;
                double k=u/(ratio*(1-u)+u);
                Vec3 base=wrist.lerp(hit,k);
                double depth=eye.distanceTo(base);
                double pulse=Math.max(0,1-Math.abs(lag)*3.1);
                double zigzag=discharge?.029*Math.sin(u*26+t*7)+.009*Math.sin(u*64):0;
                Vec3 point=base.add(cross.scale(depth*(zigzag+(noise(i)-.5)*(discharge?.029:.006))));
                double r=depth*(discharge?.009:.005)*(.8+noise(i)*.6);
                cell(point,r,pulse,i%3!=0);
                if(discharge && stride==1 && i%14==8){
                    double side=i%28==8?1:-1;
                    for(int j=1;j<9;j++){
                        Vec3 branch=point.lerp(hit,.17*j/ratio)
                                .add(cross.scale(side*depth*(.017*j+.014*noise(i+j))));
                        cell(branch,r*(1-.085*j),pulse,j%3!=0);
                    }
                }
            }
        }
        void stream(Vec3 a,Vec3 b,double t,double radius,int limit){
            int n=Math.clamp((int)(a.distanceTo(b)*13),9,limit);
            for(int i=0;i<=n;i+=stride){
                double k=i/(double)n,lag=t-k;
                if(lag<-.07 || lag>.61)continue;
                double r=radius*(.3+noise(i))*Math.sin(Math.PI*k);
                Vec3 p=around(a.lerp(b,k),i*2.4+t*7,r,r*(noise(i+14)-.5)*2);
                double pulse=Math.max(0,1-Math.abs(lag)*4);
                cell(p,(radius<.01?.012:.028)*(1+noise(i+4)),pulse,i%3!=0);
            }
        }

        // Like Navigation treads, use four sharply defined bands around translucent glass.
        // Turn the little panels towards the camera so vertical effects stay legible.
        void cell(Vec3 world,double size,double pulse,boolean solid){
            Vec3 d=world.subtract(eye);
            double distance=d.length();
            if(distance<.32 || distance>80 || size<.004 || budget<=0)return;
            budget--;
            double intensity=fade*Math.min(1,(distance-.32)*3)*Math.min(1,(80-distance)/16);
            double r=Math.min(size+distance*.00095,distance*.026);
            Vec3 x=new Vec3(d.z,0,-d.x).normalize();
            if(x.lengthSqr()<.5)x=new Vec3(1,0,0);
            Vec3 y=d.cross(x).normalize();
            int ink=0;
            for(int shift=0;shift<24;shift+=8){
                int channel=(hue>>shift)&255;
                ink|=(int)(channel+(255-channel)*pulse*.69)<<shift;
            }
            int edge=ink|((int)(255*intensity*(.67+.33*pulse))<<24);
            if(solid){quad(d,x,y,-r,-r,r,r,edge);return;}
            double h=r*.74;
            quad(d,x,y,-h,-h,h,h,ink|(int)(intensity*(37+88*pulse))<<24);
            quad(d,x,y,-r,-r,r,-h,edge);
            quad(d,x,y,-r,h,r,r,edge);
            quad(d,x,y,-r,-h,-h,h,edge);
            quad(d,x,y,h,-h,r,h,edge);
        }
        private void quad(Vec3 p,Vec3 x,Vec3 y,double a,double b,double c,double d,int colour){
            point(p,x,y,a,b,colour);point(p,x,y,c,b,colour);point(p,x,y,c,d,colour);point(p,x,y,a,d,colour);
        }
        private void point(Vec3 p,Vec3 x,Vec3 y,double a,double b,int colour){
            out.add((float)(p.x+x.x*a+y.x*b),(float)(p.y+x.y*a+y.y*b),(float)(p.z+x.z*a+y.z*b),colour);
        }
    }
}
