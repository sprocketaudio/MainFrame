package net.sprocketgames.mainframe.hardware.power;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

@EventBusSubscriber(modid="mainframe",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
final class SteamRendering {
    @SubscribeEvent static void register(RegisterClientExtensionsEvent event){
        event.registerFluidType(new IClientFluidTypeExtensions(){
            @Override public ResourceLocation getStillTexture(){return ResourceLocation.fromNamespaceAndPath("mainframe","block/steam_still");}
            @Override public ResourceLocation getFlowingTexture(){return ResourceLocation.fromNamespaceAndPath("mainframe","block/steam_flow");}
        },SteamFluid.TYPE.get());
        event.registerFluidType(new IClientFluidTypeExtensions(){
            @Override public ResourceLocation getStillTexture(){return ResourceLocation.fromNamespaceAndPath("mainframe","block/synaptic_fluid");}
            @Override public ResourceLocation getFlowingTexture(){return ResourceLocation.fromNamespaceAndPath("mainframe","block/synaptic_fluid");}
        },SteamFluid.SYNAPTIC_TYPE.get());
    }
}
