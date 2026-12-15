package net.sprocketgames.mainframe.audio;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.sprocketgames.mainframe.audio.MachineMix.Voice;
import net.sprocketgames.mainframe.hardware.ComputerAudio;
import net.sprocketgames.mainframe.hardware.power.ThermalAudio;
import net.sprocketgames.mainframe.manufacturing.ManufacturingAudio;
import net.sprocketgames.mainframe.manufacturing.NativeMachine;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
public final class MachineryClient {
    private static final MachineMix<BlockEntity> MIX=new MachineMix<>(Source::new);
    private static final List<NativeMachine> machines=new ArrayList<>();
    private static ClientLevel level;
    private static int discovery;
    private static volatile boolean reloaded;

    public static void soundEngineLoaded(){reloaded=true;}

    @SubscribeEvent
    static void disconnect(ClientPlayerNetworkEvent.LoggingOut event){reset(null);}

    // The server sends this one-shot through vanilla sound delivery, outside the loop mixer.
    @SubscribeEvent
    static void steamRelease(PlayLevelSoundEvent.AtPosition event){
        if(!(event.getLevel() instanceof ClientLevel) || event.getSource()!=SoundSource.BLOCKS
                || event.getSound()==null || event.getSound().value()!=MachineSounds.sound(Voice.STEAM_RELEASE))return;
        float gain=MachineSounds.VOLUME.get().floatValue();
        if(gain<=0)event.setCanceled(true);
        else event.setNewVolume(event.getNewVolume()*gain);
    }

    private static void reset(ClientLevel next){
        MIX.clear();
        machines.clear();
        discovery=0;
        level=next;
    }

    private static BlockEntity loaded(BlockPos pos){
        var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk==null?null:chunk.getBlockEntities().get(pos);
    }
    private static boolean present(BlockEntity entity){
        return !entity.isRemoved() && loaded(entity.getBlockPos())==entity;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event){
        var game=Minecraft.getInstance();
        if(reloaded || level!=game.level){
            reloaded=false;
            reset(game.level);
        }
        if(level==null)return;
        var camera=game.getCameraEntity();
        float volume=MachineSounds.VOLUME.get().floatValue();
        if(camera==null || volume<=0 || game.options.getSoundSourceVolume(SoundSource.MASTER)<=0
                || game.options.getSoundSourceVolume(SoundSource.BLOCKS)<=0){
            reset(level);
            return;
        }
        if(game.isPaused())return;
        var listener=camera.getEyePosition();
        if(discovery--<=0){
            machines.clear();
            MachineActivity.nearby(level,listener,MachineMix.MACHINE_RANGE+2,entity->{
                if(entity instanceof NativeMachine machine)machines.add(machine);
            });
            discovery=4;
        }
        for(var machine:machines){
            if(present(machine))MIX.offer(machine,ManufacturingAudio.sample(machine),machine.getBlockPos().distToCenterSqr(listener));
        }
        MachineActivity.readings(level).forEach((pos,meter)->{
            var entity=loaded(pos);
            if(entity==null || entity.isRemoved())return;
            if(meter.voice()==Voice.COMPUTER){
                if(!ComputerAudio.anchor(entity))return;
            }else if(ThermalAudio.anchor(entity)!=meter.voice() || !entity.getBlockState().getValue(BlockStateProperties.LIT))return;
            MIX.offer(entity,MachineMix.operating(meter.voice(),meter.percent()),pos.distToCenterSqr(listener));
        });
        MIX.tick(volume,MachineryClient::present);
    }

    private static final class Source extends AbstractTickableSoundInstance implements MachineMix.Track {
        private final SoundManager manager=Minecraft.getInstance().getSoundManager();

        Source(BlockEntity entity,Voice voice,float gain,float speed){
            super(MachineSounds.sound(voice),SoundSource.BLOCKS,RandomSource.create());
            var pos=entity.getBlockPos();
            x=pos.getX()+.5;
            y=pos.getY()+.5;
            z=pos.getZ()+.5;
            looping=voice!=Voice.COMPRESSION;
            adjust(gain,speed);
            manager.play(this);
        }
        // One mixer updates all moving levels before the sound engine's next tick.
        @Override public void tick(){}
        @Override public boolean live(){return !isStopped() && manager.isActive(this);}
        @Override public void adjust(float gain,float speed){volume=gain;pitch=speed;}
        @Override public void close(){stop();manager.stop(this);}
    }

    private MachineryClient(){}
}
