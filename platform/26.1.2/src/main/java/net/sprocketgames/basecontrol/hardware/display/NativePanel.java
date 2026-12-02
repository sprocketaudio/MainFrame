package net.sprocketgames.basecontrol.hardware.display;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class NativePanel extends PanelEntity {
    NativePanel(BlockPos pos, BlockState state) { super(DisplayRegistration.PANELS.get(), pos, state); }
    @Override protected void saveAdditional(ValueOutput tag) {
        super.saveAdditional(tag);
        tag.storeNullable("owner",UUIDUtil.CODEC,owner);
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
    @Override protected void loadAdditional(ValueInput tag) {
        super.loadAdditional(tag);
        owner = tag.read("owner",UUIDUtil.CODEC).orElse(null);
        restoreProfile(tag.getStringOr("presentation",""));
        displayNumber=tag.getIntOr("displayNumber",0);
        restore(tag.getStringOr("metric",""));
        try{board=java.util.UUID.fromString(tag.getStringOr("dashboard",""));}catch(IllegalArgumentException absent){board=null;}
        restoreChannel(tag.getStringOr("device",""),tag.getStringOr("measurement",""),tag.getStringOr("resource",""));
    }
}
