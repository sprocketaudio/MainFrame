package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.core.GraphicsCard;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.manufacturing.MachineBlock;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;

/** A network outage must never turn native equipment into an alternative physical endpoint. */
public final class InstrumentTargets {
    private InstrumentTargets(){}

    static boolean nativePart(Part part){
        return GraphicsCard.electronic(part) || part.powerController() || part.powerInput() || part.battery()
                || switch(part){
                    case CPU_CONTROL, PROCESSOR, PARALLEL_UNIT, HARDWARE_CASING, HARDWARE_INSPECTION_CASING,
                            HARDWARE_CONNECTOR, RAM, DENSE_RAM, DRIVE_CONTROLLER, DRIVE_PLATTER,
                            NETWORK_CONTROLLER, COMMUNICATIONS_ARRAY, ANTENNA_ELEMENT, QUANTUM_ANTENNA, DESK_TERMINAL -> true;
                    default -> false;
                };
    }

    public static boolean managed(BlockState state){
        return state.getBlock() instanceof MachineBlock || nativePart(HardwareBlocks.part(state));
    }

    public static boolean allowMount(BlockPlaceContext context,BlockPos support){
        if(!managed(context.getLevel().getBlockState(support)))return true;
        if(context.getPlayer() instanceof ServerPlayer player)
            PlayerFeedback.actionBar(player,"gui.mainframe.peripheral.native_hint");
        return false;
    }
}
