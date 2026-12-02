package net.sprocketgames.basecontrol;

import mekanism.api.Action;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.common.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.sprocketgames.basecontrol.core.PortLimits.Family;

/** A sided, insertion-only chemical conduit. Native Mekanism tubes retain the returned remainder. */
final class ChemicalPort implements IChemicalHandler {
    private final ResourcePort port;
    private ChemicalPort(ResourcePort port) { this.port=port; }
    static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.CHEMICAL.block(),BaseControl.DEVICE.get(),
                (device,side) -> ResourcePort.port(device,side,ChemicalPort::new));
    }
    private static boolean valid(IChemicalHandler target,int tank) { return tank>=0 && tank<target.getChemicalTanks(); }
    public int getChemicalTanks() { return port.call(Capabilities.CHEMICAL.block(),0,h->Math.min(256,h.getChemicalTanks())); }
    public ChemicalStack getChemicalInTank(int tank) {
        return port.call(Capabilities.CHEMICAL.block(),ChemicalStack.EMPTY,h -> valid(h,tank) ? h.getChemicalInTank(tank).copy() : ChemicalStack.EMPTY);
    }
    public long getChemicalTankCapacity(int tank) {
        return port.call(Capabilities.CHEMICAL.block(),0L,h -> valid(h,tank) ? h.getChemicalTankCapacity(tank) : 0L);
    }
    public boolean isValid(int tank,ChemicalStack chemical) {
        return !chemical.isEmpty() && port.call(Capabilities.CHEMICAL.block(),false,h -> valid(h,tank)
                && port.device.limits.matches(Family.CHEMICAL,chemical.getTypeRegistryName().toString()) && h.isValid(tank,chemical));
    }
    public void setChemicalInTank(int tank,ChemicalStack stack) { throw new UnsupportedOperationException("The gate only accepts insertion"); }
    public ChemicalStack extractChemical(int tank,long amount,Action action) { return ChemicalStack.EMPTY; }
    public ChemicalStack insertChemical(int tank,ChemicalStack offer,Action action) {
        if (offer.isEmpty()) return offer;
        return port.call(Capabilities.CHEMICAL.block(),offer,target -> {
            if (!valid(target,tank)) return offer;
            int allowed=port.device.limits.allow(Family.CHEMICAL,offer.getTypeRegistryName().toString(),
                    port.device.getLevel().getGameTime(),0,(int)Math.min(Integer.MAX_VALUE,offer.getAmount()));
            if (allowed==0) return offer;
            var left=target.insertChemical(tank,offer.copyWithAmount(allowed),action);
            long accepted=allowed-left.getAmount();
            if (accepted<=0) return offer;
            if (action.execute()) port.device.measured(Family.CHEMICAL,(int)accepted);
            return offer.copyWithAmount(offer.getAmount()-accepted);
        });
    }
}
