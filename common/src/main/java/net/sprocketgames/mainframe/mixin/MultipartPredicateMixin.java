package net.sprocketgames.mainframe.mixin;

import java.util.function.Predicate;
import java.util.Map;
import java.util.AbstractMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Older model loaders request the same selector predicate for every state of a block. */
@Pseudo
@Mixin(targets="net.minecraft.client.renderer.block.model.multipart.Selector",remap=false)
abstract class MultipartPredicateMixin {
    @Unique private volatile Map.Entry<StateDefinition<Block,BlockState>,Predicate<BlockState>> mainframe$predicate;

    @Inject(method="getPredicate",at=@At("HEAD"),cancellable=true,require=1)
    private void mainframe$reuse(StateDefinition<Block,BlockState> definition,
                                 CallbackInfoReturnable<Predicate<BlockState>> callback){
        var cached=mainframe$predicate;
        if(cached!=null && cached.getKey()==definition)callback.setReturnValue(cached.getValue());
    }
    @Inject(method="getPredicate",at=@At("RETURN"),require=1)
    private void mainframe$remember(StateDefinition<Block,BlockState> definition,
                                    CallbackInfoReturnable<Predicate<BlockState>> callback){
        if(BuiltInRegistries.BLOCK.getKey(definition.getOwner()).getNamespace().equals("mainframe"))
            mainframe$predicate=new AbstractMap.SimpleImmutableEntry<>(definition,callback.getReturnValue());
    }
}
