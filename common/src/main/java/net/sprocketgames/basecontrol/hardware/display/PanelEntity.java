package net.sprocketgames.basecontrol.hardware.display;

import java.util.UUID;
import net.sprocketgames.basecontrol.core.HistoryLog;
import net.sprocketgames.basecontrol.core.StarterRule;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class PanelEntity extends BlockEntity {
    protected UUID owner,board;
    protected int displayNumber;
    protected DisplayProfile profile=DisplayProfile.DEFAULT;
    private static final com.google.gson.Gson JSON=new com.google.gson.Gson();
    protected String saveProfile(){return JSON.toJson(profile);}
    protected void restoreProfile(String text){
        try{profile=java.util.Objects.requireNonNullElse(JSON.fromJson(text,DisplayProfile.class),DisplayProfile.DEFAULT);}
        catch(RuntimeException invalid){profile=DisplayProfile.DEFAULT;}
    }
    UUID current(){return profile.current(board,getLevel().getGameTime());}
    protected DisplaySystem.Metric metric = DisplaySystem.Metric.UNASSIGNED;
    protected HistoryLog.Channel channel;
    DisplayPacket.Reading picture;
    net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Picture dashboardPicture;
    long expires, requestedAt = Long.MIN_VALUE;
    long requestToken;

    protected PanelEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type,pos,state); }
    protected String saveMetric() {
        return metric == DisplaySystem.Metric.POWER ? "SUPPLY" : metric.name();
    }
    protected void restore(String key) {
        // Old panels saved POWER even when the player had never configured them.
        if (key.equals("POWER")) {
            metric = DisplaySystem.Metric.UNASSIGNED;
        } else if (key.equals("SUPPLY")) {
            metric = DisplaySystem.Metric.POWER;
        } else {
            try { metric = DisplaySystem.Metric.valueOf(key); }
            catch (IllegalArgumentException ex) { metric = DisplaySystem.Metric.UNASSIGNED; }
        }
    }
    protected void restoreChannel(String device, String input,String resource) {
        channel = null;
        if (device.isEmpty() || input.isEmpty()) return;
        try { channel = new HistoryLog.Channel(UUID.fromString(device),StarterRule.Input.valueOf(input),resource); }
        catch (IllegalArgumentException ignored) { }
    }
    void configure(DisplaySystem.Metric selected, HistoryLog.Channel source) {
        board=null;
        if(!profile.playlist().isEmpty())profile=new DisplayProfile(profile.revision()+1,profile.name(),profile.scale(),profile.brightness(),profile.interactive(),java.util.List.of(),profile.interval(),0);
        metric = selected;
        channel = source;
        setChanged();
    }
}
