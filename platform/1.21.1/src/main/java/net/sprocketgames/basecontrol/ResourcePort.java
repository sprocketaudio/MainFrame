package net.sprocketgames.basecontrol;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;
import net.sprocketgames.basecontrol.core.PortLimits.Family;

final class ResourcePort {
    private static final ThreadLocal<Set<DeviceEntity>> ACTIVE = ThreadLocal.withInitial(HashSet::new);
    final DeviceEntity device;
    private final Direction inlet;

    private ResourcePort(DeviceEntity device, Direction inlet) { this.device = device; this.inlet = inlet; }
    static void register(RegisterCapabilitiesEvent event) {
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) ChemicalPort.register(event);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BaseControl.DEVICE.get(),
                (be, side) -> port(be, side, p -> p.new Items()));
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, BaseControl.DEVICE.get(),
                (be, side) -> port(be, side, p -> p.new Fluids()));
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BaseControl.DEVICE.get(),
                (be, side) -> be.role()==DeviceBlock.Role.COMPUTER && side!=null
                        ? new StarterInput(be,side) : port(be, side, p -> p.new Energy()));
    }
    private record StarterInput(DeviceEntity device,Direction side) implements IEnergyStorage {
        private boolean accessible() {
            return !device.isRemoved() && device.getLevel() instanceof ServerLevel level && level.getServer().isSameThread()
                    && AccessPolicy.allowed(level,device.getBlockPos(),device.ownerId())
                    && AccessPolicy.allowed(level,device.getBlockPos().relative(side),device.ownerId())
                    && level.getBlockEntity(device.getBlockPos())==device;
        }
        public int receiveEnergy(int quantity,boolean simulate) {
            if (!accessible()) return 0;
            int accepted=device.power.accept(quantity,simulate);
            if (!simulate && accepted>0) device.setChanged();
            return accepted;
        }
        public int extractEnergy(int quantity,boolean simulate) { return 0; }
        public int getEnergyStored() { return accessible() ? device.power.stored() : 0; }
        public int getMaxEnergyStored() { return accessible() ? net.sprocketgames.basecontrol.core.StarterPower.CAPACITY : 0; }
        public boolean canReceive() { return accessible(); }
        public boolean canExtract() { return false; }
    }
    static <T> T port(DeviceEntity device, Direction side, Function<ResourcePort,T> make) {
        return device.role() == DeviceBlock.Role.INTERFACE && side == device.facing()
                ? make.apply(new ResourcePort(device, side)) : null;
    }
    <H,T> T call(BlockCapability<H,Direction> cap, T rejected, Function<H,T> action) {
        if (!(device.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || device.isRemoved() || !level.hasChunkAt(device.getBlockPos())
                || level.getBlockEntity(device.getBlockPos()) != device || device.facing() != inlet
                || !AccessPolicy.allowed(level, device.getBlockPos(), device.ownerId())
                || !AccessPolicy.allowed(level, device.target(), device.ownerId()) || !device.accepts()
                || !MachineMeasurements.canAccessMachine(level,device.target(),device.ownerId())) return rejected;
        var path = ACTIVE.get();
        if (path.size() >= 32 || !path.add(device)) return rejected;
        try {
            var handler = level.getCapability(cap, device.target(), inlet);
            return handler == null ? rejected : action.apply(handler);
        } finally {
            path.remove(device);
            if (path.isEmpty()) ACTIVE.remove();
        }
    }

    private final class Items implements IItemHandler {
        @Override public int getSlots() { return call(Capabilities.ItemHandler.BLOCK, 0, IItemHandler::getSlots); }
        @Override public ItemStack getStackInSlot(int i) {
            return call(Capabilities.ItemHandler.BLOCK, ItemStack.EMPTY,
                    h -> i >= 0 && i < h.getSlots() ? h.getStackInSlot(i).copy() : ItemStack.EMPTY);
        }
        @Override public int getSlotLimit(int i) {
            return call(Capabilities.ItemHandler.BLOCK, 0, h -> i >= 0 && i < h.getSlots() ? h.getSlotLimit(i) : 0);
        }
        @Override public boolean isItemValid(int i, ItemStack stack) {
            return call(Capabilities.ItemHandler.BLOCK, false, h -> i >= 0 && i < h.getSlots()
                    && device.limits.matches(Family.ITEM,BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()) && h.isItemValid(i, stack));
        }
        @Override public ItemStack insertItem(int i, ItemStack stack, boolean simulate) {
            return call(Capabilities.ItemHandler.BLOCK, stack, h -> {
                if (i < 0 || i >= h.getSlots()) return stack;
                int offered = stack.getCount();
                int permitted = device.limits.allow(Family.ITEM,BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                        device.getLevel().getGameTime(),0,offered);
                if (permitted == 0) return stack;
                var left = h.insertItem(i, stack.copyWithCount(permitted), simulate);
                int accepted = permitted-left.getCount();
                if (!simulate) device.measured(Family.ITEM,accepted);
                return accepted == 0 ? stack : stack.copyWithCount(offered-accepted);
            });
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
    }

    private final class Fluids implements IFluidHandler {
        @Override public int getTanks() { return call(Capabilities.FluidHandler.BLOCK, 0, IFluidHandler::getTanks); }
        @Override public FluidStack getFluidInTank(int tank) {
            return call(Capabilities.FluidHandler.BLOCK, FluidStack.EMPTY,
                    h -> tank >= 0 && tank < h.getTanks() ? h.getFluidInTank(tank).copy() : FluidStack.EMPTY);
        }
        @Override public int getTankCapacity(int tank) {
            return call(Capabilities.FluidHandler.BLOCK, 0, h -> tank >= 0 && tank < h.getTanks() ? h.getTankCapacity(tank) : 0);
        }
        @Override public boolean isFluidValid(int tank, FluidStack stack) {
            return call(Capabilities.FluidHandler.BLOCK, false, h -> tank >= 0 && tank < h.getTanks()
                    && device.limits.matches(Family.FLUID,BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString()) && h.isFluidValid(tank, stack));
        }
        @Override public int fill(FluidStack stack, FluidAction mode) {
            return call(Capabilities.FluidHandler.BLOCK, 0, h -> {
                int permitted = device.limits.allow(Family.FLUID,BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString(),
                        device.getLevel().getGameTime(),0,stack.getAmount());
                if (permitted == 0) return 0;
                int filled = h.fill(stack.copyWithAmount(permitted), mode);
                if (mode.execute()) device.measured(Family.FLUID,filled);
                return filled;
            });
        }
        @Override public FluidStack drain(FluidStack stack, FluidAction mode) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int amount, FluidAction mode) { return FluidStack.EMPTY; }
    }

    private final class Energy implements IEnergyStorage {
        @Override public int receiveEnergy(int offered, boolean simulate) {
            if (offered <= 0) return 0;
            return call(Capabilities.EnergyStorage.BLOCK, 0, h -> {
                int permitted = device.limits.allow(Family.ENERGY,"",device.getLevel().getGameTime(),0,offered);
                if (permitted == 0) return 0;
                int received = h.receiveEnergy(permitted, simulate);
                if (!simulate) device.measured(Family.ENERGY,received);
                return received;
            });
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public boolean canReceive() { return call(Capabilities.EnergyStorage.BLOCK, false, IEnergyStorage::canReceive); }
        @Override public boolean canExtract() { return false; }
        @Override public int getEnergyStored() { return call(Capabilities.EnergyStorage.BLOCK, 0, IEnergyStorage::getEnergyStored); }
        @Override public int getMaxEnergyStored() { return call(Capabilities.EnergyStorage.BLOCK, 0, IEnergyStorage::getMaxEnergyStored); }
    }
}
