package net.sprocketgames.mainframe;

import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import net.sprocketgames.mainframe.core.StarterRule.Reading;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Sided machine probes for the Minecraft 1.21.1 versions of Create and Mekanism. */
public final class MachineMeasurements {
    private MachineMeasurements() {}

    static void discover(ServerLevel level,BlockPos target,Direction face,UUID actor,Set<Input> inputs) {
        if (!AccessPolicy.allowed(level,target,actor)) return;
        if (ModList.get().isLoaded("create") && Create.shaft(level,target,face)) inputs.add(Input.CREATE_RPM);
        if (ModList.get().isLoaded("mekanism") && Mekanism.permits(level,target,actor)) {
            if (Mekanism.chemicals(level,target,face)!=null) inputs.addAll(java.util.EnumSet.of(Input.MEKANISM_CHEMICAL,Input.CHEMICAL_CAPACITY,Input.CHEMICAL_PERCENT));
            if (Mekanism.energy(level,target,face)!=null) inputs.add(Input.MEKANISM_JOULES);
        }
    }

    static boolean canAccessMachine(ServerLevel level,BlockPos target,UUID actor) {
        return !ModList.get().isLoaded("mekanism") || Mekanism.permits(level,target,actor);
    }
    static boolean hasChemicals(ServerLevel level,BlockPos target,Direction face) {
        return ModList.get().isLoaded("mekanism") && Mekanism.chemicals(level,target,face)!=null;
    }
    static String heldChemical(net.minecraft.world.item.ItemStack stack,UUID actor) {
        return actor!=null && ModList.get().isLoaded("mekanism") ? Mekanism.held(stack,actor) : null;
    }
    public static java.util.Set<net.minecraft.resources.ResourceLocation> chemicalKeys() {
        return ModList.get().isLoaded("mekanism")?Mekanism.keys():Set.of();
    }
    public static int chemicalId(net.minecraft.resources.ResourceLocation id) {
        return ModList.get().isLoaded("mekanism") ? Mekanism.numericId(id) : -1;
    }
    public static String chemicalName(int number) {
        return ModList.get().isLoaded("mekanism") ? Mekanism.name(number) : "";
    }

    static Reading read(ServerLevel level,BlockPos target,Direction face,UUID actor,Input input,String resource) {
        if (!AccessPolicy.allowed(level,target,actor)) return Reading.missing();
        if (input==Input.CREATE_RPM)
            return ModList.get().isLoaded("create") ? Create.read(level,target,face) : Reading.missing();
        if (!ModList.get().isLoaded("mekanism") || !Mekanism.permits(level,target,actor)) return Reading.missing();
        return Mekanism.read(level,target,face,input,resource);
    }

    private static final class Create {
        static boolean shaft(ServerLevel level,BlockPos target,Direction face) {
            var state=level.getBlockState(target);
            return state.getBlock() instanceof com.simibubi.create.content.kinetics.base.IRotate rotating
                    && rotating.hasShaftTowards(level,target,state,face)
                    && level.getBlockEntity(target) instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity;
        }
        static Reading read(ServerLevel level,BlockPos target,Direction face) {
            if (!shaft(level,target,face)) return Reading.missing();
            var kinetic=(com.simibubi.create.content.kinetics.base.KineticBlockEntity)level.getBlockEntity(target);
            float rpm=kinetic.getSpeed();
            return Float.isFinite(rpm) ? Reading.of(Math.round(Math.abs(rpm)),level.getGameTime()) : Reading.missing();
        }
    }

    private static final class Mekanism {
        static java.util.Set<net.minecraft.resources.ResourceLocation> keys() { return mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.keySet(); }
        static String held(net.minecraft.world.item.ItemStack stack,UUID actor) {
            if (!mekanism.api.security.IItemSecurityUtils.INSTANCE.canAccess(actor,stack,false)) return null;
            var h=stack.getCapability(mekanism.common.capabilities.Capabilities.CHEMICAL.item());
            if (h==null || h.getChemicalTanks()>256) return null;
            for (int i=0;i<h.getChemicalTanks();i++) {
                var chemical=h.getChemicalInTank(i);
                if (!chemical.isEmpty()) return chemical.getTypeRegistryName().toString();
            }
            return null;
        }
        static int numericId(net.minecraft.resources.ResourceLocation id) {
            var registry=mekanism.api.MekanismAPI.CHEMICAL_REGISTRY;
            return registry.getOptional(id).map(registry::getId).orElse(-1);
        }
        static String name(int number) {
            var registry=mekanism.api.MekanismAPI.CHEMICAL_REGISTRY;
            var chemical=registry.byId(number);
            return chemical==null ? "" : registry.getKey(chemical).toString();
        }
        static boolean permits(ServerLevel level,BlockPos target,UUID actor) {
            return actor!=null && mekanism.api.security.IBlockSecurityUtils.INSTANCE.canAccess(actor,level,target);
        }
        static mekanism.api.chemical.IChemicalHandler chemicals(ServerLevel level,BlockPos target,Direction face) {
            return level.getCapability(mekanism.common.capabilities.Capabilities.CHEMICAL.block(),target,face);
        }
        static mekanism.api.energy.IStrictEnergyHandler energy(ServerLevel level,BlockPos target,Direction face) {
            return level.getCapability(mekanism.common.capabilities.Capabilities.STRICT_ENERGY.block(),target,face);
        }
        static Reading read(ServerLevel level,BlockPos target,Direction face,Input input,String resource) {
            int tanks;
            java.util.function.IntToLongFunction stored;
            if (input.chemical()) {
                var handler=chemicals(level,target,face);
                if(handler==null || handler.getChemicalTanks()>256) return Reading.missing();
                var selected=resource.isEmpty()?null:mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.getOptional(net.minecraft.resources.ResourceLocation.parse(resource)).orElse(null);
                if(!resource.isEmpty() && selected==null) return Reading.missing();
                long amount=0,capacity=0;
                for(int i=0;i<handler.getChemicalTanks();i++) {
                    var content=handler.getChemicalInTank(i);
                    if(selected!=null && (content.isEmpty()? !handler.isValid(i,new mekanism.api.chemical.ChemicalStack(selected,1)):content.getChemical()!=selected)) continue;
                    long quantity=content.getAmount();
                    if(quantity<0 || amount>Long.MAX_VALUE-quantity) return Reading.missing();
                    amount+=quantity;
                    if(input!=Input.MEKANISM_CHEMICAL) {
                        long max=handler.getChemicalTankCapacity(i);
                        if(max<0 || capacity>Long.MAX_VALUE-max) return Reading.missing();
                        capacity+=max;
                    }
                }
                return Reading.storage(input,amount,capacity,level.getGameTime());
            } else {
                var handler=energy(level,target,face);
                if (handler==null) return Reading.missing();
                tanks=handler.getEnergyContainerCount();
                stored=handler::getEnergy;
            }
            if (tanks<=0 || tanks>256) return Reading.missing();
            long sum=0;
            for (int i=0;i<tanks;i++) {
                long n=stored.applyAsLong(i);
                if (n<0 || n>Long.MAX_VALUE-sum) return Reading.missing();
                sum+=n;
            }
            return Reading.of(sum,level.getGameTime());
        }
    }
}
