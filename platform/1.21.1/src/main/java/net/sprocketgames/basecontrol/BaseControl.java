package net.sprocketgames.basecontrol;

import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.*;
import net.sprocketgames.basecontrol.hardware.HardwareBlocks;

@Mod(BaseControl.ID)
public final class BaseControl {
    public static final String ID = "basecontrol";
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);
    static final DeferredBlock<Block> COMPUTER = block("basic_computer", BasicComputerBlock::new);
    static final DeferredBlock<Block> SENSOR = block("sensor", p -> new DeviceBlock(p.noOcclusion(), DeviceBlock.Role.SENSOR));
    static final DeferredBlock<Block> ACTUATOR = block("actuator", p -> new DeviceBlock(p.noOcclusion(), DeviceBlock.Role.ACTUATOR));
    static final DeferredBlock<Block> CABLE = block("network_cable", NetworkCable::new);
    static final DeferredBlock<Block> INTERFACE = block("resource_interface", p -> new DeviceBlock(p, DeviceBlock.Role.INTERFACE));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DeviceEntity>> DEVICE = ENTITIES.register(
            "device", () -> BlockEntityType.Builder.of(DeviceEntity::new, COMPUTER.get(), SENSOR.get(),
                    ACTUATOR.get(), INTERFACE.get()).build(null));
    static final DeferredHolder<MenuType<?>, MenuType<ComputerMenu>> MENU = MENUS.register("computer",
            () -> new MenuType<>(ComputerMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public BaseControl(IEventBus bus, net.neoforged.fml.ModContainer container) {
        net.sprocketgames.basecontrol.runtime.NetworkConfig.register(container);
        HardwareBlocks.register(bus, BaseControl::block);
        net.sprocketgames.basecontrol.runtime.AdvancedNetwork.install(NetworkRuntime::classify);
        net.sprocketgames.basecontrol.terminal.StationPlatform.install(bus);
        net.sprocketgames.basecontrol.hardware.power.PowerRegistration.install(bus);
        net.sprocketgames.basecontrol.hardware.display.DisplayRegistration.install(bus);
        net.sprocketgames.basecontrol.hardware.wiring.WireRegistration.install(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener(BaseControl::fillTab);
        bus.addListener(ResourcePort::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> NetworkRuntime.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load event) -> NetworkRuntime.dirty(event.getLevel()));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> NetworkRuntime.dirty(event.getLevel()));
        NeoForge.EVENT_BUS.addListener(NetworkRuntime::stop);
        NeoForge.EVENT_BUS.addListener(NetworkRuntime::switchPlaced);
        NeoForge.EVENT_BUS.addListener(NetworkRuntime::switchBroken);
    }

    private static DeferredBlock<Block> block(String name, Function<BlockBehaviour.Properties, Block> factory) {
        var result = BLOCKS.register(name, () -> factory.apply(BlockBehaviour.Properties.of().strength(2)));
        ITEMS.registerSimpleBlockItem(result);
        return result;
    }

    private static void fillTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            ITEMS.getEntries().forEach(item -> event.accept(item.get()));
        }
    }
}
