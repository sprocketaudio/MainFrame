package net.sprocketgames.basecontrol.hardware.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Part;
import net.sprocketgames.basecontrol.hardware.CpuEntity;

final class NativePowerNode extends PowerNode {
    static void markHeatDirty(net.minecraft.world.level.chunk.LevelChunk chunk) { chunk.markUnsaved(); }
    private final Deposits deposits = new Deposits();
    private final InputEnergy energy = new InputEnergy();
    private final InputWater fluid = new InputWater();
    NativePowerNode(BlockPos pos, BlockState state) { super(PowerRegistration.NODES.get(), pos, state); }
    static double readHeat(CpuEntity cpu) { return cpu.getPersistentData().getDoubleOr("temperature", 20); }
    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Energy.BLOCK, PowerRegistration.NODES.get(),
            (node, face) -> node.role() == Part.POWER_CONTROLLER ? node.energy : null);
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, PowerRegistration.NODES.get(),
            (node, face) -> node.role() == Part.WATER_COOLER && face == node.getBlockState().getValue(BlockStateProperties.FACING) ? node.fluid : null);
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("format", supported ? 1 : -1);
        output.putInt("amount", amount);
        output.storeNullable("owner", UUIDUtil.CODEC, owner);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        supported = input.getIntOr("format", 1) == 1;
        amount = Math.clamp(input.getIntOr("amount", 0), 0, capacity());
        owner = input.read("owner", UUIDUtil.CODEC).orElse(null);
    }
    private final class Deposits extends SnapshotJournal<Integer> {
        private int pending;
        int deposit(int offered, TransactionContext transaction) {
            if (!acceptsExternal() || offered <= 0) return 0;
            int accepted = Math.min(offered, capacity() - amount - pending);
            if (accepted <= 0) return 0;
            updateSnapshots(transaction);
            pending += accepted;
            return accepted;
        }
        @Override protected Integer createSnapshot() { return pending; }
        @Override protected void revertToSnapshot(Integer snapshot) { pending = snapshot; }
        @Override protected void onRootCommit(Integer snapshot) { add(pending); pending = 0; }
    }
    private final class InputEnergy implements EnergyHandler {
        public long getAmountAsLong() { return (long)amount + deposits.pending; }
        public long getCapacityAsLong() { return capacity(); }
        public int insert(int offered, TransactionContext transaction) { return deposits.deposit(offered, transaction); }
        public int extract(int request, TransactionContext transaction) { return 0; }
    }
    private final class InputWater implements ResourceHandler<FluidResource> {
        private final FluidResource water = FluidResource.of(Fluids.WATER);
        public int size() { return 1; }
        public FluidResource getResource(int slot) { return slot == 0 && amount + deposits.pending > 0 ? water : FluidResource.EMPTY; }
        public long getAmountAsLong(int slot) { return slot == 0 ? (long)amount + deposits.pending : 0; }
        public long getCapacityAsLong(int slot, FluidResource resource) { return slot == 0 && (resource.isEmpty() || water.equals(resource)) ? capacity() : 0; }
        public boolean isValid(int slot, FluidResource resource) { return slot == 0 && water.equals(resource); }
        public int insert(int slot, FluidResource resource, int offered, TransactionContext transaction) {
            return isValid(slot, resource) ? deposits.deposit(offered, transaction) : 0;
        }
        public int extract(int slot, FluidResource resource, int request, TransactionContext transaction) { return 0; }
    }
}
