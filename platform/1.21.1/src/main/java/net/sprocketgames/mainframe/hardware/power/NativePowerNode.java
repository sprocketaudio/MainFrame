package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.sprocketgames.mainframe.hardware.CpuEntity;

final class NativePowerNode extends PowerNode {
    static void markHeatDirty(net.minecraft.world.level.chunk.LevelChunk chunk) { chunk.setUnsaved(true); }
    private InputEnergy[] ports;
    private InputEnergy port(net.minecraft.core.Direction side) {
        if (!allowsInput(side)) return null;
        int index = side == null ? 6 : side.ordinal();
        if (ports == null) ports = new InputEnergy[7];
        if (ports[index] == null) ports[index] = new InputEnergy(side);
        return ports[index];
    }
    NativePowerNode(BlockPos pos, BlockState state) { super(PowerRegistration.NODES.get(), pos, state); }
    static int[] readCells(CpuEntity cpu) { return cpu.getPersistentData().contains("thermalCells") ? cpu.getPersistentData().getIntArray("thermalCells") : null; }
    static int readWorkCredit(CpuEntity cpu) { return cpu.getPersistentData().getInt("workEnergyCredit"); }

    static double readHeat(CpuEntity cpu) {
        var tag = cpu.getPersistentData();
        return tag.contains("temperature") ? tag.getDouble("temperature") : 20;
    }
    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, PowerRegistration.NODES.get(),
            NativePowerNode::port);

    }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("format", supported ? 1 : -1);
        tag.putInt("amount", amount);
        if (cabinet != null) tag.putIntArray("cabinet", cabinetOffsets());
        if (owner != null) tag.putUUID("owner", owner);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        supported = tag.getInt("format") == 1;
        amount = Math.clamp(tag.getInt("amount"), 0, capacity());
        loadCabinet(tag.getIntArray("cabinet"));
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }
    private final class InputEnergy implements IEnergyStorage {
        private final net.minecraft.core.Direction side;
        InputEnergy(net.minecraft.core.Direction side) { this.side=side; }
        public int receiveEnergy(int offered, boolean simulate) {
            return receive(side, offered, simulate, PowerNode::setChanged);
        }
        public int extractEnergy(int request, boolean simulate) { return 0; }
        public boolean canExtract() { return false; }
        public boolean canReceive() { return allowsInput(side); }
        public int getEnergyStored() { return portStorage(side,false); }
        public int getMaxEnergyStored() { return portStorage(side,true); }
    }

}
