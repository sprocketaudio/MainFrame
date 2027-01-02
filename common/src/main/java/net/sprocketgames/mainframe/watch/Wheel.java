package net.sprocketgames.mainframe.watch;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;

public abstract class Wheel extends Screen {
    private static final int MINT=0xff92eed9, TEXT=0xffeef8f5, DIM=0xffaac6c3, AMBER=0xffffc36b;
    private static final String[] MODES={"context","always","hidden"};
    private static final ModConfigSpec.Builder prefs=new ModConfigSpec.Builder();
    private static final ModConfigSpec.IntValue mode=prefs.comment("Ability HUD: 0 contextual, 1 always visible, 2 hidden.").defineInRange("hud",1,0,2);
    private static final ModConfigSpec.BooleanValue reduced=prefs.define("reducedEffects",false);
    private static final ModConfigSpec config=prefs.build();
    static KeyMapping binding;
    private static long flashEnd,showUntil,closing;
    private static Ability flashIcon;
    static int flashTint;
    private static Wheel fading;
    private static boolean heldWheel;
    private static final Ability[] previousSlot=new Ability[3];
    private static final boolean[] wasCooling=new boolean[3];
    private static final long[] readyAt=new long[3];
    private final boolean radial;
    private final Screen previous;
    private int selected=-1;
    private Vec3 target;
    private long started;
    private static boolean entering;
    static long now(){return System.nanoTime()/1_000_000;}
    static String tr(String key){return Component.translatable("mainframe.watch."+key).getString();}
    public static boolean reduced(){return reduced.get();}
    public static boolean inSettings(){return entering;}
    public static void settings(){
        var mc=Minecraft.getInstance();
        Abilities.pads=new Abilities.Pads(java.util.List.of(),"");
        Abilities.choose(new java.util.UUID(0,0));
        entering=true;
        try{mc.setScreen(new WatchPanel(false,mc.screen));}
        finally{entering=false;}
    }
    static Ability flashing(int id){
        var p=Minecraft.getInstance().player;
        return p!=null && p.getId()==id && now()<flashEnd?flashIcon:null;
    }
    static int effectTint(Ability ability){
        return switch(ability){
            case BLINK -> MINT;
            case RECALL -> 0xffffb35c;
            case DISCHARGE -> 0xffc3aaff;
            case RECOVERY -> 0xff95e78b;
            case TEMPORAL_ACCELERATION -> 0xff9bd3ff;
            case EXTENDED_REACH -> 0xfff3f7ad;
        };
    }
    public static void flash(Ability a){
        flashIcon=a;flashTint=effectTint(a);flashEnd=now()+600;showUntil=now()+3300;
    }
    public static Ability selection(){
        return Minecraft.getInstance().screen instanceof Wheel w && w.selected>=0?Abilities.slot(w.selected):null;
    }
    public static Vec3 target(){return Minecraft.getInstance().screen instanceof Wheel w?w.target:null;}
    static void install(IEventBus bus){
        ModList.get().getModContainerById("mainframe").orElseThrow().registerConfig(ModConfig.Type.CLIENT,config,"mainframe-framebit.toml");
        WatchPanel.install();
        bus.addListener((RegisterKeyMappingsEvent e)->{
            binding=WatchInput.binding("wheel",org.lwjgl.glfw.GLFW.GLFW_KEY_B);
            e.register(binding);
            KeyMapping[] keys=new KeyMapping[3];
            boolean[] held=new boolean[3];
            for(int i=0;i<3;i++)e.register(keys[i]=WatchInput.binding(Integer.toString(i+1),-1));
            NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post tick)->{
                var mc=Minecraft.getInstance();
                boolean worn=mc.player!=null && mc.player.isAlive() && !mc.player.isSpectator() && Abilities.worn();
                if(!worn || now()-closing>110)fading=null;
                boolean pressed=false;
                while(binding.consumeClick())pressed=true;
                if(pressed && !heldWheel && worn && mc.screen==null && binding.isDown())
                    mc.setScreen(new WatchPanel(true,null));
                heldWheel=binding.isDown();
                for(int i=0;i<3;i++){
                    boolean press=false;
                    while(keys[i].consumeClick())press=true;
                    if(press && !held[i] && worn && mc.screen==null && Abilities.slot(i)!=null)use(i);
                    held[i]=keys[i].isDown();
                    int left=worn?Abilities.remaining(i):0;
                    Ability slot=worn?Abilities.slot(i):null;
                    boolean cooling=slot!=null && left>0;
                    if(slot==null || previousSlot[i]!=slot || cooling)readyAt[i]=0;
                    else if(wasCooling[i] && "Ready".equals(Abilities.status(i))){
                        readyAt[i]=now();
                        showUntil=readyAt[i]+1700;
                    }
                    previousSlot[i]=slot;
                    wasCooling[i]=cooling;
                }
            });
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->{
            Abilities.clear();fading=null;flashEnd=showUntil=0;
        });
    }
    private static void use(int i){showUntil=now()+2400;Abilities.activate(i);}
    Wheel(boolean wheel,Screen previous){
        super(Component.translatable(wheel?"key.mainframe.watch.wheel":"mainframe.watch.settings"));
        this.previous=previous;radial=wheel;
    }
    @Override protected void init(){started=now();fading=null;}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){
        if(radial){closing=now();fading=this;}
        minecraft.setScreen(previous);
    }
    @Override public void tick(){
        if(radial){
            if(!Abilities.worn() || !minecraft.isWindowActive()){onClose();return;}
            preview();
        }
    }
    private void preview(){
        Ability a=selection();
        target=(a==Ability.BLINK || a==Ability.DISCHARGE)?Abilities.preview(minecraft.player,a):null;
    }
    void select(int i){selected=i;preview();}
    @Override public void mouseMoved(double x,double y){
        if(!radial)return;
        double dx=x-width*.5,dy=y-height*.5;
        int i=dx*dx+dy*dy<225?-1:sector(dx,dy);
        if(i!=selected)select(i);
    }
    boolean release(boolean matches){
        if(!radial || !matches)return false;
        if(selected>=0 && Abilities.worn() && Abilities.slot(selected)!=null && minecraft.isWindowActive())use(selected);
        onClose();return true;
    }
    static String state(int i){
        if(Abilities.slot(i)==null)return tr("empty");
        int t=Abilities.remaining(i);
        return t>0?(Abilities.active(i)?tr("state.active")+" ":"")+((t+19)/20)+"s":
                tr("state."+Abilities.status(i).toLowerCase(java.util.Locale.ROOT).replace(' ','_'));
    }
    static int statusColour(int i){
        return Abilities.active(i)?0xff95e78b:Abilities.slot(i)==null?DIM:
                "Ready".equals(Abilities.status(i))?MINT:AMBER;
    }
    interface Paint {
        void rect(int x,int y,int w,int h,int c);
        void label(String text,int x,int y,int c);
        default void centre(String text,int x,int y,int c){
            label(text,x-Minecraft.getInstance().font.width(text)/2,y,c);
        }
        default void frame(int x,int y,int w,int h,int c){
            rect(x,y,w,1,c);rect(x,y+h-1,w,1,c);rect(x,y+1,1,h-2,c);rect(x+w-1,y+1,1,h-2,c);
        }
        default void abilityIcon(int slot,int cx,int cy,int scale,double opacity){
            Ability a=Abilities.slot(slot);
            if(a==null){frame(cx-5,cy-5,11,11,fade(DIM,opacity));return;}
            String[] rows=Augments.icon(a);
            int tint=Augments.tint(a);
            boolean active=Abilities.active(slot);
            int left=Abilities.remaining(slot);
            // Timed effects report their remaining duration while the cooldown
            // runs concurrently. Toggles have no timed recovery.
            if(active)left=a.duration()==0?0:Math.max(0,left+20*(a.cooldown()-a.duration()));
            boolean coolingDown=left>0;
            int first=0,last=rows.length-1;
            while(rows[first].indexOf('X')<0)first++;
            while(rows[last].indexOf('X')<0)last--;
            double height=(last-first+1)*scale;
            double boundary=coolingDown?height*left/Math.max(1,20L*a.cooldown()):0;
            double pulse=reduced() || readyAt[slot]==0?0:Math.clamp(1-(now()-readyAt[slot])/400d,0,1);
            if(!active && !coolingDown && !"Ready".equals(Abilities.status(slot)))opacity*=.52;
            int lit=blend(tint,0xffffffff,pulse);
            int grey=blend(0xff839498,tint,.08);
            for(int y=first;y<=last;y++)for(int x=0;x<12;x++){
                if(rows[y].charAt(x)!='X')continue;
                int px=cx+(x-6)*scale,py=cy+(y-6)*scale;
                if(!coolingDown)rect(px,py,scale,scale,fade(lit,opacity));
                else for(int dy=0;dy<scale;dy++){
                    // Mix just the row crossed by the rising colour front.
                    double fill=Math.clamp((y-first)*scale+dy+1-boundary,0,1);
                    rect(px,py+dy,scale,1,fade(blend(grey,tint,fill),opacity));
                }
            }
        }
    }
    private static int blend(int from,int to,double amount){
        int result=0xff000000;
        for(int shift=0;shift<=16;shift+=8){
            int a=(from>>>shift)&255,b=(to>>>shift)&255;
            result|=(int)Math.round(a+(b-a)*amount)<<shift;
        }
        return result;
    }
    private static int fade(int rgb,double a){
        return rgb&0xffffff | Math.clamp((long)((rgb>>>24)*a),0,255)<<24;
    }
    private static int sector(double x,double y){return y<-Math.abs(x)*.57735?0:x>0?1:2;}
    private record Strip(int x,int y,int w,int sector,boolean rim,boolean inner){}
    private static final List<Strip> strips=ring();
    private static int band(int x,int y){
        int a=Math.abs(x),b=Math.abs(y);
        int d=Math.max(Math.max(a,b),((a+b)*5+6)/7);
        if(d>85 || d<51 || y>0 && a<2 || Math.abs(y+a*.57735)<2)return -1;
        if(d==51)return sector(x,y)+6;
        return sector(x,y)+(d==85 || y>0 && a==2 || Math.abs(y+a*.57735)<3?3:0);
    }
    // Cache the three faceted sectors as horizontal pixel runs.
    private static List<Strip> ring(){
        var rows=new ArrayList<Strip>();
        for(int y=-85;y<=85;y++)for(int x=-85;x<=85;){
            int type=band(x,y),start=x++;
            while(x<=85 && band(x,y)==type)x++;
            if(type>=0)rows.add(new Strip(start,y,x-start,type%3,type>=3,type>=6));
        }
        return rows;
    }
    void draw(Paint g,int x,int y){
        if(radial)ring(g,Math.clamp((now()-started)/105d,0,1));
        else preferences(g,x,y);
    }
    private static final int[][] DIGITS={{2,6,2,2,7},{7,1,7,4,7},{7,1,7,1,7}};
    private static void slotNumber(Paint g,int slot,int x,int y,int colour){
        for(int row=0;row<5;row++)for(int col=0;col<3;col++)
            if((DIGITS[slot][row]&(4>>col))!=0)g.rect(x+col-1,y+row-2,1,1,colour);
    }
    private void ring(Paint g,double alpha){
        if(alpha<.05)return;
        int cx=width/2,cy=height/2;
        int pulse=(int)(now()/10%190)-95;
        for(var r:strips){
            boolean hot=selected==r.sector;
            int c=r.rim?(hot?0xffadffeb:0xff56817e):hot?0xef315c5c:0xe617292f;
            if(hot && !reduced() && Math.abs(r.y-pulse)<2)c=r.rim?TEXT:0xee426968;
            if(r.inner && Abilities.active(r.sector))c=MINT;
            g.rect(cx+r.x,cy+r.y,r.w,1,fade(c,alpha));
        }
        for(int i=0;i<3;i++){
            int side=i==0?0:i==1?1:-1;
            int x=cx+side*60,y=cy+(i==0?-68:35);
            if(i==selected){
                for(int k=0;k<3;k++){
                    int colour=fade(MINT,alpha*(.8-.21*k));
                    if(i==0)g.rect(cx-6+k*5,cy-83,3,1,colour);
                    else g.rect(cx+side*83,cy+16+k*5,1,3,colour);
                }
            }
            g.abilityIcon(i,x,y,2,alpha);
            slotNumber(g,i,i==0?x-25:x,i==0?y:y-21,fade(DIM,alpha*.75));
            int left=Abilities.remaining(i);
            if(left>0 && i!=selected){
                String time=((left+19)/20)+"s";
                g.centre(time,i==0?x+28:cx+side*43,i==0?y-4:cy+51,fade(statusColour(i),alpha));
            }
        }
        Ability a=selected<0?null:Abilities.slot(selected);
        boolean aiming=a==Ability.BLINK || a==Ability.DISCHARGE;
        String title=selected<0?tr("install"):a==null?tr("empty"):tr("ability."+a.id());
        boolean wrap=font.width(title)>68 && title.contains(" ");
        int top=wrap?35:26;
        int panel=fade(0xee17282d,alpha),rim=fade(0xff56817e,alpha);
        // Follow the inner bevel on long names and keep the crosshair clear.
        for(int y=top;y>11;y--){
            int half=Math.min(38,65-y);
            g.rect(cx-half,cy-y,2*half,1,y==top?rim:panel);
        }
        g.rect(cx-38,cy+11,76,15,panel);
        g.rect(cx-38,cy+25,76,1,rim);
        if(wrap){
            int split=title.indexOf(' ');
            g.centre(title.substring(0,split),cx,cy-31,fade(TEXT,alpha));
            title=title.substring(split+1);
        }
        g.centre(title,cx,cy-(wrap?21:22),fade(TEXT,alpha));
        String info=a==null?tr("cancel"):state(selected);
        int ink=a==null?DIM:statusColour(selected);
        if(aiming && info.equals(tr("state.ready"))){
            if(target==null){info=tr("invalid");ink=AMBER;}
            else info=Math.round(minecraft.player.position().distanceTo(target))+" m";
        }
        info=font.plainSubstrByWidth(info,72);
        g.centre(info,cx,cy+15,fade(ink,alpha));
    }

    static void hud(Paint g){
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.options.hideGui || mc.screen!=null || !Abilities.worn())return;
        if(fading!=null)fading.ring(g,1-(now()-closing)/105d);
        if(mode.get()==2)return;
        boolean any=false,active=false;
        for(int i=0;i<3;i++){
            any|=Abilities.slot(i)!=null;
            active|=Abilities.active(i);
        }
        if(!any)return;
        double visibility=mode.get()==1 || active?1:Math.min(1,(showUntil-now())/450d);
        if(visibility<.1)return;
        int width=mc.getWindow().getGuiScaledWidth();
        int start=width-67,y=mc.getWindow().getGuiScaledHeight()-(width<394?55:24);
        for(int i=0;i<3;i++){
            int x=start+i*21;
            int remaining=Abilities.remaining(i);
            boolean running=Abilities.active(i);
            g.rect(x,y,19,21,fade(0xe318292e,visibility));
            g.abilityIcon(i,x+9,y+10,1,visibility);
            if(running)g.frame(x,y,19,21,fade(MINT,visibility*.9));
            if(running && remaining>0){
                g.rect(x,y-10,19,10,fade(0xe318292e,visibility));
                g.centre(remaining>1980?((remaining+1199)/1200)+"m":((remaining+19)/20)+"s",x+9,y-9,fade(TEXT,visibility));
            }
        }
    }
    private static boolean inside(double x,double y,int left,int top,int w,int h){
        return x>=left && x<left+w && y>=top && y<top+h;
    }
    private int selectedPad(){
        var pads=Abilities.pads;
        for(int i=0;i<pads.choices().size();i++)if(pads.choices().get(i).id().toString().equals(pads.selected()))return i;
        return 0;
    }
    private int settingsHeight(){return Abilities.pads.choices().size()>1?106:80;}
    boolean click(double mx,double my){
        if(radial)return false;
        double x=mx-width/2+126,y=my-height/2+settingsHeight()/2;
        if(inside(x,y,232,4,15,13)){onClose();return true;}
        if(inside(x,y,126,27,116,17))mode.set((mode.get()+1)%3);
        else if(settingsHeight()>80 && inside(x,y,92,78,150,17)){
            var pads=Abilities.pads.choices();
            var pad=pads.get((selectedPad()+1)%pads.size());
            Abilities.choose(pad.id());
            Abilities.pads=new Abilities.Pads(pads,pad.id().toString());
            return true;
        }
        else if(inside(x,y,10,54,232,16))reduced.set(!reduced());
        else return false;
        config.save();
        return true;
    }
    private void preferences(Paint g,int mx,int my){
        int h=settingsHeight(),x=width/2-126,y=height/2-h/2;
        
        g.rect(x,y,252,h,0xff223135);
        g.rect(x+1,y+1,250,19,0xff385e61);
        g.frame(x,y,252,h,0xff10191e);
        g.frame(x+1,y+1,250,h-2,0xff6e8785);
        g.rect(x+2,y+19,248,1,MINT);
        g.label(getTitle().getString(),x+8,y+7,TEXT);
        g.frame(x+232,y+4,15,13,inside(mx,my,x+232,y+4,15,13)?MINT:DIM);
        g.centre("X",x+239,y+7,TEXT);
        g.label(tr("mode"),x+10,y+32,TEXT);
        g.rect(x+126,y+27,116,17,inside(mx,my,x+126,y+27,116,17)?0xff446466:0xff34474a);
        g.frame(x+126,y+27,116,17,DIM);
        g.centre(tr(MODES[mode.get()]),x+184,y+32,TEXT);
        g.frame(x+10,y+55,12,12,inside(mx,my,x+10,y+54,232,16)?MINT:DIM);
        if(reduced()){
            for(int i=0;i<3;i++)g.rect(x+12+i,y+60+i,2,2,MINT);
            for(int i=0;i<5;i++)g.rect(x+14+i,y+62-i,2,2,MINT);
        }
        g.label(tr("reduce"),x+28,y+58,TEXT);
        if(h>80){
            g.label(tr("pad"),x+10,y+83,TEXT);
            g.rect(x+92,y+78,150,17,inside(mx,my,x+92,y+78,150,17)?0xff446466:0xff34474a);
            g.frame(x+92,y+78,150,17,DIM);
            var name=Abilities.pads.choices().get(selectedPad()).name();
            g.centre(font.plainSubstrByWidth(name,126),x+162,y+83,TEXT);
            g.label(">",x+231,y+83,MINT);
        }
    }
}
