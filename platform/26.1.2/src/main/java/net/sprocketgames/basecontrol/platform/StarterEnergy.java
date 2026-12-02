package net.sprocketgames.basecontrol.platform;

import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.sprocketgames.basecontrol.core.StarterPower;

/** A single reservation journal shared by all faces of one sealed computer. */
final class StarterEnergy extends SnapshotJournal<Integer> implements EnergyHandler {
    private final DeviceEntity device;
    private int reserved;

    StarterEnergy(DeviceEntity device) { this.device=device; }
    private boolean available() {
        return !device.isRemoved() && device.getBlockState().is(BaseControl.COMPUTER.get()) && device.permits(device.ownerId());
    }
    @Override public long getAmountAsLong() { return available()?device.starterPower().stored()+reserved:0; }
    @Override public long getCapacityAsLong() { return available()?StarterPower.CAPACITY:0; }
    @Override public int insert(int offered,TransactionContext tx) {
        if (offered<=0 || !available()) return 0;
        int accepted=(int)Math.min(offered,getCapacityAsLong()-getAmountAsLong());
        if (accepted<=0) return 0;
        updateSnapshots(tx);
        reserved+=accepted;
        return accepted;
    }
    @Override public int extract(int requested,TransactionContext tx) { return 0; }
    @Override protected Integer createSnapshot() { return reserved; }
    @Override protected void revertToSnapshot(Integer previous) { reserved=previous; }
    @Override protected void onRootCommit(Integer previous) {
        if (available() && device.starterPower().accept(reserved,false)>0) device.setChanged();
        reserved=0;
    }
}
