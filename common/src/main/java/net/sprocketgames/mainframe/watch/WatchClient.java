package net.sprocketgames.mainframe.watch;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

public final class WatchClient {
    private WatchClient(){}
    private static final Map<Integer,Wrist> wrists=new HashMap<>();
    private static boolean inspecting;
    private static int heartbeat;
    static int page;
    static long boot;
    static WatchService.Display screen;
    private static long now(){return System.nanoTime()/1_000_000;}
    private static final class Wrist {
        boolean powered,up;
        long changed;
        float initial;
        float progress(long time){
            float travel=Math.min(1f,Math.max(0,time-changed)/410f);
            return Math.clamp(initial+(up?travel:-travel),0f,1f);
        }
        void move(boolean target){
            if(up==target)return;
            long t=now();
            initial=progress(t);changed=t;up=target;
        }
    }
    static void pose(WatchService.Pose p){
        var local=Minecraft.getInstance().player;
        boolean own=local!=null && local.getId()==p.entity();
        if(!p.worn()){
            wrists.remove(p.entity());
            if(own)reset();
            return;
        }
        var wrist=wrists.computeIfAbsent(p.entity(),i->new Wrist());
        wrist.powered=p.powered();
        if(!own)wrist.move(p.raised());
    }
    static void display(WatchService.Display data){
        if(!inspecting)return;
        if(data.boot())boot=now();
        screen=data;
    }
    static boolean powered(int id){var wrist=wrists.get(id);return wrist!=null && wrist.powered;}
    public static boolean worn(int id){return wrists.containsKey(id);}
    public static boolean inspecting(){return inspecting;}
    public static float raise(int id){
        var wrist=wrists.get(id);
        if(wrist==null)return 0;
        float t=wrist.progress(now());
        return t*t*(3-2*t);
    }
    private static void reset(){
        inspecting=false;screen=null;page=0;boot=0;heartbeat=0;
    }
    private static void inspect(boolean open){
        var mc=Minecraft.getInstance();
        if(mc.player==null || inspecting==open)return;
        var wrist=wrists.get(mc.player.getId());
        if(wrist==null || open && (mc.player.isUsingItem() || mc.player.isSleeping() || mc.player.isSpectator()))return;
        inspecting=open;
        wrist.move(open);
        if(open){screen=null;page=0;heartbeat=0;}
        WatchInput.request(open);
    }
    public static void install(IEventBus bus){
        WatchArms.install(bus);
        Wheel.install(bus);
        var events=NeoForge.EVENT_BUS;
        bus.addListener((RegisterKeyMappingsEvent event)->{
            var key=WatchInput.key();event.register(key);
            events.addListener((ClientTickEvent.Post tick)->{
                var mc=Minecraft.getInstance();
                while(key.consumeClick())if(mc.screen==null)inspect(!inspecting);
                if(!inspecting)return;
                if(mc.player==null || mc.level==null){reset();return;}
                if(mc.screen!=null || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown()
                        || !mc.player.isAlive() || mc.player.isSleeping() || mc.player.isUsingItem()
                        || mc.player.isSpectator() || mc.getCameraEntity()!=mc.player)inspect(false);
                else if(++heartbeat>=30){WatchInput.request(true);heartbeat=0;}
            });
        });
        events.addListener((InputEvent.InteractionKeyMappingTriggered event)->{
            if(inspecting && (event.isAttack() || event.isUseItem()))inspect(false);
        });
        events.addListener((ScreenEvent.Opening event)->{
            if(inspecting && event.getNewScreen() instanceof PauseScreen){
                event.setCanceled(true);inspect(false);
            }
        });
        events.addListener(EventPriority.HIGHEST,(InputEvent.MouseScrollingEvent event)->{
            if(!inspecting || event.getScrollDeltaY()==0 || Minecraft.getInstance().screen!=null)return;
            if(screen!=null){
                page=1-page;
            }
            event.setCanceled(true);
        });
        events.addListener((EntityLeaveLevelEvent event)->{
            if(event.getEntity() instanceof Player player && player.level()==Minecraft.getInstance().level){
                wrists.remove(player.getId());
                if(player==Minecraft.getInstance().player)reset();
            }
        });
        events.addListener((ClientPlayerNetworkEvent.LoggingOut event)->{wrists.clear();reset();});
    }
}
