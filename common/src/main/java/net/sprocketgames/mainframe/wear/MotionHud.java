package net.sprocketgames.mainframe.wear;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import static net.sprocketgames.mainframe.wear.VisorArt.*;
import static net.sprocketgames.mainframe.wear.VisorClient.*;

final class MotionHud {
    private static final List<LivingEntity> nearby=new ArrayList<>();
    private static final List<Contact> contacts=new ArrayList<>();
    private static final Set<Integer> direct=new HashSet<>();
    private static int tick=-1;
    private record Contact(Entity entity,Vec3 velocity,boolean shot,boolean headOn,double urgency){}
    static void clear(){
        tick=-1;nearby.clear();contacts.clear();direct.clear();
    }
    private static void update(Minecraft mc){
        var p=mc.player;
        var options=device.config();
        if(tick==p.tickCount)return;
        contacts.clear();
        if(enabled("incoming_projectiles"))Incoming.scan(mc,(shot,time)->
                contacts.add(new Contact(shot,shot.getDeltaMovement(),true,false,1-time/32)));
        if(tick!=p.tickCount-1 || p.tickCount%options.motion_interval==0){
            nearby.clear();
            mc.level.getEntities(EntityTypeTest.forClass(LivingEntity.class),p.getBoundingBox().inflate(options.motion_range),
                    m->m!=p && (m instanceof Mob || m instanceof Player && options.detect_players && enabled("players"))
                            && !m.isSpectator() && !m.isInvisibleTo(p),nearby,128);
            var ids=new HashSet<Integer>();
            for(var m:nearby)ids.add(m.getId());
            direct.retainAll(ids);
        }
        tick=p.tickCount;
        var own=p.position().subtract(p.getPosition(0));
        for(var m:nearby){
            if(!m.isAlive() || m.isInvisibleTo(p) || m.isSpectator() || m.distanceToSqr(p)>options.motion_range*options.motion_range)continue;
            var v=m.position().subtract(m.getPosition(0));
            double speed=v.length();
            if(speed<.018 || speed>5){direct.remove(m.getId());continue;}
            boolean pursuit=m instanceof Mob mob && mob.getTarget()==p;
            boolean hostile=pursuit || m.getType().getCategory()==MobCategory.MONSTER || m instanceof Mob mob && mob.isAggressive();
            boolean track=enabled(m instanceof Player?"players":hostile?"hostile":"friendly");
            var to=p.getBoundingBox().getCenter().subtract(m.getBoundingBox().getCenter());
            double distance=to.length(),closing=v.subtract(own).dot(to.normalize());
            boolean straight=Overlay.incoming(v.x,v.z,to.x,to.z,direct.contains(m.getId()))
                    || v.dot(to)>.95*speed*distance;
            if(straight)direct.add(m.getId());else direct.remove(m.getId());
            double urgency=0;
            if(hostile && enabled("approaching") && closing>.025 && v.dot(to)>speed*distance*(pursuit?.3:.73)
                    && distance<Math.min(16,(pursuit?10:6)+closing*24)){
                double time=Math.max(0,distance-1.5)/closing;
                urgency=Math.min(1,.18+Math.max(0,1-time/32)*.8+(pursuit?.12:0));
            }
            if(track || urgency>0)contacts.add(new Contact(m,v,false,straight,urgency));
        }
        contacts.sort(Comparator.<Contact>comparingDouble(c->-c.urgency).thenComparingDouble(c->c.entity.distanceToSqr(p)));
        // Check visibility once per tick for the highest priority moving contacts.
        int checks=0;
        for(var it=contacts.iterator();it.hasNext();){
            var c=it.next();
            if(!c.shot && (++checks>24 || !p.hasLineOfSight(c.entity)))it.remove();
        }
    }

    static void draw(HudLayout l,Minecraft mc,float partial){
        update(mc);
        var view=l.view;
        int edges=0,visible=0,occupied=0;
        for(var c:contacts){
            var e=c.entity;
            if(!e.isAlive())continue;
            var d=e.getPosition(partial).add(0,e.getBbHeight()*.5,0).subtract(view.eye());
            double z=d.dot(view.front());
            int x=z>.05?view.x(d,z):-1,y=z>.05?view.y(d,z):-1;
            int tint=c.urgency>=.65?DANGER:c.urgency>0?GOLD:AQUA;
            if(x<6 || x>=l.width-6 || y<6 || y>=l.height-6){
                if(c.urgency==0 || edges>=5)continue;
                double dx=d.dot(view.right()),dy=-d.dot(view.up());
                // Rear contacts wrap to the bottom. Steep dives still point upwards.
                if(z<0 && Math.abs(dy)<-z*.65)dy=Math.max(dy,-z*.7);
                double angle=Math.atan2(dx,-dy);
                int bin=(int)Math.round(angle*16/Math.PI)&31;
                if((occupied&(1<<bin))!=0)continue;
                if(edge(l,angle,c,tint,partial)){
                    occupied|=Integer.rotateLeft(31,bin-2);
                    edges++;
                }
                continue;
            }
            if(visible>=14)continue;
            int rx=c.shot?5:Math.clamp((int)(view.scale()*e.getBbWidth()*.58/z),5,36);
            int ry=c.shot?5:Math.clamp((int)(view.scale()*e.getBbHeight()*.54/z),6,48);
            if(c.shot && Math.abs(x-l.width/2)<17 && Math.abs(y-l.height/2)<17){
                // Keep all four corners clear of the crosshair during head-on flight.
                rx=13+Math.abs(x-l.width/2);
                ry=13+Math.abs(y-l.height/2);
            }
            if(!l.clear(x-rx-1,y-ry-1,2*rx+2,3) || !l.clear(x-rx-1,y+ry-1,2*rx+2,3)
                    || !l.clear(x-rx-1,y-ry,3,2*ry) || !l.clear(x+rx-1,y-ry,3,2*ry))continue;
            l.brackets(x,y,rx,ry,tint);
            l.reserve(x-rx,y-ry,2*rx,2*ry);
            visible++;
            if(!c.shot && enabled("direction")){
                double side=c.velocity.dot(view.right());
                int ax=x+(c.headOn || side>0?rx+10:-rx-10);
                if(l.clear(ax-6,y-6,13,13)){
                    if(c.headOn)alert(l.g,ax,y,tint);
                    else NavigationHud.pointer(l.g,ax,y,Math.atan2(side,c.velocity.dot(view.up())),tint);
                    l.reserve(ax-6,y-6,13,13);
                }
            }
            if(enabled("motion_trails") && c.velocity.lengthSqr()>.026){
                for(int i=1;i<=6;i++){
                    var tail=d.subtract(c.velocity.scale(i*(c.shot?.16:.65)));
                    double depth=tail.dot(view.front());
                    if(depth<.1)break;
                    int tx=view.x(tail,depth),ty=view.y(tail,depth);
                    if(l.clear(tx,ty,2,2))l.g.box(tx,ty,2,2,(195-25*i)<<24|tint&0xffffff);
                }
            }
        }
    }
    private static void alert(Paint g,int x,int y,int tint){
        g.box(x-2,y-5,5,8,DARK);g.box(x-2,y+2,5,4,DARK);
        g.box(x-1,y-4,3,6,tint);g.box(x-1,y+3,3,2,tint);
    }
    private static boolean edge(HudLayout l,double angle,Contact c,int tint,float partial){
        double sx=Math.sin(angle),sy=-Math.cos(angle);
        double r=Math.min((l.width*.5-17)/Math.abs(sx),(l.height*.5-17)/Math.abs(sy));
        boolean side=Math.abs(r*sx)>=l.width*.5-17.01;
        // Slide past instrument panels without changing the bearing of the pointer.
        for(int attempt=0;attempt<=32;attempt++){
            int slide=attempt<=16?0:((attempt-15)/2)*12*(attempt%2==0?1:-1);
            double inset=slide==0?r-attempt*6:r;
            if(inset<28)continue;
            int x=l.width/2+(int)Math.round(inset*sx)+(side?0:slide);
            int y=l.height/2+(int)Math.round(inset*sy)+(side?slide:0);
            if(!l.clear(x-11,y-11,23,23))continue;
            l.reserve(x-11,y-11,23,23);
            var g=l.g;
            g.box(x-7,y-5,15,11,GRAPHITE);g.box(x-5,y-7,11,2,GRAPHITE);g.box(x-5,y+6,11,2,GRAPHITE);
            if(c.shot){
                g.box(x-4,y-1,9,3,tint);g.box(x-1,y-4,3,9,tint);
                g.box(x-2,y-2,5,5,tint);g.box(x-1,y-1,3,3,DARK);
            }else alert(g,x,y,tint);
            int alpha=(int)(155+75*c.urgency+24*Math.sin((tick%20+partial)*Math.PI*.4));
            for(int a=-5;a<=5;a++){
                int radius=10-Math.abs(a)/2;
                int px=x+(int)Math.round(radius*sx-a*sy),py=y+(int)Math.round(radius*sy+a*sx);
                g.box(px-1,py-1,3,3,DARK);
            }
            for(int a=-5;a<=5;a++){
                int radius=10-Math.abs(a)/2;
                g.box(x+(int)Math.round(radius*sx-a*sy),y+(int)Math.round(radius*sy+a*sx),1,1,alpha<<24|tint&0xffffff);
            }
            return true;
        }
        return false;
    }
}
