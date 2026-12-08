package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.sprocketgames.mainframe.hardware.CpuEntity;

final class NativePowerNode extends PowerNode {
    static void markHeatDirty(net.minecraft.world.level.chunk.LevelChunk chunk) { chunk.markUnsaved(); }
    private final Deposits deposits = new Deposits();
    private InputEnergy[] ports;
    private InputEnergy port(net.minecraft.core.Direction side) {
        if (!allowsInput(side)) return null;
        int index = side == null ? 6 : side.ordinal();
        if (ports == null) ports = new InputEnergy[7];
        if (ports[index] == null) ports[index] = new InputEnergy(side);
        return ports[index];
    }
    NativePowerNode(BlockPos pos, BlockState state) { super(PowerRegistration.NODES.get(), pos, state); }
    static int[] readCells(CpuEntity cpu) { return cpu.getPersistentData().getIntArray("thermalCells").orElse(null); }
    static int readWorkCredit(CpuEntity cpu) { return cpu.getPersistentData().getIntOr("workEnergyCredit", 0); }

    static double readHeat(CpuEntity cpu) { return cpu.getPersistentData().getDoubleOr("temperature", 20); }
    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Energy.BLOCK, PowerRegistration.NODES.get(),
            NativePowerNode::port);

    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("format", supported ? 1 : -1);
        output.putInt("amount", amount);
        if (cabinet != null) output.putIntArray("cabinet", cabinetOffsets());
        output.storeNullable("owner", UUIDUtil.CODEC, owner);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        supported = input.getIntOr("format", 1) == 1;
        amount = Math.clamp(input.getIntOr("amount", 0), 0, capacity());
        loadCabinet(input.getIntArray("cabinet").orElseGet(() -> new int[0]));
        owner = input.read("owner", UUIDUtil.CODEC).orElse(null);
    }
    private record Balance(int amount, long tick, int received,long inputTotal,long batteryInputTotal) {}
    private final class Deposits extends SnapshotJournal<Balance> {
        void track(TransactionContext tx) { updateSnapshots(tx); }
        @Override protected Balance createSnapshot() { return new Balance(amount, inputTick, received,inputTotal,batteryInputTotal); }
        @Override protected void revertToSnapshot(Balance s) {
            amount = s.amount(); inputTick = s.tick(); received = s.received();
            inputTotal=s.inputTotal();batteryInputTotal=s.batteryInputTotal();
        }
        @Override protected void onRootCommit(Balance previous) { setChanged(); }
    }
    private final class InputEnergy implements EnergyHandler {
        private final net.minecraft.core.Direction side;
        InputEnergy(net.minecraft.core.Direction side) { this.side=side; }
        public long getAmountAsLong() { return portStorage(side,false); }
        public long getCapacityAsLong() { return portStorage(side,true); }
        public int insert(int offered, TransactionContext transaction) { return receive(side, offered, false, node -> ((NativePowerNode)node).deposits.track(transaction)); }
        public int extract(int request, TransactionContext transaction) { return 0; }
    }

}
