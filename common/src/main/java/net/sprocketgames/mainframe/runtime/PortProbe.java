package net.sprocketgames.mainframe.runtime;

import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.PortLimits;
import net.sprocketgames.mainframe.core.StarterRule;

public final class PortProbe {
    private static final Set<StarterRule.Input> INPUTS=Set.of(StarterRule.Input.ITEM_FLOW,
            StarterRule.Input.FLUID_FLOW,StarterRule.Input.ENERGY_FLOW);

    private PortProbe() {}
    public static ConfiguredPort at(ServerLevel level,BlockPos pos,UUID actor) {
        if (!AccessPolicy.allowed(level,pos,actor) || !(level.getBlockEntity(pos) instanceof ConfiguredPort port)
                || !port.isResourcePort() || !AccessPolicy.canUse(port.ownerId(),actor)) return null;
        var facing=level.getBlockState(pos).getValue(BlockStateProperties.FACING);
        return AccessPolicy.allowed(level,pos.relative(facing.getOpposite()),actor) && port.permitsDestination(actor) ? port : null;
    }
    /** The probe measures traffic across this port, never the equipment behind it. */
    public static Set<StarterRule.Input> measurements(ServerLevel level,BlockPos pos,UUID actor){
        var port=at(level,pos,actor);
        if(port==null)return Set.of();
        return measurements(port.supportsChemicals());
    }
    static Set<StarterRule.Input> measurements(boolean chemicals){
        var inputs=java.util.EnumSet.copyOf(INPUTS);
        if(chemicals)inputs.add(StarterRule.Input.MEKANISM_CHEMICAL_FLOW);
        return inputs;
    }
    public static StarterRule.Reading read(ServerLevel level, BlockPos pos, UUID actor, StarterRule.Input input) {
        var port=at(level,pos,actor);
        if (port==null) return StarterRule.Reading.missing();
        return read(port.limits(),input,level.getGameTime(),input==StarterRule.Input.MEKANISM_CHEMICAL_FLOW && port.supportsChemicals());
    }
    static StarterRule.Reading read(PortLimits limits,StarterRule.Input input,long tick,boolean chemicals){
        var family = switch(input) {
            case ITEM_FLOW -> PortLimits.Family.ITEM;
            case FLUID_FLOW -> PortLimits.Family.FLUID;
            case ENERGY_FLOW -> PortLimits.Family.ENERGY;
            case MEKANISM_CHEMICAL_FLOW -> PortLimits.Family.CHEMICAL;
            default -> null;
        };
        if (family==null || family == PortLimits.Family.CHEMICAL && !chemicals) return StarterRule.Reading.missing();
        long value=limits.flow(family,tick);
        return StarterRule.Reading.of(value,tick);
    }
}
