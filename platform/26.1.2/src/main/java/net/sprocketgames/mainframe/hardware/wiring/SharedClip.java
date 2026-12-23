package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** Keep the client block entity alive until the server sends the remaining sites. */
final class SharedClip extends CableFittings.Clip {
    SharedClip(Properties properties){super(properties);}

    @Override public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
            net.minecraft.world.item.ItemStack tool, boolean willHarvest, FluidState fluid) {
        if(level.isClientSide() && state.getValue(COUNT)>1)return false;
        return super.onDestroyedByPlayer(state,level,pos,player,tool,willHarvest,fluid);
    }
}
