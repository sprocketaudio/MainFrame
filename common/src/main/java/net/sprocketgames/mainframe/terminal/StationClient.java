package net.sprocketgames.mainframe.terminal;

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
    static void openGuide() {
        var game=Minecraft.getInstance();
        if(game.player==null || game.level==null)return;
        var providers=java.util.stream.Stream.of("ae2","create","mekanism")
                .filter(StationPlatform::provider).toList();
        var world=UUID.nameUUIDFromBytes("mainframe:portable-guide".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        game.setScreen(new StationScreen(StationView.guide(game.player.getUUID(),world,providers)));
    }
    static void receive(String json) {
        receive(new StationPacket.View(json));
    }
    static void production(StationPacket.Production packet) {
        if(Minecraft.getInstance().screen instanceof StationScreen screen && screen.session().equals(packet.session()))
            screen.refreshProduction(StationRoom.JSON.fromJson(packet.json(),ProductionView.class));
    }
    static void floppySlots(StationPacket.FloppySlots packet){
        if(Minecraft.getInstance().screen instanceof StationScreen screen && screen.session().equals(packet.session()))
            screen.refreshFloppySlots(packet);
    }
    static void loggerSources(StationPacket.LoggerSources packet){
        if(Minecraft.getInstance().screen instanceof StationScreen screen && screen.session().equals(packet.session()))
            screen.loggerSources(packet.reset(),packet.done(),packet.sources());
    }
    static void machineSlots(StationPacket.MachineSlots packet){
        if(Minecraft.getInstance().screen instanceof StationScreen screen && screen.session().equals(packet.session()))
            screen.refreshMachineSlots(packet);
    }
    static void receive(StationPacket.View packet) {
        String json=packet.json();
        var game = Minecraft.getInstance();
        if (json.isEmpty()) {
            if (game.screen instanceof StationScreen) game.setScreen(null);
            return;
        }
        var view = StationRoom.JSON.fromJson(json,StationView.class);
        if (view.session().equals(lastClosed)) return;
        if (game.screen instanceof StationScreen screen && screen.session().equals(view.session())) screen.refresh(view,packet.windowRequest());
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
