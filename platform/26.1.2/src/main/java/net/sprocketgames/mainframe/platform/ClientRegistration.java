package net.sprocketgames.mainframe.platform;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.sprocketgames.mainframe.hardware.GuideAccess;

@EventBusSubscriber(modid="mainframe", value=Dist.CLIENT)
public final class ClientRegistration {
    private ClientRegistration() {}
    @SubscribeEvent static void audio(net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent event) {
        net.sprocketgames.mainframe.audio.MachineryClient.soundEngineLoaded();
    }
    @SubscribeEvent static void reload(net.neoforged.neoforge.client.event.AddClientReloadListenersEvent event) {
        event.addListener(net.minecraft.resources.Identifier.fromNamespaceAndPath("mainframe","help_cache"),
                (net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager ->
                        net.sprocketgames.mainframe.terminal.HelpStartup.resourcesReloaded());
    }
    @SubscribeEvent static void keys(RegisterKeyMappingsEvent event) {
        GuideAccess.register(event);
    }
    @SubscribeEvent static void screens(RegisterMenuScreensEvent event) {
        event.register(net.sprocketgames.mainframe.hardware.charge.ChargingMenu.TYPE.get(),
                net.sprocketgames.mainframe.hardware.charge.ChargingScreen::new);
        event.register(net.sprocketgames.mainframe.terminal.PairingMenu.TYPE.get(),
                net.sprocketgames.mainframe.terminal.PairingScreen::new);
        event.register(net.sprocketgames.mainframe.software.SoftwareBayMenu.TYPE.get(),
                net.sprocketgames.mainframe.software.SoftwareBayScreen::new);
        event.register(net.sprocketgames.mainframe.watch.AugmentMenu.TYPE.get(),
                net.sprocketgames.mainframe.watch.AugmentScreen::new);
        event.register(net.sprocketgames.mainframe.hardware.HardwareMenu.TYPE.get(),
                net.sprocketgames.mainframe.hardware.HardwareScreen::new);
        event.register(net.sprocketgames.mainframe.hardware.power.PowerRegistration.FUEL_MENU.get(),
                net.sprocketgames.mainframe.hardware.power.BoilerScreen::new);
        event.register(Mainframe.MENU.get(),ComputerScreen::new);
    }
}
