package net.sprocketgames.mainframe.hardware;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.advancements.criterion.ContextAwarePredicate;
import net.minecraft.advancements.criterion.EntityPredicate;
import net.minecraft.advancements.criterion.SimpleCriterionTrigger;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SynthesisTrigger extends SimpleCriterionTrigger<SynthesisTrigger.Conditions> {
    private static final DeferredRegister<net.minecraft.advancements.CriterionTrigger<?>> TRIGGERS =
            DeferredRegister.create(Registries.TRIGGER_TYPE, "mainframe");
    private static final java.util.function.Supplier<SynthesisTrigger> INSTANCE =
            TRIGGERS.register("synthesised_item", SynthesisTrigger::new);

    public static void install(IEventBus bus) { TRIGGERS.register(bus); }

    static void fire(ServerPlayer player, Predicate<String> matches) {
        INSTANCE.get().trigger(player, conditions -> matches.test(conditions.item()));
    }

    @Override public Codec<Conditions> codec() { return Conditions.CODEC; }

    public record Conditions(Optional<ContextAwarePredicate> player, String item) implements SimpleInstance {
        static final Codec<Conditions> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Conditions::player),
                Codec.STRING.fieldOf("item").forGetter(Conditions::item)
        ).apply(instance, Conditions::new));
    }
}
