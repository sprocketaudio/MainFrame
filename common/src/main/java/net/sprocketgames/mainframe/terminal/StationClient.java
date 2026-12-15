package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.Minecraft;
import java.util.UUID;

public final class StationClient {
    private static UUID lastClosed;
    private static StationScreenBase suspended;
    private static java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientLevel> suspendedLevel;
    static void suspend(StationScreenBase screen){
        suspended=screen;
        suspendedLevel=new java.lang.ref.WeakReference<>(Minecraft.getInstance().level);
    }
    private StationClient() {}
    public static boolean receiveResourceInterface(net.sprocketgames.mainframe.runtime.PeripheralConfig.View view){
        if(!view.remote())return false;
        var screen=Minecraft.getInstance().screen;
        if(screen instanceof StationScreenBase station)return station.receiveResourceInterface(view);
        if(screen instanceof net.sprocketgames.mainframe.client.PeripheralConfigScreen)return false;
        if(view.open() && Minecraft.getInstance().getConnection()!=null)
            StationPlatform.sendInterface(new net.sprocketgames.mainframe.runtime.PeripheralConfig.Request(
                    view.session(),net.sprocketgames.mainframe.runtime.PeripheralConfig.Operation.CLOSE,0,""));
        return true;
    }
    static void closed(UUID session) { lastClosed=session; }
    static void openGuide() {
        var game=Minecraft.getInstance();
        if(game.player==null || game.level==null)return;
        var providers=java.util.stream.Stream.of("ae2","create","mekanism")
                .filter(StationPlatform::provider).toList();
        var world=UUID.nameUUIDFromBytes("mainframe:portable-guide".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        game.setScreen(new StationScreen(StationView.guide(game.player.getUUID(),world,providers)));
    }
    public static void openContextHelp(net.minecraft.client.gui.screens.Screen parent,String article) {
        var game=Minecraft.getInstance();
        if(game.player==null || game.level==null)return;
        var providers=java.util.stream.Stream.of("ae2","create","mekanism").filter(StationPlatform::provider).toList();
        var world=UUID.nameUUIDFromBytes("mainframe:portable-guide".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var screen=new StationScreen(StationView.guide(game.player.getUUID(),world,providers));
        screen.contextParent(parent);
        game.setScreen(screen);
        screen.contextArticle(article);
    }
    public static net.minecraft.client.gui.screens.Screen contextHelpParent(){
        var screen=Minecraft.getInstance().screen;
        return screen instanceof StationScreenBase station?station.contextParent():null;
    }
    static void receive(String json) {
        receive(new StationPacket.View(json));
    }
    static void production(StationPacket.Production packet) {
        if(Minecraft.getInstance().screen instanceof StationScreen screen && screen.session().equals(packet.session()))
            screen.refreshProduction(StationRoom.JSON.fromJson(packet.json(),ProductionView.class));
    }
    static void migration(StationPacket.Migration packet){
        if(Minecraft.getInstance().screen instanceof StationScreen screen && screen.session().equals(packet.session()))
            screen.migration(packet,StationRoom.JSON.fromJson(packet.json(),
                    net.sprocketgames.mainframe.hardware.NotificationService.Upgrade.class));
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
