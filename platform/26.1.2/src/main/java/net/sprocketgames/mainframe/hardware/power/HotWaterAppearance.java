package net.sprocketgames.mainframe.hardware.power;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
final class HotWaterAppearance {
    @SubscribeEvent static void models(RegisterFluidModelsEvent event){
        var model=new FluidModel.Unbaked(new Material(Identifier.withDefaultNamespace("block/water_still")),
                new Material(Identifier.withDefaultNamespace("block/water_flow")),null,net.neoforged.neoforge.client.fluid.FluidTintSources.water(),null);
        event.register(model,HotWater.STILL,HotWater.FLOWING);
    }
    @SubscribeEvent static void waterTint(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.BlockTintSources event){
        var pipe=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("mainframe","coolant_pipe"));
        event.register(java.util.List.of(net.neoforged.neoforge.client.fluid.FluidTintSources.water()),
                pipe,PowerRegistration.GLASS.get(),PowerRegistration.SECTION.get());
    }

}
