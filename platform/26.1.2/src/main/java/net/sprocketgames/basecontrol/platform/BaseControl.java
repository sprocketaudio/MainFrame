package net.sprocketgames.basecontrol.platform;

import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.basecontrol.hardware.HardwareBlocks;

@Mod("basecontrol")
public final class BaseControl {
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("basecontrol");
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("basecontrol");
    static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "basecontrol");
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, "basecontrol");
    static final DeferredBlock<DeviceBlock> COMPUTER = block("basic_computer", BasicComputerBlock::new);
    static final DeferredBlock<PeripheralBlock> SENSOR = block("sensor", PeripheralBlock::new);
    static final DeferredBlock<PeripheralBlock> ACTUATOR = block("actuator", PeripheralBlock::new);
    static final DeferredBlock<PeripheralBlock> INTERFACE = block("resource_interface", PeripheralBlock::new);
    static final DeferredBlock<Block> CABLE = block("network_cable", CableBlock::new);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DeviceEntity>> DEVICE =
        ENTITIES.register("device", () -> new BlockEntityType<>(DeviceEntity::new, true,
            COMPUTER.get(), SENSOR.get(), ACTUATOR.get(), INTERFACE.get()));
    static final DeferredHolder<MenuType<?>, MenuType<ComputerMenu>> MENU =
        MENUS.register("computer", () -> new MenuType<>(ComputerMenu::new, FeatureFlags.DEFAULT_FLAGS));

    private static <T extends Block> DeferredBlock<T> block(String id, Function<BlockBehaviour.Properties,T> factory) {
        var block = BLOCKS.registerBlock(id, factory, () -> BlockBehaviour.Properties.of().strength(1.5f).noOcclusion());
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    public BaseControl(IEventBus bus, ModContainer container) {
        net.sprocketgames.basecontrol.runtime.NetworkConfig.register(container);
        net.sprocketgames.basecontrol.hardware.power.PowerRegistration.install(bus);
        net.sprocketgames.basecontrol.hardware.display.DisplayRegistration.install(bus);
        net.sprocketgames.basecontrol.hardware.wiring.WireRegistration.install(bus);
        HardwareBlocks.register(bus, (id, factory) -> block(id, factory));
        net.sprocketgames.basecontrol.runtime.AdvancedNetwork.install(ComputerService::classify);
        net.sprocketgames.basecontrol.terminal.StationPlatform.install(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener(BaseControl::creative);
        bus.addListener(InterfacePorts::register);
        NeoForge.EVENT_BUS.addListener(ComputerService::tick);
        NeoForge.EVENT_BUS.addListener(ComputerService::edited);
        NeoForge.EVENT_BUS.addListener(ComputerService::broken);
        NeoForge.EVENT_BUS.addListener(ComputerService::stopped);
    }

    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            ITEMS.getEntries().forEach(item -> event.accept(item.get()));
        }
    }
}
