package net.sprocketgames.basecontrol.platform;

import java.util.function.Function;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.Resource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;
import net.sprocketgames.basecontrol.core.PortLimits.Family;

final class InterfacePorts {
    // This release's bank side handler changes its exposed FE even when the enclosing transaction aborts.
    private static final boolean AFFECTED_ENDER_IO = net.neoforged.fml.ModList.get().getModContainerById("enderio")
            .map(mod -> mod.getModInfo().getVersion().toString().equals("9.0.7-alpha")).orElse(false);
    private static final java.util.Set<net.minecraft.resources.Identifier> UNSAFE_BANKS = java.util.Set.of(
            net.minecraft.resources.Identifier.parse("enderio:basic_capacitor_bank"),
            net.minecraft.resources.Identifier.parse("enderio:advanced_capacitor_bank"),
            net.minecraft.resources.Identifier.parse("enderio:vibrant_capacitor_bank"));
    private InterfacePorts() {}

    static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Item.BLOCK,BaseControl.DEVICE.get(), (device,face) ->
                port(device,face) ? new ResourcePort<>(device,face,Capabilities.Item.BLOCK,ItemResource.EMPTY,device.items) : null);
        event.registerBlockEntity(Capabilities.Fluid.BLOCK,BaseControl.DEVICE.get(), (device,face) ->
                port(device,face) ? new ResourcePort<>(device,face,Capabilities.Fluid.BLOCK,FluidResource.EMPTY,device.fluids) : null);
        event.registerBlockEntity(Capabilities.Energy.BLOCK,BaseControl.DEVICE.get(), (device,face) ->
                device.getBlockState().is(BaseControl.COMPUTER.get()) ? device.inputEnergy() :
                        port(device,face) ? new EnergyPort(device,face) : null);
    }
    private static boolean port(DeviceEntity device,Direction face) {
        var state = device.getBlockState();
        return state.is(BaseControl.INTERFACE.get()) && face == state.getValue(PeripheralBlock.FACING);
    }

    /** Quantities remain provisional until NeoForge commits the outermost transaction. */
    static final class Flow extends SnapshotJournal<Long> {
        private long pending;
        private long lastCommitted;
        private DeviceEntity device;
        private Family family;
        void accept(int amount, TransactionContext transaction) {
            if (amount > 0) {
                updateSnapshots(transaction);
                pending += amount;
            }
        }
        int permitted(DeviceEntity gate, Family resourceFamily, String resourceId, int offered) {
            device = gate;
            family = resourceFamily;
            return gate.limits.allow(resourceFamily,resourceId,gate.getLevel().getGameTime(),pending,offered);
        }
        @Override protected Long createSnapshot() { return pending; }
        @Override protected void revertToSnapshot(Long snapshot) { pending = snapshot; }
        @Override protected void onRootCommit(Long snapshot) {
            lastCommitted = pending;
            if (device != null && device.limits.commit(family,device.getLevel().getGameTime(),pending)) device.setChanged();
            pending = 0;
        }
        long lastCommitted() { return lastCommitted; }
    }

    private static <H,R> R forward(DeviceEntity device, Direction face, BlockCapability<H,Direction> capability,
            R missing, Function<H,R> operation) {
        if (device.forwarding || device.isRemoved() || !(device.getLevel() instanceof ServerLevel level)
                || !level.getServer().isSameThread() || !port(device,face) || !device.gateOpen()) return missing;
        var target = device.getBlockPos().relative(face.getOpposite());
        if (!AccessPolicy.allowed(level,device.getBlockPos(),device.ownerId())
                || !AccessPolicy.allowed(level,target,device.ownerId())) return missing;
        device.forwarding = true;
        try {
            if (AFFECTED_ENDER_IO && capability == Capabilities.Energy.BLOCK
                    && UNSAFE_BANKS.contains(BuiltInRegistries.BLOCK.getKey(level.getBlockState(target).getBlock()))) return missing;
            H handler = level.getCapability(capability,target,face);
            return handler == null ? missing : operation.apply(handler);
        } finally { device.forwarding = false; }
    }

    private record ResourcePort<T extends Resource>(DeviceEntity device, Direction face,
            BlockCapability<ResourceHandler<T>,Direction> capability, T empty, Flow flow) implements ResourceHandler<T> {
        private <R> R with(R missing, Function<ResourceHandler<T>,R> action) {
            return forward(device,face,capability,missing,action);
        }
        private Family family() { return empty instanceof ItemResource ? Family.ITEM : Family.FLUID; }
        private String id(T resource) {
            return resource instanceof ItemResource item ? BuiltInRegistries.ITEM.getKey(item.getItem()).toString()
                    : BuiltInRegistries.FLUID.getKey(((FluidResource)resource).getFluid()).toString();
        }
        public int size() { return with(0,ResourceHandler::size); }
        public T getResource(int slot) { return with(empty,h -> validSlot(h,slot) ? h.getResource(slot) : empty); }
        public long getAmountAsLong(int slot) { return with(0L,h -> validSlot(h,slot) ? h.getAmountAsLong(slot) : 0L); }
        public long getCapacityAsLong(int slot,T resource) { return with(0L,h -> validSlot(h,slot) ? h.getCapacityAsLong(slot,resource) : 0L); }
        public boolean isValid(int slot,T resource) {
            return with(false,h -> validSlot(h,slot) && device.limits.matches(family(),id(resource)) && h.isValid(slot,resource));
        }
        public int insert(int slot,T resource,int amount,TransactionContext transaction) {
            if (amount <= 0) return 0;
            int accepted = with(0,h -> {
                if (!validSlot(h,slot)) return 0;
                int allowed = flow.permitted(device,family(),id(resource),amount);
                return allowed == 0 ? 0 : h.insert(slot,resource,allowed,transaction);
            });
            flow.accept(accepted,transaction);
            return accepted;
        }
        public int insert(T resource,int amount,TransactionContext transaction) {
            if (amount <= 0) return 0;
            int accepted = with(0,h -> {
                int allowed = flow.permitted(device,family(),id(resource),amount);
                return allowed == 0 ? 0 : h.insert(resource,allowed,transaction);
            });
            flow.accept(accepted,transaction);
            return accepted;
        }
        public int extract(int slot,T resource,int amount,TransactionContext transaction) { return 0; }
        private boolean validSlot(ResourceHandler<T> handler,int slot) { return slot >= 0 && slot < handler.size(); }
    }

    private record EnergyPort(DeviceEntity device,Direction face) implements EnergyHandler {
        public long getAmountAsLong() { return forward(device,face,Capabilities.Energy.BLOCK,0L,EnergyHandler::getAmountAsLong); }
        public long getCapacityAsLong() { return forward(device,face,Capabilities.Energy.BLOCK,0L,EnergyHandler::getCapacityAsLong); }
        public int insert(int amount,TransactionContext transaction) {
            if (amount <= 0) return 0;
            int accepted = forward(device,face,Capabilities.Energy.BLOCK,0,h -> {
                int allowed = device.energy.permitted(device,Family.ENERGY,"",amount);
                return allowed == 0 ? 0 : h.insert(allowed,transaction);
            });
            device.energy.accept(accepted,transaction);
            return accepted;
        }
        public int extract(int amount,TransactionContext transaction) { return 0; }
    }
}
