package net.sprocketgames.mainframe;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = Mainframe.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class ComputerClient {
    @SubscribeEvent static void screens(RegisterMenuScreensEvent event) {
        event.register(Mainframe.MENU.get(), ComputerScreen::new);
    }
}
