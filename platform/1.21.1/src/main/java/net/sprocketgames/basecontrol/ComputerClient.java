package net.sprocketgames.basecontrol;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = BaseControl.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class ComputerClient {
    @SubscribeEvent static void screens(RegisterMenuScreensEvent event) {
        event.register(BaseControl.MENU.get(), ComputerScreen::new);
    }
}
