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
        registration.addItemStackInfo(ProductionCatalogue.stack("mainframe:simulation_network_port",1),
                Component.translatable("mainframe.board.rules_bio_chamber"));
        registration.addItemStackInfo(ProductionCatalogue.stack("mainframe:bio_simulation_controller",1),
                Component.translatable("mainframe.board.rules_bio_chamber"),Component.translatable("mainframe.board.example_bio_chamber"));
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
