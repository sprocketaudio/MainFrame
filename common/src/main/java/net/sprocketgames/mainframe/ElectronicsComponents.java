package net.sprocketgames.mainframe;

import net.neoforged.neoforge.registries.DeferredRegister;

public final class ElectronicsComponents {
    private ElectronicsComponents() {}

    public static void register(DeferredRegister.Items items) {
        items.registerSimpleItem("circuit_board");
        items.registerSimpleItem("silicon_wafer");
        items.registerSimpleItem("synaptic_cell");
        items.registerSimpleItem("integrated_circuit");
        items.registerSimpleItem("advanced_integrated_circuit");
        items.registerSimpleItem("battery_cell");
        items.registerSimpleItem("power_regulator");
        items.registerSimpleItem("advanced_power_regulator");
        items.registerSimpleItem("dimensional_resonator");
        items.registerSimpleItem("conductive_plate");
        items.registerSimpleItem("optical_lens");
    }
}
