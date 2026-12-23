package net.sprocketgames.mainframe.wear;

import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** Resolve the optional Curios inventory without linking its API on vanilla installs. */
final class Accessory {
    private static java.util.function.Function<ServerPlayer,ItemStack> lookup=initialise();
    private static java.util.function.Function<ServerPlayer,ItemStack> initialise(){
        if(ModList.get().isLoaded("curios")){
            try{
                var api=Class.forName("top.theillusivec4.curios.api.CuriosApi");
                var inventory=api.getMethod("getCuriosInventory",LivingEntity.class);
                var find=Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler")
                        .getMethod("findCurios",String[].class);
                var stack=Class.forName("top.theillusivec4.curios.api.SlotResult").getMethod("stack");
                return p->{
                    try{
                        var holder=(Optional<?>)inventory.invoke(null,p);
                        if(holder.isPresent()){
                            var slots=(java.util.List<?>)find.invoke(holder.get(),(Object)new String[]{"head"});
                            for(var slot:slots){
                                var item=(ItemStack)stack.invoke(slot);
                                if(Visors.isVisor(item))return item;
                            }
                        }
                    }catch(ReflectiveOperationException | RuntimeException e){
                        lookup=unused->ItemStack.EMPTY;
                        com.mojang.logging.LogUtils.getLogger().warn("Curios inventory unavailable",e);
                    }
                    return ItemStack.EMPTY;
                };
            }catch(ReflectiveOperationException | LinkageError e){com.mojang.logging.LogUtils.getLogger().warn("Curios API unavailable",e);}
        }
        return p->ItemStack.EMPTY;
    }
    static ItemStack find(ServerPlayer p){return lookup.apply(p);}
}
