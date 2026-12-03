package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.*;
import net.neoforged.neoforge.registries.*;

public final class HotWater {
    private static final DeferredRegister<FluidType> TYPES=DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES,"mainframe");
    private static final DeferredRegister<Fluid> FLUIDS=DeferredRegister.create(Registries.FLUID,"mainframe");
    public static final DeferredHolder<FluidType,FluidType> TYPE=TYPES.register("hot_water",()->new FluidType(FluidType.Properties.create().temperature(343)));
    public static final DeferredHolder<Fluid,BaseFlowingFluid.Source> STILL=FLUIDS.register("hot_water",()->new BaseFlowingFluid.Source(properties()));
    public static final DeferredHolder<Fluid,BaseFlowingFluid.Flowing> FLOWING=FLUIDS.register("flowing_hot_water",()->new BaseFlowingFluid.Flowing(properties()));
    private static BaseFlowingFluid.Properties properties(){return new BaseFlowingFluid.Properties(TYPE,STILL,FLOWING);}
    static void install(IEventBus bus){TYPES.register(bus);FLUIDS.register(bus);}
    private HotWater(){}
}
