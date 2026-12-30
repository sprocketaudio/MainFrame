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
    private static final List<String> INFORMATION_ITEMS = List.of(
            "combustion_controller", "combustion_fuel_input", "combustion_water_feed",
            "combustion_fluid_input", "combustion_fluid_output", "reservoir_input",
            "reservoir_supply", "reservoir_return", "coolant_reservoir",
            "coolant_pipe", "coolant_port", "thermoelectric_controller",
            "thermoelectric_cell", "thermoelectric_output", "thermoelectric_generator",
            "palestone", "cinderstone", "mineral_flux",
            "induction_furnace", "mineral_extractor", "thermal_regulator",
            "resonance_controller", "reagent_injector", "attachment_connector",
            "industrial_press", "laser_fabricator", "material_synthesiser",
            "dimensional_transposer", "field_modulator", "compression_unit",
            "null_quartz", "budding_null_quartz", "null_quartz_cluster",
            "null_quartz_ore", "optical_visor", "software_expansion_bay",
            "device_dock", "smart_watch", "wireless_charging_station",
            "recall_pad", "resource_interface", "sensor",
            "actuator", "wireless_bridge", "network_router",
            "group_hub", "tablet", "communications_array",
            "quantum_antenna", "wiring_tool", "concealed_network_cable",
            "concealed_display_cable", "concealed_power_cable", "terminal",
            "display_panel", "graphics_output", "basic_computer",
            "advanced_computer", "cpu_control", "graphics_controller",
            "matrix_processor", "drive_platter", "power_interface",
            "power_distributor", "configuration_floppy"
    );

    private static <T> void steamInfo(IRecipeRegistration registration,mezz.jei.api.helpers.IPlatformFluidHelper<T> helper){
        registration.addIngredientInfo(helper.create(net.sprocketgames.mainframe.hardware.power.SteamFluid.STEAM,1000),
                helper.getFluidIngredientType(),Component.translatable("mainframe.jei.thermal.steam"));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        steamInfo(registration,registration.getJeiHelpers().getPlatformFluidHelper());
        for (String item : INFORMATION_ITEMS) {
            registration.addItemStackInfo(ProductionCatalogue.stack("mainframe:" + item, 1),
                    Component.translatable("mainframe.jei.info." + item));
        }
        for (var fuel : Fuel.values()) {
            var details = Component.translatable(fuel == Fuel.SALTS ? "mainframe.jei.salts_fuel" : "mainframe.jei.thermal.water")
                    .append(" ").append(Component.translatable("mainframe.jei.thermal.fuel", fuel.heat, fuel.ticks / 20, fuel.temperature));
            if (fuel == Fuel.CHARCOAL_BLOCK) {
                for (var item : BuiltInRegistries.ITEM.getTagOrEmpty(PowerRegistration.CHARCOAL_BLOCKS))
                    registration.addItemStackInfo(new ItemStack(item.value()), details);
            } else {
                registration.addItemStackInfo(ProductionCatalogue.stack(fuel.item, 1), details);
            }
        }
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
