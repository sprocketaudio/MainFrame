package net.sprocketgames.mainframe.wear;

import net.minecraft.client.Minecraft;
import static net.sprocketgames.mainframe.wear.VisorArt.*;
import static net.sprocketgames.mainframe.wear.VisorClient.*;

final class ThreatHud {
    static Threats.Live live;
    private static int received;
    private static String mutationNames="";

    static void receive(String data){
        var player=Minecraft.getInstance().player;
        if(player==null)return;
        live=FieldNotes.JSON.fromJson(data,Threats.Live.class);
        mutationNames=live.variants().isEmpty()?"":java.util.Arrays.stream(live.variants().split(", "))
                .map(Records::variantName).collect(java.util.stream.Collectors.joining(", "));
        received=player.tickCount;
    }
    private static String number(double n){
        return n==Math.round(n)?Long.toString(Math.round(n)):Double.toString(Math.round(n*10)/10.);
    }
    private static int fade(int rgb,int alpha){return alpha<<24 | rgb&0xffffff;}
    static void draw(HudLayout layout,Minecraft mc,float partial){
        var t=live;
        if(t==null)return;
        int age=mc.player.tickCount-received;
        boolean scanning=t.progress()<40;
        if(age<0 || age>=(scanning?6:16)){live=null;return;}
        var mob=mc.level.getEntity(t.entity());
        if(mob==null || !mob.isAlive() || mob.isInvisibleTo(mc.player))return;
        var view=layout.view;
        var d=mob.getPosition(partial).add(0,mob.getBbHeight()*.5,0).subtract(view.eye());
        double z=d.dot(view.front());
        if(z<.1 || !mc.player.hasLineOfSight(mob))return;
        int cx=view.x(d,z),cy=view.y(d,z);
        var g=layout.g;
        layout.startMaterials();
        if(scanning){
            double progress=Math.min(.99,(t.progress()+age+partial)/40.);
            int rx=Math.clamp((int)(view.scale()*mob.getBbWidth()*.55/z),7,layout.width/3);
            int ry=Math.clamp((int)(view.scale()*mob.getBbHeight()*.55/z),8,layout.height/3);
            layout.brackets(cx,cy,rx,ry,GOLD);
            int y=cy-ry+(int)(progress*2*ry);
            for(int x=cx-rx;x<cx+rx;x+=5)g.box(x,y,3,1,0xcaffc675);
            Overlay.scanPanel(layout,layout.materialWidth(),"skull",tr("analysing")+" "+(int)(100*progress)+"%",progress,GOLD);
            return;
        }
        int alpha=Math.min(255,(16-age)*32);
        int text=fade(INK,alpha),amber=fade(GOLD,alpha);
        boolean hp=enabled("health"),armour=enabled("threat_armour"),attack=enabled("threat_attack") && t.attack()>=0;
        boolean focus=enabled("threat_focus") && t.targeting();
        String kind=enabled("threat_class") && !t.kind().isEmpty()?tr("kind."+t.kind()):"";
        String status=focus?tr("targeting"):kind;
        String effects=enabled("threat_effects")?t.effects():"",variants=enabled("threat_variants")?mutationNames:"";
        int width=Math.min(156,layout.width-12),x=layout.width-width-6;
        int h=17+(hp?16:0)+(armour||attack?11:0)+(status.isEmpty()?0:11)+(effects.isEmpty()?0:11)+(variants.isEmpty()?0:11);
        int y=layout.panel(true,width,h,fade(focus?DANGER:AQUA,alpha));
        if(y<0)return;
        VisorArt.icon(g,"skull",x+4,y+2,fade(focus?DANGER:AQUA,alpha));
        g.shadow(x+18,y+4,fit(t.name(),width-23),text);
        y+=16;
        if(!status.isEmpty()){g.shadow(x+5,y,fit(status,width-10),focus?fade(DANGER,alpha):fade(QUIET,alpha));y+=11;}
        if(hp){
            int tint=(t.exceptional()&1)!=0?amber:fade(AQUA,alpha);
            g.shadow(x+5,y,number(t.hp())+" / "+number(t.max())+" HP",tint);
            bar(g,x+5,y+10,width-10,t.hp()/Math.max(1,t.max()),tint);
            y+=16;
        }
        if(armour)g.shadow(x+5,y,tr("database.armour")+" "+t.armour(),(t.exceptional()&2)!=0?amber:text);
        if(attack)g.shadow(x+(armour?width/2:5),y,tr("attack_short")+" "+number(t.attack()),(t.exceptional()&4)!=0?amber:text);
        if(armour||attack)y+=11;
        if(!variants.isEmpty()){g.shadow(x+5,y,fit(variants,width-10),amber);y+=11;}
        if(!effects.isEmpty())g.shadow(x+5,y,fit(effects,width-10),fade(VIOLET,alpha));
    }
}
