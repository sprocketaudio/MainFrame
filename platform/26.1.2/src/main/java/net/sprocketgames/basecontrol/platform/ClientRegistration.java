package net.sprocketgames.basecontrol.platform;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid="basecontrol", value=Dist.CLIENT)
public final class ClientRegistration {
    private ClientRegistration() {}
    @SubscribeEvent static void screens(RegisterMenuScreensEvent event) {
        event.register(BaseControl.MENU.get(),ComputerScreen::new);
    }
}
