package net.sprocketgames.basecontrol.hardware.display;

import java.util.function.Function;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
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

public final class DisplayRegistration {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("basecontrol");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("basecontrol");
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "basecontrol");
    static final DeferredBlock<Block> GRAPHICS = block("graphics_controller", p -> HardwareBlocks.identify(new Block(p), Part.GRAPHICS_CONTROLLER));
    static final DeferredBlock<Block> CAPACITY = block("graphics_capacity", p -> HardwareBlocks.identify(new Block(p), Part.GRAPHICS_CAPACITY));
    static final DeferredBlock<Block> CABLE = block("display_cable", DisplayCable::new);
    static final DeferredBlock<Block> BUS = block("display_bus", DisplayBusBlock::new);
    static final DeferredBlock<Block> COMPACT_BUS = junction("compact_display_bus","compact_network_switch");
    static final DeferredBlock<Block> STANDARD_BUS = junction("standard_display_bus","network_switch");
    static final DeferredBlock<Block> ADVANCED_BUS = junction("advanced_display_bus","advanced_network_switch");
    static final DeferredBlock<Block> PANEL = block("display_panel", DisplayPanelBlock::new);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NativePanel>> PANELS = ENTITIES.register("display_panel",
            () -> BlockEntityType.Builder.of(NativePanel::new, PANEL.get()).build(null));
    static <P extends CustomPacketPayload> CustomPacketPayload.Type<P> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("basecontrol",name));
    }

    private DisplayRegistration() {}
    private static DeferredBlock<Block> block(String id, Function<BlockBehaviour.Properties,Block> factory) {
        var entry = BLOCKS.register(id, () -> factory.apply(BlockBehaviour.Properties.of().strength(2)));
        ITEMS.registerSimpleBlockItem(entry);
        return entry;
    }
    private static DeferredBlock<Block> junction(String id,String layout){
        return block(id,p->new net.sprocketgames.basecontrol.hardware.wiring.DisplayJunctionBlock(p,layout));
    }
    public static void install(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(DisplayRegistration::creative);
        DisplaySystem.install(bus);
    }
    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) ITEMS.getEntries().stream()
                .filter(item->!item.getId().getPath().equals("display_bus")).forEach(item->event.accept(item.get()));
    }
}
