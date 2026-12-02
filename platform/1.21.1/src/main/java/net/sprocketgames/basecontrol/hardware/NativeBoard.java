package net.sprocketgames.basecontrol.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

final class NativeBoard extends BoardEntity {
    NativeBoard(BlockPos pos, BlockState state) { super(pos,state); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag,lookup);
        if (owner()!=null) tag.putUUID("owner",owner());
        tag.putInt("layout",layout);
        tag.putInt("orientation",orientation);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag,lookup);
        restore(tag.hasUUID("owner") ? tag.getUUID("owner") : null,tag.getInt("layout"),tag.getInt("orientation"));
    }
}
