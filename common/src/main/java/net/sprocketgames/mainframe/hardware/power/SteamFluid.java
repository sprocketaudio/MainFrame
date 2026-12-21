package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.sprocketgames.mainframe.core.CoolantReservoir;

/** Tank-only fluid. External transfers carry saturated vapour without superheat. */
public final class SteamFluid {
    private static final DeferredRegister<FluidType> TYPES=DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES,"mainframe");
    private static final DeferredRegister<Fluid> FLUIDS=DeferredRegister.create(Registries.FLUID,"mainframe");
    static final DeferredHolder<FluidType,FluidType> TYPE=TYPES.register("steam",()->new FluidType(
            FluidType.Properties.create().descriptionId("fluid.mainframe.steam")
                    .temperature((int)(CoolantReservoir.STEAM.freshTemperature()+273.15)).density(-100)
                    .canConvertToSource(false).canSwim(false).supportsBoating(false).canHydrate(false)));
    public static final DeferredHolder<Fluid,BaseFlowingFluid.Source> STEAM=FLUIDS.register("steam",SteamFluid::create);

    static final DeferredHolder<FluidType,FluidType> SYNAPTIC_TYPE=TYPES.register("synaptic_fluid",()->new FluidType(
            FluidType.Properties.create().descriptionId("fluid.mainframe.synaptic_fluid").lightLevel(7)
                    .canConvertToSource(false).canSwim(false).supportsBoating(false).canHydrate(false)));
    public static final DeferredHolder<Fluid,BaseFlowingFluid.Source> SYNAPTIC=FLUIDS.register("synaptic_fluid",SteamFluid::synaptic);
    private static BaseFlowingFluid.Source synaptic(){
        return new BaseFlowingFluid.Source(new BaseFlowingFluid.Properties(SYNAPTIC_TYPE,SYNAPTIC,SYNAPTIC));
    }

    private static BaseFlowingFluid.Source create(){
        return new BaseFlowingFluid.Source(new BaseFlowingFluid.Properties(TYPE,STEAM,STEAM));
    }
    static void install(IEventBus bus){TYPES.register(bus);FLUIDS.register(bus);}
    static Fluid of(CoolantReservoir tank){return tank.fluid().steam()?STEAM.get():Fluids.WATER;}
    static boolean accepts(ReservoirNetwork.Group group,Fluid fluid){
        return group!=null && (fluid==Fluids.WATER || fluid==STEAM.get()) && group.accepts(fluid==STEAM.get());
    }
    private SteamFluid(){}
}
