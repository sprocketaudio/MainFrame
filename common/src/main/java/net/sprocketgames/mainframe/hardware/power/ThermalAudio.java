package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.audio.MachineMix;
import net.sprocketgames.mainframe.audio.MachineMix.Voice;
import net.sprocketgames.mainframe.audio.MachineSounds;

/** Only the two controller blocks carry the assembly's activity. */
public final class ThermalAudio {
    private ThermalAudio(){}

    // A completed phase change can fall entirely between machinery meter updates.
    static void steamRelease(ServerLevel world,BlockPos pos){
        var voice=Voice.STEAM_RELEASE;
        world.playSound(null,pos,MachineSounds.sound(voice),SoundSource.BLOCKS,voice.gain,1);
    }

    public static Voice anchor(BlockEntity entity){
        if(!(entity instanceof ThermalStationNode node) || !(node.getBlockState().getBlock() instanceof ThermalStationBlock))return null;
        return switch(node.kind()){
            case CHAMBER -> Voice.BOILER;
            case ARRAY -> Voice.ARRAY;
            default -> null;
        };
    }

    public static int activity(BlockEntity entity){
        if(!(entity instanceof ThermalStationNode node) || !(entity.getLevel() instanceof ServerLevel level)
                || node.assembly==null || !ThermalStations.current(level,node.assembly)
                || node.sampleRevision!=node.assembly.revision() || !node.getBlockState().getValue(BlockStateProperties.LIT))return 0;
        return switch(node.kind()){
            case CHAMBER -> node.burning==null?0:MachineMix.firing(node.fired,node.burning.heat);
            case ARRAY -> MachineMix.generation(node.generated);
            default -> 0;
        };
    }
}
