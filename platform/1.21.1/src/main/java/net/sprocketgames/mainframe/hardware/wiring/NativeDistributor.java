package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.sprocketgames.mainframe.core.PowerFanout;
import java.util.function.ToIntBiFunction;

record NativeDistributor(ServerLevel world, BlockPos pos, Direction input) implements IEnergyStorage {
    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, entity, side) ->
                level instanceof ServerLevel world && PowerDistributor.socketFace(state, side)
                        ? new NativeDistributor(world, pos.immutable(), side) : null, PowerDistributor.block, PowerDistributor.compact, PowerDistributor.standard);
    }

    @Override
    public int receiveEnergy(int amount, boolean simulate) {
        ToIntBiFunction<PowerSockets.Recipient,Integer> sink = (end, remaining) -> {
            var target = NativePowerInterface.wiredTarget(world,end.pos(),end.side());
            return target == null || !target.canReceive() ? 0 : target.receiveEnergy(remaining, simulate);
        };
        return PowerSockets.distribute(world, pos, input, amount, simulate ? PowerFanout.simulated(sink) : sink);
    }

    @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
    @Override public int getEnergyStored() { return 0; }
    @Override public int getMaxEnergyStored() { return 0; }
    @Override public boolean canExtract() { return false; }
    @Override public boolean canReceive() { return true; }
}
