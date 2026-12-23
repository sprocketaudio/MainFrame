package net.sprocketgames.mainframe.runtime;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.sprocketgames.mainframe.core.AddressBook;
import net.sprocketgames.mainframe.core.ThermalBalance;
import net.sprocketgames.mainframe.core.CoolantReservoir;

public final class NetworkConfig {
    private static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue ADVANCED_CPU,ADVANCED_RAM,ADVANCED_MEMORY_SLOTS,ADVANCED_VRAM_SLOTS;
    public static final ModConfigSpec.IntValue MACHINE_RECIPES;
    static final ModConfigSpec.IntValue ADDRESSES;
    private static final ControlRoomLimits.Settings CONTROL_ROOM;
    private static final ModConfigSpec.DoubleValue ambient, idleHeat, workHeat, natural, fin, contact, contactLimit, fluidFilm, processorMass, parallelMass, conductorMass, pipeMass, ordinaryContact, ordinaryLimit, structureMass, waterHeat, waterFilm, waterInlet;
    private static final ModConfigSpec.IntValue mbPerSection, circulationRate, reservePerPipe;
    static {
        var builder = new ModConfigSpec.Builder();
        ADDRESSES = builder.comment("Maximum number of devices a computer can have on its network.")
                .defineInRange("networkAddresses", 128, 1, AddressBook.MAXIMUM);
        MACHINE_RECIPES = builder.comment("Maximum configured recipes per manufacturing peripheral.").defineInRange("manufacturingRecipes",64,1,256);
        builder.push("advancedComputer");
        ADVANCED_CPU=builder.defineInRange("baseMips",8,2,16);
        ADVANCED_RAM=builder.defineInRange("baseRamMb",256,128,2048);
        ADVANCED_MEMORY_SLOTS=builder.defineInRange("ramSockets",2,0,2);
        ADVANCED_VRAM_SLOTS=builder.defineInRange("graphicsMemorySockets",2,0,2);
        builder.pop();
        net.sprocketgames.mainframe.watch.Ability.configure(builder);
        CONTROL_ROOM = new ControlRoomLimits.Settings(builder);
        builder.comment("Provisional thermal coefficients in gameplay heat units per tick.").push("cooling");
        var defaults=ThermalBalance.DEFAULT;
        ambient=builder.defineInRange("ambient",defaults.ambient(),-100.0,400.0);
        idleHeat=builder.defineInRange("idleHeat",defaults.idleHeat(),0.0,100.0);
        workHeat=builder.defineInRange("workHeat",defaults.workHeat(),0.0,100.0);
        natural=builder.defineInRange("natural",defaults.natural(),0.0,50.0);
        fin=builder.defineInRange("fin",defaults.fin(),0.0,50.0);
        contact=builder.defineInRange("contact",defaults.contact(),0.0,50.0);
        contactLimit=builder.defineInRange("contactLimit",defaults.contactLimit(),0.0,1000.0);
        fluidFilm=builder.defineInRange("fluidFilm",defaults.fluidFilm(),0.0,50.0);
        processorMass=builder.defineInRange("processorMass",defaults.processorMass(),0.01,1000.0);
        parallelMass=builder.defineInRange("parallelMass",defaults.parallelMass(),0.01,1000.0);
        conductorMass=builder.defineInRange("conductorMass",defaults.conductorMass(),0.01,1000.0);
        pipeMass=builder.defineInRange("pipeMass",defaults.pipeMass(),0.01,1000.0);
        ordinaryContact=builder.defineInRange("ordinaryContact",defaults.ordinaryContact(),0.0,50.0);
        ordinaryLimit=builder.defineInRange("ordinaryLimit",defaults.ordinaryLimit(),0.0,1000.0);
        structureMass=builder.defineInRange("structureMass",defaults.structureMass(),0.01,1000.0);
        waterHeat=builder.defineInRange("waterSpecificHeat",1.0,.01,1000.0);
        waterFilm=builder.defineInRange("waterConductivity",1.0,.01,100.0);
        waterInlet=builder.defineInRange("freshWaterTemperature",20.0,-100.0,CoolantReservoir.WATER.limit());
        mbPerSection=builder.defineInRange("reservoirMbPerSection",4000,1,100000);
        circulationRate=builder.defineInRange("reservoirMbPerTick",16,0,65536);
        reservePerPipe=builder.defineInRange("reserveMbPerPipe",125,1,100000);
        builder.pop();
        SPEC = builder.build();
    }
    private NetworkConfig() {}
    public static ThermalBalance thermals(){return new ThermalBalance(ambient.get(), idleHeat.get(), workHeat.get(), natural.get(), fin.get(), contact.get(), contactLimit.get(), fluidFilm.get(), processorMass.get(), parallelMass.get(), conductorMass.get(), pipeMass.get(), ordinaryContact.get(), ordinaryLimit.get(), structureMass.get());}
    public static CoolantReservoir.Fluid coolant(){return new CoolantReservoir.Fluid(CoolantReservoir.WATER.id(),waterHeat.get(),waterInlet.get(),waterFilm.get(),CoolantReservoir.WATER.limit());}
    public static int reservePerPipe(){return reservePerPipe.get();}
    public static int tankSection(){return mbPerSection.get();}
    public static int circulationRate(){return circulationRate.get();}
    public static int addressLimit() { return ADDRESSES.get(); }
    public static ControlRoomLimits controlRoom() { return CONTROL_ROOM.read(); }
    public static void register(ModContainer mod) { mod.registerConfig(ModConfig.Type.SERVER, SPEC); }
}
