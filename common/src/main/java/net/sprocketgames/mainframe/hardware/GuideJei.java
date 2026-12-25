package net.sprocketgames.mainframe.hardware;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.sprocketgames.mainframe.hardware.power.PowerRegistration;
import net.sprocketgames.mainframe.core.ThermalPlant.Fuel;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue;

public abstract class GuideJei implements IModPlugin {
    private static void fuelInfo(IRecipeRegistration registration,ItemStack stack,Component details){
        registration.addItemStackInfo(stack,details);
        registration.addItemStackInfo(ProductionCatalogue.stack("mainframe:combustion_fuel_input",1),
                stack.getHoverName().copy().append(" ").append(details));
    }
    private static <T> void steamInfo(IRecipeRegistration registration,mezz.jei.api.helpers.IPlatformFluidHelper<T> helper){
        registration.addIngredientInfo(helper.create(net.sprocketgames.mainframe.hardware.power.SteamFluid.STEAM,1000),
                helper.getFluidIngredientType(),Component.translatable("mainframe.jei.thermal.steam"));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        steamInfo(registration,registration.getJeiHelpers().getPlatformFluidHelper());
        for(var port:List.of("combustion_water_feed","combustion_fluid_input","combustion_fluid_output","reservoir_input"))
            registration.addItemStackInfo(ProductionCatalogue.stack("mainframe:"+port,1),
                    Component.translatable("mainframe.tooltip.purpose."+port));
        registration.addItemStackInfo(ProductionCatalogue.stack("mainframe:combustion_controller",1),
                Component.translatable("mainframe.board.rules_combustion_chamber"),Component.translatable("mainframe.jei.thermal.steam"));
        for(var fuel:Fuel.values()){
            var details=Component.translatable("mainframe.jei.thermal.fuel",fuel.heat,fuel.ticks/20,fuel.temperature)
                    .append(" ").append(Component.translatable(fuel==Fuel.SALTS?
                            "mainframe.jei.thermal.steam":"mainframe.jei.thermal.water"));
            if(fuel==Fuel.CHARCOAL_BLOCK){
                for(var item:BuiltInRegistries.ITEM.getTagOrEmpty(PowerRegistration.CHARCOAL_BLOCKS))
                    fuelInfo(registration,new ItemStack(item.value()),details);
            }else fuelInfo(registration,ProductionCatalogue.stack(fuel.item,1),details);
        }
        for(var material:List.of("null_quartz","null_quartz_ore","budding_null_quartz","null_quartz_cluster"))
            registration.addItemStackInfo(ProductionCatalogue.stack("mainframe:"+material,1),
                    Component.translatable("mainframe.tooltip.purpose."+material));
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        net.sprocketgames.mainframe.terminal.ItemPickerOrder.setRanks(itemRanks(runtime));
        GuideAccess.setItemOverlay(() -> hoveredItem(runtime), runtime.getIngredientListOverlay()::hasKeyboardFocus);
    }

    @Override
    public void onRuntimeUnavailable() {
        net.sprocketgames.mainframe.terminal.ItemPickerOrder.setRanks(java.util.Map.of());
        GuideAccess.setItemOverlay(() -> null, () -> false);
    }

    private static java.util.Map<String,Integer> itemRanks(IJeiRuntime runtime) {
        var ranks=new java.util.LinkedHashMap<String,Integer>();
        try {
            // JEI exposes the current search through its public API. Read the same
            // sorted list with an empty query without changing the visible search box.
            var api=runtime.getIngredientFilter();
            var field=api.getClass().getDeclaredField("ingredientFilter");
            field.setAccessible(true);
            var filter=field.get(api);
            var list=filter.getClass().getDeclaredMethod("getIngredientListUncached",String.class);
            list.setAccessible(true);
            try(var ingredients=(java.util.stream.Stream<?>)list.invoke(filter,"")){
                ingredients.forEachOrdered(value->{
                    if(value instanceof ITypedIngredient<?> ingredient)
                        ingredient.getItemStack().ifPresent(stack->ranks.putIfAbsent(
                                BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),ranks.size()));
                });
            }
        } catch(ReflectiveOperationException | RuntimeException unavailable){
            com.mojang.logging.LogUtils.getLogger().debug("JEI item ordering unavailable",unavailable);
            ranks.clear();
        }
        return ranks;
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
