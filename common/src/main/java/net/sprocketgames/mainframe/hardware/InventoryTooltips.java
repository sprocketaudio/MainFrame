package net.sprocketgames.mainframe.hardware;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.sprocketgames.mainframe.wear.Visors;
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
import net.sprocketgames.mainframe.core.StarterPower;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.sprocketgames.mainframe.core.WorkEnergy;
import net.sprocketgames.mainframe.core.RecordingPool;
import net.sprocketgames.mainframe.hardware.wiring.CableKind;
import net.sprocketgames.mainframe.terminal.ConfigurationFloppy;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.software.Software;
import net.sprocketgames.mainframe.watch.Ability;
import net.sprocketgames.mainframe.watch.Augments;
import net.sprocketgames.mainframe.watch.Watches;

@EventBusSubscriber(modid = "mainframe", value = Dist.CLIENT)
final class InventoryTooltips {
    private static final int ACCENT = 0xc4aa78;
    private static final int INSTALLED = 0xc8adff;
    private static final String TIP = "mainframe.tooltip.";
    static net.minecraft.network.chat.MutableComponent platterSummary(String contents) {
        // Older carried platters store an English label in the summary. Keep the stored string readable.
        for(var assignment:net.sprocketgames.mainframe.core.StorageUsage.Assignment.values()){
            String id=assignment.id();
            String prefix=Character.toUpperCase(id.charAt(0))+id.substring(1);
            if(assignment==net.sprocketgames.mainframe.core.StorageUsage.Assignment.MINING
                    && contents.startsWith("Material Data · "))prefix="Material Data";
            if(assignment==net.sprocketgames.mainframe.core.StorageUsage.Assignment.BIOLOGICAL
                    && contents.startsWith("Biological Data · "))prefix="Biological Data";
            if(contents.startsWith(prefix+" · "))
                return Component.translatable("mainframe.station.production."+assignment.label())
                        .append(contents.substring(prefix.length()));
        }
        return Component.literal(contents);
    }

    private InventoryTooltips() {}

    static Object[] controlBindings(Minecraft client) {
        var use = ControlText.action(client.options.keyUse, true).withColor(ACCENT);
        var sneak = ControlText.sneak(client.options.keyShift, true).withColor(ACCENT);
        var useMid = ControlText.action(client.options.keyUse, false).withColor(ACCENT);
        var sneakMid = ControlText.sneak(client.options.keyShift, false).withColor(ACCENT);
        return new Object[]{use, sneak, useMid, sneakMid};
    }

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
        String module = net.sprocketgames.mainframe.software.Software.moduleId(stack);
        if (!module.isEmpty() || id.endsWith("_augment")) {
            var ability = net.sprocketgames.mainframe.watch.Augments.ability(stack);
            var icon = ability != null ? net.sprocketgames.mainframe.watch.ModuleGlyph.of(ability)
                    : net.sprocketgames.mainframe.watch.ModuleGlyph.software(module);
            if (!lines.isEmpty()) lines.set(0, Component.empty().append(icon).append(" ").append(lines.get(0)));
            explanation(client, lines, description);
            if (!expanded(client, lines)) return;
            heading(client, lines, "usage");
            if (ability != null) {
                add(client, lines, Component.translatable(TIP + "fit_augment",
                        ControlText.action(client.options.keyUse, true).withColor(ACCENT)).withStyle(ChatFormatting.GRAY));
                if (I18n.exists("mainframe.hint." + id)) explanation(client, lines, "mainframe.hint." + id);
                heading(client, lines, "requirements");
                explanation(client, lines, "mainframe.watch.requires");
                String requirement = TIP + "requires." + id;
                if (I18n.exists(requirement)) explanation(client, lines, requirement);
                if (client.level == null) return;
                var format = NumberFormat.getIntegerInstance(Locale.UK);
                stat(client, lines, "mainframe.watch.minimum", format.format(ability.minimumMips()));
                if (ability.range() > 0) stat(client, lines, TIP + "range", format.format(ability.range()));
                heading(client, lines, "consumption");
                stat(client, lines, ability.sustained() ? "mainframe.watch.cpu_active" : "mainframe.watch.cpu_burst",
                        format.format(ability.workload()));
                String cost = ability.sustained() ? "ongoing" : ability.perBlock() > 0 ? "scaled" : "cost";
                stat(client, lines, "mainframe.watch." + cost, format.format(ability.energy()), format.format(ability.perBlock()));
                if (ability.duration() > 0) stat(client, lines, TIP + "duration", format.format(ability.duration()));
                if (ability.cooldown() > 0) add(client, lines, Component.translatable("mainframe.watch.cooldown",
                        format.format(ability.cooldown())).withStyle(ChatFormatting.GOLD));
            } else {
                explanation(client, lines, TIP + "fit_module");
                String hint = "mainframe.hint." + id;
                if (module.equals("structural_analysis") && StationPlatform.provider("create"))
                    hint += ".create";
                if (I18n.exists(hint)) explanation(client, lines, hint);
                heading(client, lines, "requirements");
                explanation(client, lines, TIP + "dock_visor");
                var app = net.sprocketgames.mainframe.software.Software.app(module);
                if (app != null && (app.storage() > 0 || app.ram() > 0 || app.power() > 0)) {
                    heading(client, lines, "consumption");
                    var format = NumberFormat.getIntegerInstance(Locale.UK);
                    if (app.storage() > 0) stat(client, lines, TIP + "storage", format.format(app.storage()));
                    if (app.ram() > 0) stat(client, lines, TIP + "ram", format.format(app.ram()));
                    if (app.power() > 0) stat(client, lines, TIP + "power", format.format(app.power()));
                }
            }
            return;
        }
        if (id.equals("dummy_cartridge")) {
            add(client, lines, Component.translatable(description).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        var cable = CableKind.of(stack);
        var number = NumberFormat.getIntegerInstance(Locale.UK);
        Object value = cable == null ? switch (id) {
            case "optical_visor" -> number.format(Visors.STORAGE);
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
            case "optical_visor" -> number.format(Visors.RAM);
            case "graphics_capacity" -> Component.translatableWithFallback(
                    TIP + "display_count." + GraphicsCard.DISPLAY_SLOTS_PER_MEMORY,
                    number.format(GraphicsCard.DISPLAY_SLOTS_PER_MEMORY));
            default -> "";
        };
        add(client, lines, Component.translatable(description, value, detail).withStyle(ChatFormatting.GRAY));
        if (id.equals("basic_computer")) {
            stat(client, lines, TIP + "computer_cpu", StarterPower.MANUFACTURING_MIPS);
        } else if (id.equals("advanced_computer")) {
            int base = client.level == null ? NetworkConfig.ADVANCED_CPU.getDefault() : NetworkConfig.ADVANCED_CPU.get();
            stat(client, lines, TIP + "computer_cpu", base);
            stat(client, lines, TIP + "upgraded_cpu", base + CpuThermals.baseCapacity(1));
        }
        if (Watches.isWatch(stack)) {
            add(client, lines, Component.translatable("mainframe.charge.capacity",
                    number.format(Watches.battery(stack)), number.format(Watches.CAPACITY)).withStyle(ChatFormatting.AQUA));
        }
        if (Visors.isVisor(stack)) {
            stat(client, lines, "mainframe.charge.capacity", number.format(Visors.battery(stack)), number.format(Visors.capacity(stack)));
        }
        boolean guide = GuideAccess.forItem(stack) != null;
        if (ConfigurationFloppy.isFloppy(stack)) {
            add(client, lines, ConfigurationFloppy.description(stack).copy().withStyle(ChatFormatting.GRAY));
        } else if (id.equals("drive_platter")) {
            String contents = StationPlatform.text(stack, "platterSummary");
            if (!contents.isEmpty()) add(client, lines, platterSummary(contents).withStyle(ChatFormatting.GRAY));
        }

        // A construction guide can need more detail than the inventory tooltip.
        String usage = TIP + "usage." + id;
        if (!I18n.exists(usage)) usage = "mainframe.hint." + id;
        if (id.equals("optical_visor") && net.neoforged.fml.ModList.get().isLoaded("curios"))
            usage += ".curios";
        String distributor = cable == CableKind.POWER || cable == CableKind.POWER_PATCH ? null : cable != null ? (cable.display() ? "display_bus" : "network_switch")
                : switch (id) {
                    case "concealed_network_cable" -> "network_switch";
                    case "concealed_display_cable" -> "display_bus";
                    default -> null;
                };
        // These hints are still used in construction guides.
        boolean hasUsage = switch (id) {
            case "industrial_press", "laser_fabricator", "material_synthesiser", "induction_furnace", "mineral_extractor",
                    "hardware_casing", "hardware_inspection_casing", "power_cable" -> false;
            default -> I18n.exists(usage);
        };
        var controls = new ArrayList<String>(3);
        if (I18n.exists(TIP + "controls." + id)) controls.add(id);
        switch (id) {
            case "power_controller", "advanced_power_controller",
                    "drive_controller", "network_controller", "graphics_controller" -> controls.add("inspect");
            case "reservoir_supply", "reservoir_return" -> controls.add("reservoir");
            case "power_socket", "compact_power_socket", "compact_network_switch", "network_switch", "advanced_network_switch", "compact_display_bus",
                    "standard_display_bus", "advanced_display_bus" -> controls.add("reverse");
            case "bio_synthesiser" -> controls.add("machine");
            case "thermal_regulator", "resonance_controller", "reagent_injector", "attachment_connector" -> controls.add("attached_machine");
        }
        if (cable != null) controls.add(cable.patch() ? "patch" : "route");
        switch (id) {
            case "thermoelectric_generator", "power_distributor", "power_interface", "power_socket", "compact_power_socket", "power_input", "advanced_power_input", "basic_computer", "sensor", "actuator", "terminal", "display_panel", "graphics_output",
                    "network_controller", "network_router", "wireless_bridge", "group_hub", "display_socket",
                    "compact_network_switch", "network_switch", "advanced_network_switch", "freestanding_network_switch",
                    "compact_display_bus", "standard_display_bus", "advanced_display_bus", "freestanding_display_bus",
                    "bio_synthesiser", "thermal_regulator",
                    "resonance_controller", "reagent_injector", "attachment_connector" -> controls.add("unplug");
        }
        var processor=switch(id){
            case "matrix_processor" -> GraphicsCard.Processor.MATRIX;
            case "graphics_processor" -> GraphicsCard.Processor.STANDARD;
            default -> null;
        };
        boolean usageSection = id.equals("advanced_computer") || guide || hasUsage || distributor != null || !controls.isEmpty();
        String specs = TIP + "detail." + id;
        String required = TIP + "requires." + id;
        boolean consumption = processor != null || id.equals("processor") || id.equals("field_modulator");
        if (!usageSection && !I18n.exists(required) && !I18n.exists(specs) && !consumption) return;
        if (!expanded(client, lines)) return;
        if (usageSection) heading(client, lines, "usage");
        if (id.equals("advanced_computer"))
            add(client, lines, ControlText.hardwareShortcut().copy().withStyle(ChatFormatting.GRAY));
        var bindings = controlBindings(client);
        if (hasUsage || distributor != null) {
            if (hasUsage) add(client, lines, Component.translatable(usage, bindings).withStyle(ChatFormatting.GRAY));
            if (distributor != null) add(client, lines, Component.translatable(TIP + "cable_rule",
                    Component.translatable("block.mainframe." + distributor)).withStyle(ChatFormatting.GRAY));
        }
        if (!controls.isEmpty()) {
            for (var key : controls)
                add(client, lines, Component.translatable(TIP + "controls." + key, bindings)
                        .withStyle(ChatFormatting.GRAY));
        }
        if (guide) add(client, lines, GuideAccess.shortcutHint(ACCENT));
        if (I18n.exists(required)) {
            heading(client, lines, "requirements");
            explanation(client, lines, required);
        }
        if (Visors.isVisor(stack)) {
            heading(client, lines, Component.translatable("mainframe.station.menu.applications"));
            var installed = Visors.installed(stack);
            for (String app : Software.moduleIds()) {
                var definition = Software.app(app);
                var label = definition == null ? Component.translatable("software.mainframe." + app) : definition.displayName();
                add(client, lines, label.withColor(installed.contains(app) ? INSTALLED : ChatFormatting.DARK_GRAY.getColor()));
            }
        } else if (Watches.isWatch(stack)) {
            heading(client, lines, Component.translatable(TIP + "augments"));
            var installed = EnumSet.noneOf(Ability.class);
            for (int slot = 0; slot < 3; slot++) {
                var ability = Augments.at(stack, slot);
                if (ability != null) installed.add(ability);
            }
            for (Ability ability : Ability.values()) {
                var label = Component.translatable("mainframe.watch.ability." + ability.id());
                add(client, lines, label.withColor(installed.contains(ability) ? INSTALLED : ChatFormatting.DARK_GRAY.getColor()));
            }
        }
        if (Visors.isVisor(stack)) heading(client, lines, "capacity");
        else if (consumption) heading(client, lines, "consumption");
        if (I18n.exists(specs)) {
            if (!consumption && !usageSection && !I18n.exists(required)) heading(client, lines, "usage");
            stat(client, lines, specs, value, detail);
        }
        if(processor!=null)add(client,lines,Component.translatable(TIP+"gpu_cost",
                NumberFormat.getNumberInstance(Locale.UK).format(processor.fePerWork())).withStyle(ChatFormatting.AQUA));
        if(id.equals("processor"))add(client,lines,Component.translatable(TIP+"cpu_cost",
                NumberFormat.getNumberInstance(Locale.UK).format(WorkEnergy.MODULAR_COST/(double)WorkEnergy.QUARTERS_PER_FE)).withStyle(ChatFormatting.AQUA));
        if(id.equals("thermoelectric_cell") && client.level!=null){
            int flow=NetworkConfig.circulationRate();
            if(flow>0){
                heading(client, lines, Component.translatable("mainframe.thermal.generation_title"));
                var water=NetworkConfig.coolant();
                double contact=Math.min(ThermalPlant.CELL_CONTACT,ThermalPlant.bankFilm(NetworkConfig.thermals()));
                int cold=30;
                add(client,lines,Component.translatable(TIP+"cell_conditions",flow,cold).withStyle(ChatFormatting.AQUA));
                for(boolean steam:new boolean[]{false,true}){
                    int hot=steam?160:80;
                    var medium=steam?CoolantReservoir.steamFor(water):water;
                    int output=ThermalPlant.referenceOutput(medium,water,flow,contact,hot,cold);
                    add(client,lines,Component.translatable(TIP+"cell_example",Component.translatable(
                            steam?"fluid.mainframe.steam":"block.minecraft.water"),hot,number.format(output)).withStyle(ChatFormatting.AQUA));
                }
            }
        }
    }

    private static boolean expanded(Minecraft client, List<Component> lines) {
        // JEI can index stacks off the render thread.
        if (client.isSameThread() && TooltipKeys.shiftDown()) return true;
        add(client, lines, Component.translatable(TIP + "expand").withColor(ACCENT));
        return false;
    }

    private static void explanation(Minecraft client, List<Component> lines, String key) {
        add(client, lines, Component.translatable(key).withStyle(ChatFormatting.GRAY));
    }

    private static void stat(Minecraft client, List<Component> lines, String key, Object... values) {
        add(client, lines, Component.translatable(key, values).withStyle(ChatFormatting.AQUA));
    }

    private static void heading(Minecraft client, List<Component> lines, String section) {
        heading(client, lines, Component.translatable(TIP + section));
    }

    private static void heading(Minecraft client, List<Component> lines, net.minecraft.network.chat.MutableComponent label) {
        lines.add(Component.empty());
        add(client, lines, label.withColor(ACCENT));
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
