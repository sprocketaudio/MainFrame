package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/** A block with a physical menu or readout opened through Mainframe's right-click handler. */
public interface MachineMenu {
    default boolean hasMachineMenu(BlockState state){return true;}
    void openMachineMenu(BlockState state,ServerLevel level,BlockPos pos,ServerPlayer player);
}
