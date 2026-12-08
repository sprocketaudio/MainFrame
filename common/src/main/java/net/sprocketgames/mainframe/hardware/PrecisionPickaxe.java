package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.core.component.DataComponents;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@EventBusSubscriber(modid = "mainframe")
public final class PrecisionPickaxe {
    private PrecisionPickaxe() {}

    @SubscribeEvent
    public static void ensureHeldEnchantment(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if(!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player))return;
        ensureSilkTouch(player.getMainHandItem(),player.registryAccess());
        ensureSilkTouch(player.getOffhandItem(),player.registryAccess());
    }

    public static void ensureSilkTouch(ItemStack tool,HolderLookup.Provider registries){
        if (!BuiltInRegistries.ITEM.getKey(tool.getItem()).toString().equals("mainframe:precision_pickaxe")) return;
        var enchantments=withSilkTouch(tool,registries.lookupOrThrow(Registries.ENCHANTMENT));
        if(!enchantments.equals(tool.get(DataComponents.ENCHANTMENTS)))tool.set(DataComponents.ENCHANTMENTS,enchantments);
    }

    public static ItemEnchantments withSilkTouch(ItemStack tool,HolderLookup.RegistryLookup<Enchantment> lookup){
        var silkTouch = lookup.getOrThrow(Enchantments.SILK_TOUCH);
        var original = tool.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        var enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        for (var entry : original.entrySet()) {
            if (Enchantment.areCompatible(silkTouch, entry.getKey())) enchantments.set(entry.getKey(), entry.getIntValue());
        }
        enchantments.set(silkTouch, 1);
        return enchantments.toImmutable();
    }

    public static ItemEnchantments silkTouchEnchantments(HolderLookup.Provider registries) {
        var silkTouch = registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH);
        var enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        enchantments.set(silkTouch, 1);
        return enchantments.toImmutable();
    }

    @SubscribeEvent
    public static void crafted(PlayerEvent.ItemCraftedEvent event) {
        ItemStack result = event.getCrafting();
        if (!BuiltInRegistries.ITEM.getKey(result.getItem()).toString().equals("mainframe:precision_pickaxe")) return;

        ItemStack source = ItemStack.EMPTY;
        var inventory = event.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack candidate = inventory.getItem(slot);
            if (candidate.is(net.minecraft.world.item.Items.DIAMOND_PICKAXE)) {
                source = candidate;
                break;
            }
        }
        if (source.isEmpty()) return;

        result.setDamageValue(source.getDamageValue());
        Holder<Enchantment> silkTouch = event.getEntity().registryAccess()
                .lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH);
        ItemEnchantments sourceEnchantments = source.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        var enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        for (var entry : sourceEnchantments.entrySet()) {
            if (Enchantment.areCompatible(silkTouch, entry.getKey()))
                enchantments.set(entry.getKey(), entry.getIntValue());
        }
        enchantments.set(silkTouch, 1);
        result.set(DataComponents.ENCHANTMENTS, enchantments.toImmutable());
    }
}
