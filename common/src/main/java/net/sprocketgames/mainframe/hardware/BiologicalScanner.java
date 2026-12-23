package net.sprocketgames.mainframe.hardware;

import com.mojang.serialization.Codec;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Preserve old inventories and charge components when a world is upgraded. */
public abstract class BiologicalScanner extends Item {
    public static final int CAPACITY=32000;
    private static final DeferredRegister<DataComponentType<?>> TYPES=DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,"mainframe");
    public static final Supplier<DataComponentType<Integer>> ENERGY=TYPES.register("scanner_energy",
            ()->DataComponentType.<Integer>builder().persistent(Codec.intRange(0,CAPACITY))
                    .networkSynchronized(ByteBufCodecs.VAR_INT).build());
    public BiologicalScanner(Properties properties){super(properties.stacksTo(1));}
    public static void install(IEventBus bus){TYPES.register(bus);}
}
