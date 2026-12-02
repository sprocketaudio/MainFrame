package net.sprocketgames.basecontrol.hardware.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Part;
import net.sprocketgames.basecontrol.hardware.CpuEntity;

final class NativePowerNode extends PowerNode {
    static void markHeatDirty(net.minecraft.world.level.chunk.LevelChunk chunk) { chunk.setUnsaved(true); }
    final IEnergyStorage energy = new InputEnergy();
    final IFluidHandler fluid = new InputWater();
    NativePowerNode(BlockPos pos, BlockState state) { super(PowerRegistration.NODES.get(), pos, state); }
    static double readHeat(CpuEntity cpu) {
        var tag = cpu.getPersistentData();
        return tag.contains("temperature") ? tag.getDouble("temperature") : 20;
    }
    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, PowerRegistration.NODES.get(),
            (node, face) -> node.role() == Part.POWER_CONTROLLER ? node.energy : null);
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, PowerRegistration.NODES.get(),
            (node, face) -> node.role() == Part.WATER_COOLER && face == node.getBlockState().getValue(BlockStateProperties.FACING) ? node.fluid : null);
    }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("format", supported ? 1 : -1);
        tag.putInt("amount", amount);
        if (owner != null) tag.putUUID("owner", owner);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        supported = tag.getInt("format") == 1;
        amount = Math.clamp(tag.getInt("amount"), 0, capacity());
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }
    private final class InputEnergy implements IEnergyStorage {
        public int receiveEnergy(int offered, boolean simulate) {
            if (!acceptsExternal() || offered <= 0) return 0;
            return simulate ? Math.min(offered, capacity() - amount) : add(offered);
        }
        public int extractEnergy(int request, boolean simulate) { return 0; }
        public boolean canExtract() { return false; }
        public boolean canReceive() { return true; }
        public int getEnergyStored() { return amount; }
        public int getMaxEnergyStored() { return capacity(); }
    }
    private final class InputWater implements IFluidHandler {
        private final FluidStack water = new FluidStack(Fluids.WATER, 1);
        public int getTanks() { return 1; }
        public FluidStack getFluidInTank(int tank) {
            return tank == 0 && amount > 0 ? new FluidStack(Fluids.WATER, amount) : FluidStack.EMPTY;
        }
        public int getTankCapacity(int tank) { return tank == 0 ? capacity() : 0; }
        public boolean isFluidValid(int tank, FluidStack stack) {
            return tank == 0 && FluidStack.isSameFluidSameComponents(water, stack);
        }
        public int fill(FluidStack stack, FluidAction action) {
            if (!acceptsExternal() || !isFluidValid(0, stack)) return 0;
            return action.simulate() ? Math.min(stack.getAmount(), capacity() - amount) : add(stack.getAmount());
        }
        public FluidStack drain(int request, FluidAction action) { return FluidStack.EMPTY; }
        public FluidStack drain(FluidStack request, FluidAction action) { return FluidStack.EMPTY; }
    }
}
