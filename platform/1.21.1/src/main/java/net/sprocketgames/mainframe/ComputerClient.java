package net.sprocketgames.mainframe;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.sprocketgames.mainframe.hardware.GuideAccess;

@EventBusSubscriber(modid = Mainframe.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class ComputerClient {
    @SubscribeEvent static void audio(net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent event) {
        net.sprocketgames.mainframe.audio.MachineryClient.soundEngineLoaded();
    }
    @SubscribeEvent static void reload(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager ->
                net.sprocketgames.mainframe.terminal.HelpStartup.resourcesReloaded());
    }
    @SubscribeEvent static void keys(RegisterKeyMappingsEvent event) {
        GuideAccess.register(event);
    }
    @SubscribeEvent static void screens(RegisterMenuScreensEvent event) {
        event.register(net.sprocketgames.mainframe.hardware.power.PowerRegistration.FUEL_MENU.get(),
                net.sprocketgames.mainframe.hardware.power.BoilerScreen::new);
        event.register(Mainframe.MENU.get(), ComputerScreen::new);
    }
}
