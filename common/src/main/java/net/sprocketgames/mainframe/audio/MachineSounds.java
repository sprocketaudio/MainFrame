package net.sprocketgames.mainframe.audio;

import java.util.EnumMap;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.audio.MachineMix.Voice;

/** Common registration. No client sound engine or renderer references. */
public final class MachineSounds {
    private static final DeferredRegister<SoundEvent> EVENTS=DeferredRegister.create(Registries.SOUND_EVENT,"mainframe");
    private static final EnumMap<Voice,Supplier<SoundEvent>> SOUNDS=new EnumMap<>(Voice.class);
    private static final ModConfigSpec CLIENT;
    static final ModConfigSpec.DoubleValue VOLUME;
    static {
        for(var voice:Voice.values())SOUNDS.put(voice,EVENTS.register(voice.path(),SoundEvent::createVariableRangeEvent));
        var builder=new ModConfigSpec.Builder();
        VOLUME=builder.comment("Local machinery volume multiplier. Set to 0 to silence machinery.")
                .defineInRange("machineryVolume",1.0,0.0,1.0);
        CLIENT=builder.build();
    }

    public static void install(IEventBus bus,ModContainer container){
        EVENTS.register(bus);
        container.registerConfig(ModConfig.Type.CLIENT,CLIENT);
        MachineActivity.install(bus);
    }

    public static SoundEvent sound(Voice voice){return SOUNDS.get(voice).get();}
    private MachineSounds(){}
}
