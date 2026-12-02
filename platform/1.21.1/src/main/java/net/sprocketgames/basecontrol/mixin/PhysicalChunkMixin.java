package net.sprocketgames.basecontrol.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.sprocketgames.basecontrol.hardware.wiring.PhysicalChanges;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class PhysicalChunkMixin {
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void basecontrol$physicalChange(BlockPos pos, BlockState state, boolean moved, CallbackInfoReturnable<BlockState> result) {
        if(result.getReturnValue()!=null && result.getReturnValue()!=state
                && ((LevelChunk)(Object)this).getLevel() instanceof ServerLevel level)
            PhysicalChanges.changed(level,pos,result.getReturnValue(),state);
    }
}
