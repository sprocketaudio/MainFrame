package net.sprocketgames.mainframe.wear;

import net.minecraft.world.item.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;

final class NativeVisor extends Item {
    NativeVisor(Properties props){super(props.stacksTo(1));}
    @Override public EquipmentSlot getEquipmentSlot(ItemStack stack){return EquipmentSlot.HEAD;}
    static java.util.function.Supplier<Item> register(String id){
        return Visors.ITEMS.register(id,()->new NativeVisor(new Properties()));
    }
    @Override public boolean isBarVisible(ItemStack item){return true;}
    @Override public net.minecraft.world.InteractionResultHolder<ItemStack> use(
            net.minecraft.world.level.Level level,net.minecraft.world.entity.player.Player player,net.minecraft.world.InteractionHand hand){
        if(player.isShiftKeyDown())return super.use(level,player,hand);
        if(level.isClientSide)NativeDisplay.openQuickMenu(hand);
        return net.minecraft.world.InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
    }
    @Override public int getBarWidth(ItemStack item){return Math.round(13f*Visors.battery(item)/Visors.capacity(item));}
    @Override public int getBarColor(ItemStack item){return 0x80e0c0;}
    static void copy(net.minecraft.nbt.CompoundTag source,net.minecraft.nbt.CompoundTag target){
        for(String key:source.getAllKeys())if(key.startsWith("mf_field_"))target.putString(key,data(source,key));
    }
    static String data(net.minecraft.nbt.CompoundTag tag,String key){return tag.getString(key);}
    static float damage(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e){return e.getNewDamage();}
    static boolean sheared(net.minecraft.world.entity.LivingEntity mob){return mob instanceof net.minecraft.world.entity.animal.Sheep s && s.isSheared();}
    static boolean unsheared(net.minecraft.world.entity.LivingEntity mob){return mob instanceof net.minecraft.world.entity.animal.Sheep s && !s.isSheared();}
    static net.neoforged.neoforge.attachment.AttachmentType<java.util.Set<Long>> specimens(){
        com.mojang.serialization.Codec<java.util.Set<Long>> codec=com.mojang.serialization.Codec.LONG.listOf().xmap(java.util.HashSet::new,java.util.List::copyOf);
        return net.neoforged.neoforge.attachment.AttachmentType.<java.util.Set<Long>>builder(()->new java.util.HashSet<Long>()).serialize(codec).build();
    }
    static void energy(IEventBus bus){
        bus.addListener((RegisterCapabilitiesEvent event)->{
            event.registerItem(Capabilities.EnergyStorage.ITEM,(stack,access)->new net.neoforged.neoforge.energy.ComponentEnergyStorage(stack,
                    Visors.ENERGY.get(),Visors.BATTERY,512,0),Visors.basic());
        });
    }
}
