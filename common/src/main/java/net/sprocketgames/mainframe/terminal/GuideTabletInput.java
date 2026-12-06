package net.sprocketgames.mainframe.terminal;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;

/** Opens portable Help directly from the client's Use action. */
@EventBusSubscriber(modid="mainframe", value=Dist.CLIENT)
final class GuideTabletInput {
    private GuideTabletInput() {}

    @SubscribeEvent
    static void use(InputEvent.InteractionKeyMappingTriggered event) {
        if(!event.isUseItem())return;
        var client=Minecraft.getInstance();
        if(client.player==null || client.level==null || client.screen!=null
                || !client.player.getItemInHand(event.getHand()).is(StationPlatform.GUIDE_TABLET.get()))return;
        event.setSwingHand(false);
        event.setCanceled(true);
        StationClient.openGuide();
    }
}
