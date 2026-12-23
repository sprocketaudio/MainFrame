package net.sprocketgames.mainframe.watch;

import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

final class Lockdown extends MobEffect {
    private static final int TICKS=60;
    private static final DeferredRegister<MobEffect> EFFECTS=DeferredRegister.create(Registries.MOB_EFFECT,"mainframe");
    private static final DeferredHolder<MobEffect,Lockdown> EFFECT=EFFECTS.register("electrical_lockdown",Lockdown::new);

    private Lockdown(){
        super(MobEffectCategory.HARMFUL,0xb477ff);
        var id=NativeAbility.id("electrical_lockdown");
        for(var attribute:java.util.List.of(Attributes.MOVEMENT_SPEED,Attributes.FLYING_SPEED,Attributes.JUMP_STRENGTH))
            addAttributeModifier(attribute,id,-1,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    static void install(IEventBus bus){
        EFFECTS.register(bus);
        NeoForge.EVENT_BUS.addListener((EntityTickEvent.Pre event)->{
            if(event.getEntity() instanceof LivingEntity living && living.hasEffect(EFFECT))stop(living);
        });
    }

    static void apply(ServerPlayer player,LivingEntity target){
        if(!target.isAlive() || BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(target.getType()).is(Tags.EntityTypes.BOSSES)
                || target instanceof Player && !Ability.pvpLockdown.get())return;
        if(target.addEffect(new MobEffectInstance(EFFECT,TICKS,0,false,false,false),player)){
            stop(target);
            WatchEffects.lockdown(target);
        }
    }

    // Remove momentum without suppressing gravity, turning, attacks or other AI.
    private static void stop(LivingEntity living){
        var v=living.getDeltaMovement();
        if(v.x!=0 || v.z!=0 || v.y>0)living.setDeltaMovement(0,Math.min(0,v.y),0);
    }
}
