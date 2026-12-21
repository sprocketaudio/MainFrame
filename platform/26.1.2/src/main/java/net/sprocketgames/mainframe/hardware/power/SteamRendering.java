package net.sprocketgames.mainframe.hardware.power;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
final class SteamRendering {
    @SubscribeEvent static void register(RegisterFluidModelsEvent event){
        event.register(new FluidModel.Unbaked(
                new Material(Identifier.fromNamespaceAndPath("mainframe","block/steam_still")),
                new Material(Identifier.fromNamespaceAndPath("mainframe","block/steam_flow")),null,null,null),SteamFluid.STEAM.get());
        event.register(new FluidModel.Unbaked(
                new Material(Identifier.fromNamespaceAndPath("mainframe","block/synaptic_fluid")),
                new Material(Identifier.fromNamespaceAndPath("mainframe","block/synaptic_fluid")),null,null,null),SteamFluid.SYNAPTIC.get());
    }
}
