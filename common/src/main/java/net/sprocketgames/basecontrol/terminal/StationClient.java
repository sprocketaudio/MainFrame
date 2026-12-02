package net.sprocketgames.basecontrol.terminal;

import net.minecraft.client.Minecraft;
import java.util.UUID;

final class StationClient {
    private static UUID lastClosed;
    private static StationScreenBase suspended;
    private static java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientLevel> suspendedLevel;
    static void suspend(StationScreenBase screen){
        suspended=screen;
        suspendedLevel=new java.lang.ref.WeakReference<>(Minecraft.getInstance().level);
    }
    private StationClient() {}
    static void closed(UUID session) { lastClosed=session; }
    static void receive(String json) {
        var game = Minecraft.getInstance();
        if (json.isEmpty()) {
            if (game.screen instanceof StationScreen) game.setScreen(null);
            return;
        }
        var view = StationRoom.JSON.fromJson(json,StationView.class);
        if (view.session().equals(lastClosed)) return;
        if (game.screen instanceof StationScreen screen && screen.session().equals(view.session())) screen.refresh(view);
        else if(suspended!=null && suspendedLevel.get()==game.level && suspended.canResumeDisplay(view)){
            var screen=suspended;
            suspended=null;suspendedLevel=null;
            screen.resumeDisplay(view);
            game.setScreen(screen);
        }else{
            if(suspendedLevel!=null && suspendedLevel.get()!=game.level){suspended=null;suspendedLevel=null;}
            game.setScreen(new StationScreen(view));
        }
    }
}
