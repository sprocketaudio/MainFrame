package net.sprocketgames.mainframe;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;

final class CinderSaltsItem extends Item {
    CinderSaltsItem(Properties properties) {
        super(properties);
    }

    @Override
    public int getBurnTime(ItemStack stack, RecipeType<?> type, net.minecraft.world.level.block.entity.FuelValues fuelValues) {
        return type == null || type == RecipeType.SMELTING || type == RecipeType.BLASTING || type == RecipeType.SMOKING ? 2400 : 0;
    }
}
