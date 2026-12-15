package net.sprocketgames.mainframe.manufacturing;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
final class ProductionCatalogueClient {
    @SubscribeEvent
    static void disconnected(ClientPlayerNetworkEvent.LoggingOut event){
        MaterialRouteSync.clearClient();
        ProductionCatalogue.clearClient();
    }
}
