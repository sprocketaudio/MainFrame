package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

final class NativeClips extends ClipMount {
    NativeClips(BlockPos pos,BlockState state){super(pos,state);}
    @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        super.saveAdditional(tag,lookup);
        tag.putInt("sites",sites);
    }
    @Override protected void loadAdditional(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        super.loadAdditional(tag,lookup);
        readSites(tag.getInt("sites"),tag.getInt("turns"),tag.getInt("occupied"));
    }
}
