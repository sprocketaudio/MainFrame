package net.sprocketgames.basecontrol.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class NativeBoard extends BoardEntity {
    NativeBoard(BlockPos pos, BlockState state) { super(pos,state); }
    @Override protected void saveAdditional(ValueOutput tag) {
        super.saveAdditional(tag);
        tag.storeNullable("owner",UUIDUtil.CODEC,owner());
        tag.putInt("layout",layout);
        tag.putInt("orientation",orientation);
    }
    @Override protected void loadAdditional(ValueInput tag) {
        super.loadAdditional(tag);
        restore(tag.read("owner",UUIDUtil.CODEC).orElse(null),tag.getIntOr("layout",0),tag.getIntOr("orientation",0));
    }
}
