package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

record NativeDistributor(ServerLevel world, BlockPos pos, Direction input) implements EnergyHandler {
    static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.Energy.BLOCK, (level, pos, state, entity, side) ->
                level instanceof ServerLevel world && PowerDistributor.socketFace(state, side)
                        ? new NativeDistributor(world, pos.immutable(), side) : null, PowerDistributor.block, PowerDistributor.compact, PowerDistributor.standard);
    }

    @Override
    public int insert(int amount, TransactionContext transaction) {
        return PowerSockets.distribute(world, pos, input, amount, (end, remaining) -> {
            var target = NativePowerInterface.wiredTarget(world,end.pos(),end.side());
            return target == null ? 0 : target.insert(remaining, transaction);
        });
    }

    @Override public int extract(int amount, TransactionContext transaction) { return 0; }
    @Override public long getAmountAsLong() { return 0; }
    @Override public long getCapacityAsLong() { return 0; }
}
