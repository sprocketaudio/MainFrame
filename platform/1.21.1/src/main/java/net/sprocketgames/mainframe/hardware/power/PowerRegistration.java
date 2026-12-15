package net.sprocketgames.mainframe.hardware.power;

import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;

public final class PowerRegistration {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("mainframe");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("mainframe");
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "mainframe");
    private static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU,"mainframe");
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>,net.minecraft.world.inventory.MenuType<BoilerMenu>> FUEL_MENU =
            MENUS.register("boiler_fuel",()->new net.minecraft.world.inventory.MenuType<>(BoilerMenu::new,net.minecraft.world.flag.FeatureFlags.VANILLA_SET));
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> CHARCOAL_BLOCKS =
            net.minecraft.tags.TagKey.create(Registries.ITEM,net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c","storage_blocks/charcoal"));
    static final DeferredBlock<Block> CONTROLLER = block("power_controller", p -> new SupplyBlock(p, Part.POWER_CONTROLLER));
    static final DeferredBlock<Block> BATTERY = block("backup_battery", p -> new SupplyBlock.Battery(p, Part.BACKUP_BATTERY));
    static final DeferredBlock<Block> ADVANCED_BATTERY = block("advanced_backup_battery", p -> new SupplyBlock.Battery(p, Part.ADVANCED_BACKUP_BATTERY));
    static final DeferredBlock<Block> POWER_INPUT = block("power_input", p -> new SupplyBlock.Input(p, Part.POWER_INPUT));
    static final DeferredBlock<Block> ADVANCED_INPUT = block("advanced_power_input", p -> new SupplyBlock.Input(p, Part.ADVANCED_POWER_INPUT));
    static final DeferredBlock<Block> GENERATOR = block("thermoelectric_generator", ThermoelectricGeneratorBlock::new);
    static final DeferredBlock<Block> COMBUSTION_CASING=block("combustion_casing",net.sprocketgames.mainframe.hardware.HardwarePanels.Framed::new);
    static final DeferredBlock<Block> COMBUSTION=station("combustion_controller",ThermalStationBlock.Kind.CHAMBER);
    static final DeferredBlock<Block> FUEL=station("combustion_fuel_input",ThermalStationBlock.Kind.FUEL);
    static final DeferredBlock<Block> WATER_FEED=station("combustion_water_feed",ThermalStationBlock.Kind.WATER_FEED);
    static final DeferredBlock<Block> COMBUSTION_INPUT=station("combustion_fluid_input",ThermalStationBlock.Kind.FLUID_INPUT);
    static final DeferredBlock<Block> COMBUSTION_OUTPUT=station("combustion_fluid_output",ThermalStationBlock.Kind.FLUID_OUTPUT);
    static final DeferredBlock<Block> ARRAY=station("thermoelectric_controller",ThermalStationBlock.Kind.ARRAY);
    static final DeferredBlock<Block> CELL=station("thermoelectric_cell",ThermalStationBlock.Kind.CELL);
    static final DeferredBlock<Block> ARRAY_OUTPUT=station("thermoelectric_output",ThermalStationBlock.Kind.OUTPUT);
    static final DeferredHolder<BlockEntityType<?>,BlockEntityType<NativeThermalStation>> THERMAL_STATIONS=ENTITIES.register(
            "thermal_station",()->BlockEntityType.Builder.of(NativeThermalStation::new,COMBUSTION.get(),FUEL.get(),COMBUSTION_INPUT.get(),COMBUSTION_OUTPUT.get(),WATER_FEED.get(),ARRAY.get(),ARRAY_OUTPUT.get()).build(null));

    private static DeferredBlock<Block> station(String id,ThermalStationBlock.Kind kind){
        return block(id,p->kind==ThermalStationBlock.Kind.CHAMBER?new NativeThermalStation.Housing(p,kind){
            @Override protected boolean hasGauge(){return true;}
        }:new NativeThermalStation.Housing(p,kind));
    }
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NativeGenerator>> GENERATORS = ENTITIES.register(
            "thermoelectric_generator", () -> BlockEntityType.Builder.of(NativeGenerator::new, GENERATOR.get()).build(null));
    static final DeferredBlock<Block> ADVANCED = block("advanced_power_controller", p -> new SupplyBlock(p, Part.ADVANCED_POWER_CONTROLLER));
    static final DeferredBlock<Block> FIN = block("cooling_fin", SupplyBlock.CoolingFin::new);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NativePowerNode>> NODES = ENTITIES.register("power_module",
            () -> BlockEntityType.Builder.of(NativePowerNode::new, CONTROLLER.get(), ADVANCED.get(), BATTERY.get(), ADVANCED_BATTERY.get(), POWER_INPUT.get(), ADVANCED_INPUT.get()).build(null));

    static final DeferredBlock<Block> SECTION=block("coolant_reservoir",p->new ReservoirBlock.Glass(p,ReservoirBlock.Role.SECTION));
    static final DeferredBlock<Block> INPUT=block("reservoir_input",p->new ReservoirBlock(p,ReservoirBlock.Role.INPUT));
    static final DeferredBlock<Block> GLASS=block("reservoir_glass", p -> new ReservoirBlock.Glass(p) {
        @Override protected boolean propagatesSkylightDown(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pos) {
            return state.getValue(LEVEL) == 0;
        }
    });
    static final DeferredBlock<Block> SUPPLY=block("reservoir_supply",p->new ReservoirBlock(p,ReservoirBlock.Role.SUPPLY));
    static final DeferredBlock<Block> RETURN=block("reservoir_return",p->new ReservoirBlock(p,ReservoirBlock.Role.RETURN));
    static final DeferredHolder<BlockEntityType<?>,BlockEntityType<NativeReservoir>> RESERVOIR=ENTITIES.register("coolant_reservoir",
            () -> BlockEntityType.Builder.of(NativeReservoir::new,SECTION.get(),INPUT.get(),GLASS.get(),SUPPLY.get(),RETURN.get()).build(null));

    private PowerRegistration() {}
    private static DeferredBlock<Block> block(String id, Function<BlockBehaviour.Properties,Block> factory) {
        var entry = BLOCKS.register(id, () -> factory.apply(BlockBehaviour.Properties.of().strength(2)));
        ITEMS.registerSimpleBlockItem(entry);
        return entry;
    }
    public static void install(IEventBus bus) {
        ITEMS.registerSimpleItem("power_cable");
        for (var rename : java.util.Map.of("power_contact", "hardware_connector", "cpu_terminal", "hardware_connector",
                "cpu_filler", "hardware_casing", "cpu_glass", "hardware_inspection_casing").entrySet()) {
            var previous = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mainframe", rename.getKey());
            var current = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mainframe", rename.getValue());
            BLOCKS.addAlias(previous, current);
            ITEMS.addAlias(previous, current);
        }
        SteamFluid.install(bus);
        // The old drain shares the section entity and its saved fluid and heat.
        var drain = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mainframe", "reservoir_output");
        BLOCKS.addAlias(drain, SECTION.getId());
        ITEMS.addAlias(drain, SECTION.getId());
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener(NativePowerNode::capabilities);
        bus.addListener(NativeGenerator::capabilities);
        GeneratorWindow.install(bus);
        GeneratorNetwork.install();
        ThermalStations.install();
        bus.addListener(NativeThermalStation::capabilities);
        bus.addListener(NativeReservoir::capabilities);
        PowerSystem.install();
    }
}
