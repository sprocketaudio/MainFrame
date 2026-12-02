package net.sprocketgames.basecontrol.hardware.power;

import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Part;
import net.sprocketgames.basecontrol.hardware.HardwareBlocks;

public final class PowerRegistration {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("basecontrol");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("basecontrol");
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "basecontrol");
    static final DeferredBlock<Block> CONTROLLER = block("power_controller", p -> new SupplyBlock(p, Part.POWER_CONTROLLER));
    static final DeferredBlock<Block> BATTERY = block("backup_battery", p -> new SupplyBlock(p, Part.BACKUP_BATTERY));
    static final DeferredBlock<Block> COOLER = block("water_cooler", SupplyBlock.Cooler::new);
    static final DeferredBlock<Block> CONTACT = block("power_contact", p -> HardwareBlocks.identify(new Block(p), Part.POWER_CONTACT));
    static final DeferredBlock<Block> FIN = block("cooling_fin", SupplyBlock.CoolingFin::new);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NativePowerNode>> NODES = ENTITIES.register("power_module",
            () -> BlockEntityType.Builder.of(NativePowerNode::new, CONTROLLER.get(), BATTERY.get(), COOLER.get()).build(null));

    private PowerRegistration() {}
    private static DeferredBlock<Block> block(String id, Function<BlockBehaviour.Properties,Block> factory) {
        var entry = BLOCKS.register(id, () -> factory.apply(BlockBehaviour.Properties.of().strength(2)));
        ITEMS.registerSimpleBlockItem(entry);
        return entry;
    }
    public static void install(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(NativePowerNode::capabilities);
        bus.addListener(PowerRegistration::creative);
        PowerSystem.install();
    }
    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) ITEMS.getEntries().forEach(item -> event.accept(item.get()));
    }
}
