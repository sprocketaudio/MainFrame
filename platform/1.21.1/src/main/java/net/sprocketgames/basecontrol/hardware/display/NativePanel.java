package net.sprocketgames.basecontrol.hardware.display;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

final class NativePanel extends PanelEntity {
    NativePanel(BlockPos pos, BlockState state) { super(DisplayRegistration.PANELS.get(), pos, state); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag,registries);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putString("presentation",saveProfile());
        tag.putString("metric",saveMetric());
        if(displayNumber>0)tag.putInt("displayNumber",displayNumber);
        if(board!=null)tag.putString("dashboard",board.toString());
        if (channel != null) {
            tag.putString("device",channel.device().toString());
            tag.putString("resource",channel.resource());
            tag.putString("measurement",channel.input().name());
        }
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag,registries);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        restoreProfile(tag.getString("presentation"));
        displayNumber=tag.getInt("displayNumber");
        restore(tag.getString("metric"));
        try{board=java.util.UUID.fromString(tag.getString("dashboard"));}catch(IllegalArgumentException absent){board=null;}
        restoreChannel(tag.getString("device"),tag.getString("measurement"),tag.getString("resource"));
    }
}
