package net.sprocketgames.mainframe.hardware;

import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.sprocketgames.mainframe.core.StarterPower;

/** A single reservation journal shared by all faces of one device. */
public final class AdvancedEnergy extends SnapshotJournal<Integer> implements EnergyHandler {
    private final EnergyInput device;
    private int reserved;

    public AdvancedEnergy(EnergyInput device) { this.device=device; }
    private boolean available() {
        return device.online();
    }
    @Override public long getAmountAsLong() { return available()?device.stored()+reserved:0; }
    @Override public long getCapacityAsLong() { return available()?device.capacity():0; }
    @Override public int insert(int offered,TransactionContext tx) {
        if (offered<=0 || !available()) return 0;
        int accepted=Math.min(offered,device.receive(Integer.MAX_VALUE,true)-reserved);
        if (accepted<=0) return 0;
        updateSnapshots(tx);
        reserved+=accepted;
        return accepted;
    }
    @Override public int extract(int requested,TransactionContext tx) { return 0; }
    @Override protected Integer createSnapshot() { return reserved; }
    @Override protected void revertToSnapshot(Integer previous) { reserved=previous; }
    @Override protected void onRootCommit(Integer previous) {
        if (available()) device.receive(reserved,false);
        reserved=0;
    }
}
