package net.sprocketgames.mainframe.hardware;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.sprocketgames.mainframe.client.ControlText;
import net.sprocketgames.mainframe.core.BridgeTopology;
import net.sprocketgames.mainframe.core.ComputingResources;
import net.sprocketgames.mainframe.core.GraphicsCard;
import net.sprocketgames.mainframe.core.CpuThermals;
import net.sprocketgames.mainframe.core.CoolantReservoir;
import net.sprocketgames.mainframe.runtime.NetworkConfig;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.PowerAssembly;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.sprocketgames.mainframe.core.WorkEnergy;
import net.sprocketgames.mainframe.core.RecordingPool;
import net.sprocketgames.mainframe.hardware.wiring.CableKind;
import net.sprocketgames.mainframe.terminal.ConfigurationFloppy;
import net.sprocketgames.mainframe.terminal.StationPlatform;

@EventBusSubscriber(modid = "mainframe", value = Dist.CLIENT)
final class InventoryTooltips {
    private static final int ACCENT = 0xc4aa78;
    private static final String TIP = "mainframe.tooltip.";
    static net.minecraft.network.chat.MutableComponent platterSummary(String contents) {
        // Older carried platters store an English label in the summary. Keep the stored string readable.
        for(var assignment:net.sprocketgames.mainframe.core.StorageUsage.Assignment.values()){
            String id=assignment.id();
            String prefix=Character.toUpperCase(id.charAt(0))+id.substring(1);
            if(contents.startsWith(prefix+" · "))
                return Component.translatable("mainframe.station.production."+assignment.label())
                        .append(contents.substring(prefix.length()));
        }
        return Component.literal(contents);
    }

    private InventoryTooltips() {}

    @SubscribeEvent
    static void describe(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        var name = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!name.getNamespace().equals("mainframe")) return;
        String id = name.getPath();
        String description = TIP + "purpose." + id;
        if (!I18n.exists(description)) return;

        var client = Minecraft.getInstance();
        var lines = event.getToolTip();
        var cable = CableKind.of(stack);
        var number = NumberFormat.getIntegerInstance(Locale.UK);
        Object value = cable == null ? switch (id) {
            case "graphics_capacity" -> ComputingResources.memory(GraphicsCard.MEMORY_CAPACITY);
            case "graphics_processor" -> ComputingResources.gpu(GraphicsCard.Processor.STANDARD.capacity());
            case "matrix_processor" -> ComputingResources.gpu(GraphicsCard.Processor.MATRIX.capacity());
            case "thermoelectric_generator" -> number.format(Thermoelectric.MAX_OUTPUT);
            case "thermoelectric_output" -> number.format(ThermalPlant.OUTPUT_RATE);
            case "processor" -> CpuThermals.baseCapacity(1);
            case "power_controller" -> number.format(PowerAssembly.STANDARD_RATE);
            case "advanced_power_controller" -> number.format(PowerAssembly.ADVANCED_RATE);
            case "backup_battery" -> number.format(PowerAssembly.BATTERY_CAPACITY);
            case "advanced_backup_battery" -> number.format(PowerAssembly.ADVANCED_BATTERY_CAPACITY);
            case "antenna_element" -> HardwareSurvey.BLOCKS_PER_ANTENNA;
            case "network_controller" -> HardwareSurvey.ADDRESSES_PER_CONTROLLER;
            case "wireless_bridge" -> number.format(BridgeTopology.RANGE);
            case "drive_platter" -> ComputingResources.memory((long) RecordingPool.PER_PLATTER * ComputingResources.RECORD_MB);
            default -> "";
        } : number.format(cable.reach());
        Object detail = switch (id) {
            case "processor" -> number.format(WorkEnergy.ratedCpu(CpuThermals.baseCapacity(1),0)
                    -WorkEnergy.idleDemand(CpuThermals.baseCapacity(1),0));
            case "graphics_processor" -> number.format(GraphicsCard.Processor.STANDARD.fullLoad());
            case "matrix_processor" -> number.format(GraphicsCard.Processor.MATRIX.fullLoad());
            default -> GraphicsCard.DISPLAY_SLOTS_PER_MEMORY;
        };
        add(client, lines, Component.translatable(description, value, detail).withStyle(ChatFormatting.GRAY));
        if (GuideAccess.forItem(stack) != null) add(client, lines, GuideAccess.shortcutHint(ACCENT));
        if (ConfigurationFloppy.isFloppy(stack)) {
            add(client, lines, ConfigurationFloppy.description(stack).copy().withStyle(ChatFormatting.GRAY));
        } else if (id.equals("drive_platter")) {
            String contents = StationPlatform.text(stack, "platterSummary");
            if (!contents.isEmpty()) add(client, lines, platterSummary(contents).withStyle(ChatFormatting.GRAY));
        }

        String usage = "mainframe.hint." + id;
        String distributor = cable == CableKind.POWER ? null : cable != null ? (cable.display() ? "display_bus" : "network_switch")
                : switch (id) {
                    case "concealed_network_cable" -> "network_switch";
                    case "concealed_display_cable" -> "display_bus";
                    default -> null;
                };
        boolean hasUsage = I18n.exists(usage);
        var controls = new ArrayList<String>(3);
        if (I18n.exists(TIP + "controls." + id)) controls.add(id);
        switch (id) {
            case "power_controller", "advanced_power_controller",
                    "drive_controller", "network_controller", "graphics_controller", "communications_array" -> controls.add("inspect");
            case "reservoir_supply", "reservoir_return" -> controls.add("reservoir");
            case "compact_network_switch", "network_switch", "advanced_network_switch", "compact_display_bus",
                    "standard_display_bus", "advanced_display_bus" -> controls.add("reverse");
            case "material_synthesiser", "bio_synthesiser", "induction_furnace", "mineral_extractor", "industrial_press", "laser_fabricator" -> controls.add("machine");
            case "thermal_regulator", "resonance_controller", "reagent_injector", "attachment_connector" -> controls.add("attached_machine");
        }
        if (cable != null) controls.add(cable.patch() ? "patch" : "route");
        switch (id) {
            case "thermoelectric_generator", "power_distributor", "power_input", "advanced_power_input", "basic_computer", "sensor", "actuator", "terminal", "display_panel", "graphics_output",
                    "network_controller", "network_router", "wireless_bridge", "group_hub", "display_socket",
                    "compact_network_switch", "network_switch", "advanced_network_switch", "freestanding_network_switch",
                    "compact_display_bus", "standard_display_bus", "advanced_display_bus", "freestanding_display_bus",
                    "material_synthesiser", "bio_synthesiser", "induction_furnace", "mineral_extractor", "industrial_press", "laser_fabricator", "thermal_regulator",
                    "resonance_controller", "reagent_injector", "attachment_connector" -> controls.add("unplug");
        }
        var processor=switch(id){
            case "matrix_processor" -> GraphicsCard.Processor.MATRIX;
            case "graphics_processor" -> GraphicsCard.Processor.STANDARD;
            default -> null;
        };
        if (!hasUsage && distributor == null && controls.isEmpty() && processor==null && !id.equals("processor")
                && !id.equals("thermoelectric_cell")) return;
        // JEI may index stacks on a worker thread, where polling the window and baking font glyphs are unsafe.
        if (!client.isSameThread() || !TooltipKeys.shiftDown()) {
            add(client, lines, Component.translatable(TIP + "expand").withColor(ACCENT));
            return;
        }
        if(processor!=null)add(client,lines,Component.translatable(TIP+"gpu_cost",
                NumberFormat.getNumberInstance().format(processor.fePerWork())).withStyle(ChatFormatting.GRAY));
        if(id.equals("processor"))add(client,lines,Component.translatable(TIP+"cpu_cost",
                NumberFormat.getNumberInstance().format(WorkEnergy.MODULAR_COST/(double)WorkEnergy.QUARTERS_PER_FE)).withStyle(ChatFormatting.GRAY));
        if(id.equals("thermoelectric_cell") && client.level!=null){
            int flow=NetworkConfig.circulationRate();
            if(flow>0){
                var water=NetworkConfig.coolant();
                double contact=Math.min(ThermalPlant.CELL_CONTACT,ThermalPlant.bankFilm(NetworkConfig.thermals()));
                int cold=30;
                add(client,lines,Component.translatable(TIP+"cell_conditions",flow,cold).withStyle(ChatFormatting.GRAY));
                for(boolean steam:new boolean[]{false,true}){
                    int hot=steam?160:80;
                    var medium=steam?CoolantReservoir.steamFor(water):water;
                    int output=ThermalPlant.referenceOutput(medium,water,flow,contact,hot,cold);
                    add(client,lines,Component.translatable(TIP+"cell_example",Component.translatable(
                            steam?"fluid.mainframe.steam":"block.minecraft.water"),hot,number.format(output)).withColor(ACCENT));
                }
            }
        }
        var use = ControlText.action(client.options.keyUse, true).withColor(ACCENT);
        var sneak = ControlText.sneak(client.options.keyShift, true).withColor(ACCENT);
        var useMid = ControlText.action(client.options.keyUse, false).withColor(ACCENT);
        var sneakMid = ControlText.sneak(client.options.keyShift, false).withColor(ACCENT);
        if (hasUsage || distributor != null) {
            heading(client, lines, "usage");
            if (hasUsage) add(client, lines, Component.translatable(usage, use, sneak).withStyle(ChatFormatting.GRAY));
            if (distributor != null) add(client, lines, Component.translatable(TIP + "cable_rule",
                    Component.translatable("block.mainframe." + distributor)).withStyle(ChatFormatting.GRAY));
        }
        if (!controls.isEmpty()) {
            heading(client, lines, "controls");
            for (var key : controls)
                add(client, lines, Component.translatable(TIP + "controls." + key, use, sneak, useMid, sneakMid)
                        .withStyle(ChatFormatting.GRAY));
        }
    }

    private static void heading(Minecraft client, List<Component> lines, String section) {
        lines.add(Component.empty());
        add(client, lines, Component.translatable(TIP + section).withColor(ACCENT));
    }

    private static void add(Minecraft client, List<Component> lines, Component text) {
        if (!client.isSameThread()) {
            lines.add(text);
            return;
        }
        int width = Math.clamp(client.getWindow().getGuiScaledWidth() - 20, 80, 240);
        for (var part : client.font.getSplitter().splitLines(text, width, Style.EMPTY)) {
            var line = Component.empty();
            part.visit((style, content) -> {
                line.append(Component.literal(content).setStyle(style));
                return Optional.empty();
            }, Style.EMPTY);
            lines.add(line);
        }
    }
}
