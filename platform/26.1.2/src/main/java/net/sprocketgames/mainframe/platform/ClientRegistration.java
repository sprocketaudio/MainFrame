package net.sprocketgames.mainframe.platform;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid="mainframe", value=Dist.CLIENT)
public final class ClientRegistration {
    private ClientRegistration() {}
    @SubscribeEvent static void screens(RegisterMenuScreensEvent event) {
        event.register(Mainframe.MENU.get(),ComputerScreen::new);
    }
}
