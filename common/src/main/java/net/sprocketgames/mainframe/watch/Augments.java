package net.sprocketgames.mainframe.watch;

import java.util.EnumMap;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Augments {
    private Augments(){}
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems("mainframe");
    private static final DeferredRegister<DataComponentType<?>> TYPES=DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,"mainframe");
    // Dedicated component keeps the sockets private from vanilla container interactions.
    static final Supplier<DataComponentType<ItemContainerContents>> CONTENTS=TYPES.register("watch_sockets",
            ()->DataComponentType.<ItemContainerContents>builder().persistent(ItemContainerContents.CODEC)
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC).build());
    private static final EnumMap<Ability,Supplier<? extends Item>> modules=new EnumMap<>(Ability.class);

    static void install(IEventBus bus){
        for(var ability:Ability.values())
            modules.put(ability,ITEMS.registerItem(ability.id()+"_augment",p->new Item(p.stacksTo(1))));
        ITEMS.register(bus);
        TYPES.register(bus);
        AugmentMenu.install(bus);
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e)->{
            // Leave the offhand fallback passive during normal interactions.
            if(e.getHand()!=InteractionHand.MAIN_HAND || !Watches.isWatch(e.getItemStack()) || e.getEntity().isSpectator())return;
            if(e.getEntity() instanceof ServerPlayer player)
                player.openMenu(new SimpleMenuProvider((id,inventory,who)->new AugmentMenu(id,inventory),
                        Component.translatable("mainframe.watch.install")));
            e.setCancellationResult(InteractionResult.SUCCESS);
            e.setCanceled(true);
        });
    }
    public static Item item(Ability a){return modules.get(a).get();}
    public static Ability ability(ItemStack stack){
        if(!stack.isEmpty())for(var entry:modules.entrySet())if(stack.is(entry.getValue().get()))return entry.getKey();
        return null;
    }
    static ItemStack stack(ItemStack watch,int slot){
        var contents=watch.getOrDefault(CONTENTS.get(),ItemContainerContents.EMPTY);
        return slot>=0 && slot<3 && slot<contents.getSlots()?contents.getStackInSlot(slot):ItemStack.EMPTY;
    }
    public static Ability at(ItemStack watch,int slot){return ability(stack(watch,slot));}
    public static String[] icon(Ability a){return ModuleArt.icon(a);}
    public static int tint(Ability a){return ModuleArt.tint(a);}
}
