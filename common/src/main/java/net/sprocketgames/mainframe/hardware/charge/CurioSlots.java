package net.sprocketgames.mainframe.hardware.charge;

import java.util.Optional;
import java.util.function.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** Resolve optional Curios once. Read live equipment slots, never cosmetic stacks. */
final class CurioSlots {
    private static BiConsumer<ServerPlayer,Consumer<Supplier<ItemStack>>> reader=init();
    static void visit(ServerPlayer player,Consumer<Supplier<ItemStack>> visitor){reader.accept(player,visitor);}
    private static BiConsumer<ServerPlayer,Consumer<Supplier<ItemStack>>> init(){
        if(ModList.get().isLoaded("curios"))try{
            var inventory=Class.forName("top.theillusivec4.curios.api.CuriosApi").getMethod("getCuriosInventory",LivingEntity.class);
            var equipped=Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler").getMethod("getEquippedCurios");
            var count=equipped.getReturnType().getMethod("getSlots");
            var stack=equipped.getReturnType().getMethod("getStackInSlot",int.class);
            return (player,visitor)->{
                try{
                    var holder=(Optional<?>)inventory.invoke(null,player);
                    if(holder.isEmpty())return;
                    var slots=equipped.invoke(holder.get());
                    int size=(int)count.invoke(slots);
                    for(int i=0;i<size;i++){
                        int index=i;
                        visitor.accept(()->{
                            try{return (ItemStack)stack.invoke(slots,index);}
                            catch(ReflectiveOperationException e){return ItemStack.EMPTY;}
                        });
                    }
                }catch(ReflectiveOperationException e){
                    reader=(p,v)->{};
                    com.mojang.logging.LogUtils.getLogger().warn("Unable to read Curios slots",e);
                }
            };
        }catch(ReflectiveOperationException | LinkageError e){com.mojang.logging.LogUtils.getLogger().warn("Curios API unavailable",e);}
        return (p,v)->{};
    }
}
