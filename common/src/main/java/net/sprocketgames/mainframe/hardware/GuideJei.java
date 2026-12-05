package net.sprocketgames.mainframe.hardware;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

public abstract class GuideJei implements IModPlugin {
    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        GuideAccess.setItemOverlay(() -> hoveredItem(runtime), runtime.getIngredientListOverlay()::hasKeyboardFocus);
    }

    @Override
    public void onRuntimeUnavailable() {
        GuideAccess.setItemOverlay(() -> null, () -> false);
    }

    private static ItemStack hoveredItem(IJeiRuntime runtime) {
        var grid = runtime.getIngredientListOverlay().getIngredientUnderMouse();
        if (grid.isPresent()) return grid.flatMap(ITypedIngredient::getItemStack).orElse(ItemStack.EMPTY);
        var bookmark = runtime.getBookmarkOverlay().getIngredientUnderMouse();
        if (bookmark.isPresent()) return bookmark.flatMap(ITypedIngredient::getItemStack).orElse(ItemStack.EMPTY);
        var recipes = runtime.getRecipesGui();
        return Minecraft.getInstance().screen == recipes
                ? recipes.getIngredientUnderMouse(VanillaTypes.ITEM_STACK).orElse(ItemStack.EMPTY)
                : null;
    }
}
