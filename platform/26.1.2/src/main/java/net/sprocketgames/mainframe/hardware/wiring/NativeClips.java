package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

final class NativeClips extends ClipMount {
    NativeClips(BlockPos pos,BlockState state){super(pos,state);}
    @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput out){
        super.saveAdditional(out);
        out.putInt("sites",sites);
    }
    @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput in){
        super.loadAdditional(in);
        readSites(in.getIntOr("sites",sites),in.getIntOr("turns",0),in.getIntOr("occupied",0));
    }
}
