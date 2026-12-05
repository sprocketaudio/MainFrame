package net.sprocketgames.mainframe;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Keep the Creative tab and JEI's Creative Menu sort in the same order. */
public final class MainframeItems {
    private static final String MOD = "mainframe";
    private static final Set<String> LEGACY = Set.of("display_bus", "display_socket");
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD);
    static final List<String> ORDER = List.of(
            "basic_computer", "sensor", "actuator", "resource_interface", "terminal", "tablet", "configuration_floppy",
            "motherboard_tile", "circuit_trace", "contact_bridge", "hardware_connector", "hardware_casing", "hardware_inspection_casing",
            "cpu_control", "processor", "parallel_unit", "ram", "dense_ram", "drive_controller", "drive_platter",
            "thermoelectric_generator", "power_cable", "power_controller", "advanced_power_controller", "power_input",
            "advanced_power_input", "backup_battery", "advanced_backup_battery",
            "cooling_fin", "thermal_conductor", "coolant_port", "coolant_pipe", "coolant_reservoir", "reservoir_glass",
            "reservoir_input", "reservoir_output", "reservoir_supply", "reservoir_return",
            "graphics_controller", "graphics_processor", "graphics_capacity", "graphics_output", "display_panel",
            "display_patch_lead", "display_cable", "concealed_display_cable", "compact_display_bus",
            "freestanding_display_bus", "standard_display_bus", "advanced_display_bus",
            "network_controller", "wiring_tool", "patch_lead", "network_cable", "fibre_cable", "concealed_network_cable",
            "compact_network_switch", "freestanding_network_switch", "network_switch", "advanced_network_switch",
            "network_router", "group_hub", "wireless_bridge",
            "communications_array", "antenna_element", "quantum_antenna",
            "material_synthesiser", "induction_furnace",
            "circuit_board", "silicon_wafer", "integrated_circuit", "battery_cell");

    private MainframeItems() {}

    public static void install(IEventBus bus) {
        TABS.register(MOD, () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.mainframe"))
                .icon(() -> BuiltInRegistries.ITEM.stream()
                        .filter(item -> BuiltInRegistries.ITEM.getKey(item).toString().equals("mainframe:cpu_control"))
                        .findFirst().map(ItemStack::new).orElse(ItemStack.EMPTY))
                .displayItems((params, output) -> BuiltInRegistries.ITEM.stream()
                        .filter(MainframeItems::visible)
                        .sorted(Comparator.comparingInt(MainframeItems::rank).thenComparing(MainframeItems::path))
                        .forEach(output::accept))
                .build());
        TABS.register(bus);
    }

    private static boolean visible(Item item) {
        var id = BuiltInRegistries.ITEM.getKey(item);
        return id.getNamespace().equals(MOD) && !LEGACY.contains(id.getPath());
    }

    private static int rank(Item item) {
        int index = ORDER.indexOf(path(item));
        return index < 0 ? ORDER.size() : index;
    }

    private static String path(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getPath();
    }
}
