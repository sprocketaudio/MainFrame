package net.sprocketgames.basecontrol.hardware.wiring;

import java.util.function.Function;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class WireRegistration {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("basecontrol");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("basecontrol");
    static final DeferredBlock<Block> DISPLAY_SOCKET=block("display_socket",p->new WireFixtures.Mounted(p));
    static final DeferredBlock<Block> FIBRE=block("fibre_cable",FibreCable::new);
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> TOOL=ITEMS.registerSimpleItem("wiring_tool",new net.minecraft.world.item.Item.Properties().stacksTo(1));
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> PATCH=ITEMS.registerSimpleItem("patch_lead");
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> DISPLAY_PATCH=ITEMS.registerSimpleItem("display_patch_lead");
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> CONCEALED_NETWORK =
            ITEMS.registerSimpleItem("concealed_network_cable");
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> CONCEALED_DISPLAY =
            ITEMS.registerSimpleItem("concealed_display_cable");

    static net.minecraft.world.item.ItemStack cable(CableRoutes.Domain domain) {
        return new net.minecraft.world.item.ItemStack((domain == CableRoutes.Domain.NETWORK ? CONCEALED_NETWORK : CONCEALED_DISPLAY).get());
    }
    static <P extends CustomPacketPayload> CustomPacketPayload.Type<P> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("basecontrol",name));
    }

    private WireRegistration() {}
    private static DeferredBlock<Block> block(String id, Function<BlockBehaviour.Properties,Block> factory) {
        var entry = BLOCKS.register(id, () -> factory.apply(BlockBehaviour.Properties.of().strength(2)));
        ITEMS.registerSimpleBlockItem(entry);
        return entry;
    }
    public static void install(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener(WireRegistration::creative);
        Wiring.install();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e)->Wiring.observe(e));
        WireView.install(bus);
    }
    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) ITEMS.getEntries().stream()
                .filter(item->!item.getId().getPath().equals("display_socket")).forEach(item->event.accept(item.get()));
    }
}
