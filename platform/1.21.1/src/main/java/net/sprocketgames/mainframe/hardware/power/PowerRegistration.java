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
    static final DeferredBlock<Block> CONTROLLER = block("power_controller", p -> new SupplyBlock(p, Part.POWER_CONTROLLER));
    static final DeferredBlock<Block> BATTERY = block("backup_battery", p -> new SupplyBlock.Battery(p, Part.BACKUP_BATTERY));
    static final DeferredBlock<Block> ADVANCED_BATTERY = block("advanced_backup_battery", p -> new SupplyBlock.Battery(p, Part.ADVANCED_BACKUP_BATTERY));
    static final DeferredBlock<Block> POWER_INPUT = block("power_input", p -> new SupplyBlock.Input(p, Part.POWER_INPUT));
    static final DeferredBlock<Block> ADVANCED_INPUT = block("advanced_power_input", p -> new SupplyBlock.Input(p, Part.ADVANCED_POWER_INPUT));
    static final DeferredBlock<Block> GENERATOR = block("thermoelectric_generator", ThermoelectricGeneratorBlock::new);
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
    static final DeferredBlock<Block> OUTPUT=block("reservoir_output",p->new ReservoirBlock(p,ReservoirBlock.Role.OUTPUT));
    static final DeferredHolder<BlockEntityType<?>,BlockEntityType<NativeReservoir>> RESERVOIR=ENTITIES.register("coolant_reservoir",
            () -> BlockEntityType.Builder.of(NativeReservoir::new,SECTION.get(),INPUT.get(),GLASS.get(),SUPPLY.get(),RETURN.get(),OUTPUT.get()).build(null));

    private PowerRegistration() {}
    private static DeferredBlock<Block> block(String id, Function<BlockBehaviour.Properties,Block> factory) {
        var entry = BLOCKS.register(id, () -> factory.apply(BlockBehaviour.Properties.of().strength(2)));
        ITEMS.registerSimpleBlockItem(entry);
        return entry;
    }
    public static void install(IEventBus bus) {
        ITEMS.registerSimpleItem("power_cable");
        HotWater.install(bus);
        for (var rename : java.util.Map.of("power_contact", "hardware_connector", "cpu_terminal", "hardware_connector",
                "cpu_filler", "hardware_casing", "cpu_glass", "hardware_inspection_casing").entrySet()) {
            var previous = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mainframe", rename.getKey());
            var current = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mainframe", rename.getValue());
            BLOCKS.addAlias(previous, current);
            ITEMS.addAlias(previous, current);
        }
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(NativePowerNode::capabilities);
        bus.addListener(NativeGenerator::capabilities);
        GeneratorWindow.install(bus);
        GeneratorNetwork.install();
        bus.addListener(NativeReservoir::capabilities);
        PowerSystem.install();
    }
}
