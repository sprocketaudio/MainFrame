package net.sprocketgames.mainframe.hardware.display;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

final class NativeGraphicsNode extends GraphicsNode {
    NativeGraphicsNode(BlockPos p, BlockState state){super(p,state);}
    @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider lookup){
        saveHeat(); super.saveAdditional(tag,lookup);
    }
}
