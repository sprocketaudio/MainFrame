package net.sprocketgames.mainframe.watch;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.ComponentEnergyStorage;

final class WatchEnergy {
    static void register(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.EnergyStorage.ITEM, (stack, context) ->
                new ComponentEnergyStorage(stack, Watches.ENERGY.get(), Watches.CAPACITY, Watches.INPUT, 0),
                Watches.item());
    }
}
