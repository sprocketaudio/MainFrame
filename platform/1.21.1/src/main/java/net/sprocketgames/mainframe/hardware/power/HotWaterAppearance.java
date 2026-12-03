package net.sprocketgames.mainframe.hardware.power;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.extensions.common.*;

@EventBusSubscriber(modid="mainframe",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
final class HotWaterAppearance {
    @SubscribeEvent static void models(RegisterClientExtensionsEvent event){
        event.registerFluidType(new IClientFluidTypeExtensions(){
            public int getTintColor(){return 0xff3f76e4;}
            public ResourceLocation getStillTexture(){return ResourceLocation.withDefaultNamespace("block/water_still");}
            public ResourceLocation getFlowingTexture(){return ResourceLocation.withDefaultNamespace("block/water_flow");}
        },HotWater.TYPE.get());
    }
    @SubscribeEvent static void waterTint(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Block event){
        var fluid=net.minecraft.world.level.material.Fluids.WATER;
        var pipe=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("mainframe","coolant_pipe"));
        event.register((state,world,pos,index)->world==null || pos==null?0xff3f76e4:
                IClientFluidTypeExtensions.of(fluid).getTintColor(fluid.defaultFluidState(),world,pos),
                pipe,PowerRegistration.GLASS.get(),PowerRegistration.SECTION.get());
    }
    @SubscribeEvent static void inventoryTint(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Item event){
        event.register((stack,index)->0xff3f76e4,PowerRegistration.GLASS.get());
    }
}
