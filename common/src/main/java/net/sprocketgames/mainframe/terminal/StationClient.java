package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.Minecraft;
import java.util.UUID;

public final class StationClient {
    private static UUID lastClosed;
    private static java.lang.ref.WeakReference<StationScreenBase> childParent=new java.lang.ref.WeakReference<>(null);
    static void child(StationScreenBase parent){childParent=new java.lang.ref.WeakReference<>(parent);}
    static void returned(StationScreenBase parent){if(childParent.get()==parent)childParent.clear();}
    private static StationScreenBase suspended;
    private static java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientLevel> suspendedLevel;
    static void suspend(StationScreenBase screen){
        suspended=screen;
        suspendedLevel=new java.lang.ref.WeakReference<>(Minecraft.getInstance().level);
    }
    private StationClient() {}
    static boolean viewerInstalled;
    private static java.util.function.BooleanSupplier viewerFocus=()->false;
    public static void viewerFocus(java.util.function.BooleanSupplier focus){viewerFocus=focus;}
    static boolean viewerHasFocus(){return viewerFocus.getAsBoolean();}
    public static boolean preferJeiCheatStack(){
        var screen=Minecraft.getInstance().screen;
        var station=screen instanceof PhysicalScreen physical?physical.station:
                screen instanceof StationScreen desktop?desktop:null;
        return station!=null && station.dimsMachineBackground() && JeiCheatMode.enabled();
    }
    private static final class JeiCheatMode {
        private static final java.util.function.BooleanSupplier ENABLED=lookup();
        private static boolean enabled(){return ENABLED.getAsBoolean();}
        private static java.util.function.BooleanSupplier lookup(){
            try{
                var getter=Class.forName("mezz.jei.common.Internal").getMethod("getClientToggleState");
                var enabled=getter.getReturnType().getMethod("isCheatItemsEnabled");
                return ()->{
                    try{return Boolean.TRUE.equals(enabled.invoke(getter.invoke(null)));}
                    catch(ReflectiveOperationException | RuntimeException unavailable){return false;}
                };
            }catch(ReflectiveOperationException | LinkageError unavailable){
                return ()->false;
            }
        }
    }
    static boolean viewing(StationScreenBase screen){return childParent.get()==screen;}
    private static StationScreenBase current(){
        var screen=Minecraft.getInstance().screen;
        if(screen instanceof PhysicalScreen physical)return physical.station;
        return screen instanceof StationScreen desktop?desktop:childParent.get();
    }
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
    static void receiveOrders(OrderChannel.Update packet){
        if(Minecraft.getInstance().screen instanceof StationScreenBase screen && screen.session().equals(packet.ticket()))
            screen.receiveOrders(packet);
    }
    static void receive(String json) {
        receive(new StationPacket.View(json));
    }
    static void production(StationPacket.Production packet) {
        var screen=current();
        if(screen!=null && screen.session().equals(packet.session()))
            screen.refreshProduction(StationRoom.JSON.fromJson(packet.json(),ProductionView.class));
    }
    static void migration(StationPacket.Migration packet){
        var screen=current();
        if(screen!=null && screen.session().equals(packet.session()))
            screen.migration(packet,StationRoom.JSON.fromJson(packet.json(),
                    net.sprocketgames.mainframe.hardware.NotificationService.Upgrade.class));
    }
    static void floppySlots(StationPacket.FloppySlots packet){
        var screen=current();
        if(screen!=null && screen.session().equals(packet.session()))
            screen.refreshFloppySlots(packet);
    }
    static void loggerSources(StationPacket.LoggerSources packet){
        var screen=current();
        if(screen!=null && screen.session().equals(packet.session()))
            screen.loggerSources(packet.reset(),packet.done(),packet.sources());
    }
    static void machineSlots(StationPacket.MachineSlots packet){
        var screen=current();
        if(screen!=null && screen.session().equals(packet.session()))
            screen.refreshMachineSlots(packet);
    }
    static void machineWork(StationPacket.MachineWork packet){
        var screen=current();
        if(screen!=null && screen.session().equals(packet.session()))screen.refreshMachineWork(packet);
    }
    static void receive(StationPacket.View packet) {
        String json=packet.json();
        var game = Minecraft.getInstance();
        if (json.isEmpty()) {
            if(game.screen instanceof PhysicalScreen || game.screen instanceof StationScreen || childParent.get()!=null)game.setScreen(null);
            childParent.clear();
            return;
        }
        var view = StationRoom.JSON.fromJson(json,StationView.class);
        if (view.session().equals(lastClosed)) return;
        var parent=childParent.get();
        if(parent!=null && parent.session().equals(view.session())){
            parent.refresh(view,packet.windowRequest());
            return;
        }
        if (current()!=null && current().session().equals(view.session())) current().refresh(view,packet.windowRequest());
        else if(suspended!=null && suspendedLevel.get()==game.level && suspended.canResumeDisplay(view)){
            var screen=suspended;
            suspended=null;suspendedLevel=null;
            screen.resumeDisplay(view);
            game.setScreen(screen);
        }else{
            if(suspendedLevel!=null && suspendedLevel.get()!=game.level){suspended=null;suspendedLevel=null;}
            var desktop=new StationScreen(view);
            game.setScreen(viewerInstalled && desktop.physicalDetail()!=null
                    && java.util.Set.of("industrial_press","laser_fabricator","induction_furnace","mineral_extractor","material_synthesiser")
                        .contains(desktop.physicalDetail().machine().type())?new PhysicalScreen(desktop):desktop);
        }
    }
}
