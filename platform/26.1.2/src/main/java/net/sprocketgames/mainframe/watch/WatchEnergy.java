package net.sprocketgames.mainframe.watch;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.energy.ItemAccessEnergyHandler;

final class WatchEnergy {
    static void register(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.Energy.ITEM, (stack, access) ->
                new ItemAccessEnergyHandler(access, Watches.ENERGY.get(), Watches.CAPACITY, Watches.INPUT, 0),
                Watches.item());
    }
}
