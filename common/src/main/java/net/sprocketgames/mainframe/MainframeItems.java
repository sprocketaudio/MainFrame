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
import net.sprocketgames.mainframe.software.Software;

/** Keep the Creative tab and JEI's Creative Menu sort in the same order. */
public final class MainframeItems {
    private static final String MOD = "mainframe";
    // Deferred until 0.5. Keep registry entries intact for previously placed blocks and stacks.
    private static final Set<String> DEFERRED = Set.of("biological_scanner", "synaptic_cell", "bio_synthesiser",
            "bio_simulation_controller", "simulation_network_port", "simulation_frame", "simulation_floor",
            "simulation_glass", "simulation_fluid_hatch");
    private static final Set<String> LEGACY = Set.of("display_bus", "display_socket");
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD);
    static final List<String> ORDER = List.of(
            "guide_tablet", "basic_computer", "advanced_computer", "induction_furnace", "mineral_extractor", "industrial_press", "laser_fabricator",
            "material_synthesiser", "thermoelectric_generator", "combustion_controller", "combustion_casing", "combustion_fuel_input",
            "combustion_water_feed","combustion_fluid_input", "combustion_fluid_output",
            "thermoelectric_controller", "thermoelectric_cell", "thermoelectric_output", "thermal_regulator", "reagent_injector", "resonance_controller", "attachment_connector",
            "compression_unit", "field_modulator", "dimensional_transposer", "synaptic_cell", "bio_synthesiser", "bio_simulation_controller", "simulation_network_port", "simulation_frame", "simulation_floor", "simulation_glass", "simulation_fluid_hatch",
            "sensor", "actuator", "resource_interface", "terminal", "display_panel", "tablet", "configuration_floppy", "wiring_tool", "wrench", "precision_pickaxe",
            "device_dock", "recall_pad", "optical_visor", "smart_watch",
            "blink_augment", "recall_augment", "discharge_augment", "recovery_augment", "temporal_acceleration_augment", "extended_reach_augment",
            "software_expansion_bay", "dummy_cartridge", "wireless_charging_station",

            "power_patch_lead", "power_cable", "power_distributor", "power_interface", "compact_power_socket", "power_socket", "concealed_power_cable", "cable_clip", "cable_tray", "patch_lead", "network_cable", "fibre_cable", "concealed_network_cable",
            "display_patch_lead", "display_cable", "concealed_display_cable",
            "freestanding_network_switch", "compact_network_switch", "network_switch", "advanced_network_switch",
            "freestanding_display_bus", "compact_display_bus", "standard_display_bus", "advanced_display_bus",
            "network_router", "group_hub", "wireless_bridge",
            "cooling_fin", "thermal_conductor", "coolant_port", "coolant_pipe", "coolant_reservoir", "reservoir_glass",
            "reservoir_input", "reservoir_supply", "reservoir_return",
            "conductive_plate", "optical_lens", "circuit_board", "silicon_wafer", "integrated_circuit", "advanced_integrated_circuit", "battery_cell",
            "power_regulator", "advanced_power_regulator", "dimensional_resonator",

            "motherboard_tile", "circuit_trace", "contact_bridge",
            "cpu_control", "processor", "parallel_unit",
            "power_controller", "advanced_power_controller", "power_input", "advanced_power_input",
            "backup_battery", "advanced_backup_battery",
            "ram", "dense_ram", "drive_controller", "drive_platter",
            "graphics_controller", "graphics_processor", "matrix_processor", "graphics_capacity", "graphics_output",
            "network_controller", "communications_array", "antenna_element", "quantum_antenna",
            "hardware_connector", "hardware_casing", "hardware_inspection_casing",
            "palestone", "cinderstone", "cinderglass_deposit", "silverspar_deposit", "deepslate_amethyst_ore",
            "prismarine_ore", "prismarine_crystal_ore", "glowstone_ore", "null_quartz_ore",
            "mineral_flux", "cinder_salts", "cinderglass", "silverspar", "null_quartz", "null_quartz_block",
            "budding_null_quartz", "small_null_quartz_bud", "medium_null_quartz_bud", "large_null_quartz_bud",
            "null_quartz_cluster", "amethyst_shard");

    private MainframeItems() {}

    public static Comparator<String> catalogueOrder() {
        return Comparator.comparing((String id) -> !id.startsWith("mainframe:"))
                .thenComparing(id -> id.substring(0, Math.max(0,id.indexOf(':'))))
                .thenComparingInt(id -> catalogueRank(id))
                .thenComparing(Comparator.naturalOrder());
    }

    private static int catalogueRank(String id) {
        if(!id.startsWith("mainframe:"))return Integer.MAX_VALUE;
        String path=id.substring("mainframe:".length());
        int rank=ORDER.indexOf(path);
        if(rank>=0)return rank*32;
        int module=Software.moduleIds().indexOf(path.endsWith("_module")?path.substring(0,path.length()-7):path);
        return module>=0?ORDER.indexOf("software_expansion_bay")*32+1+module:ORDER.size()*32;
    }

    public static void install(IEventBus bus) {
        TABS.register(MOD, () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.mainframe"))
                .icon(() -> BuiltInRegistries.ITEM.stream()
                        .filter(item -> BuiltInRegistries.ITEM.getKey(item).toString().equals("mainframe:cpu_control"))
                        .findFirst().map(ItemStack::new).orElse(ItemStack.EMPTY))
                .displayItems((params, output) -> BuiltInRegistries.ITEM.stream()
                        .filter(MainframeItems::visible)
                        .sorted(Comparator.comparingInt(MainframeItems::rank)
                                .thenComparingInt(Software::moduleOrder).thenComparing(MainframeItems::path))
                        .forEach(output::accept))
                .build());
        TABS.register(bus);
    }

    private static boolean visible(Item item) {
        var id = BuiltInRegistries.ITEM.getKey(item);
        return item==net.minecraft.world.item.Items.AMETHYST_SHARD || id.getNamespace().equals(MOD) && !DEFERRED.contains(id.getPath()) && !LEGACY.contains(id.getPath());
    }

    private static int rank(Item item) {
        int index = ORDER.indexOf(path(item));
        // Reserve the rank between the bay and the dummy for all functional cartridges.
        if (index < 0 && Software.isModule(item))
            return 2 * ORDER.indexOf("software_expansion_bay") + 1;
        return 2 * (index < 0 ? ORDER.size() : index);
    }

    private static String path(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getPath();
    }
}
