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
    @SubscribeEvent static void keys(RegisterKeyMappingsEvent event) {
        GuideAccess.register(event);
    }
    @SubscribeEvent static void screens(RegisterMenuScreensEvent event) {
        event.register(Mainframe.MENU.get(),ComputerScreen::new);
    }
}
