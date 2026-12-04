package net.sprocketgames.mainframe;

import net.neoforged.neoforge.registries.DeferredRegister;

public final class ElectronicsComponents {
    private ElectronicsComponents() {}

    public static void register(DeferredRegister.Items items) {
        items.registerSimpleItem("circuit_board");
        items.registerSimpleItem("silicon_wafer");
        items.registerSimpleItem("integrated_circuit");
        items.registerSimpleItem("battery_cell");
    }
}
