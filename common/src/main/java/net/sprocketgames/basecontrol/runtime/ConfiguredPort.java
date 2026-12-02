package net.sprocketgames.basecontrol.runtime;

import net.sprocketgames.basecontrol.core.PortLimits;

public interface ConfiguredPort extends WiredDevice {
    boolean isResourcePort();
    PortLimits limits();
    boolean inspectionOpen();
    void takeControl();
    void clearControl();
    default boolean permitsDestination(java.util.UUID actor) { return true; }
    default boolean supportsChemicals() { return false; }
    default String heldChemical(net.minecraft.world.item.ItemStack stack,java.util.UUID actor) { return null; }
}
