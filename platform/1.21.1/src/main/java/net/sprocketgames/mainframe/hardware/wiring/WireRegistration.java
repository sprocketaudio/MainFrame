package net.sprocketgames.mainframe.hardware.wiring;

import java.util.function.Function;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class WireRegistration {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("mainframe");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("mainframe");
    static final DeferredBlock<Block> DISPLAY_SOCKET=block("display_socket",p->new WireFixtures.Mounted(p));
    static final DeferredBlock<Block> CLIP=block("cable_clip",SharedClip::new);
    private static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(
            net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE,"mainframe");
    static final java.util.function.Supplier<BlockEntityType<NativeClips>> CLIPS=TYPES.register("cable_clip",
            ()->BlockEntityType.Builder.of(NativeClips::new,CLIP.get()).build(null));
    static final DeferredBlock<Block> INTERFACE=block("power_interface",PowerInterface::new);
    static final java.util.function.Supplier<BlockEntityType<NativePowerInterface>> INTERFACES=TYPES.register("power_interface",
            ()->BlockEntityType.Builder.of(NativePowerInterface::new,INTERFACE.get()).build(null));
    static final DeferredBlock<Block> TRAY=block("cable_tray",CableFittings.Tray::new);
    static final DeferredBlock<Block> FIBRE=block("fibre_cable",FibreCable::new);
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> TOOL=ITEMS.registerSimpleItem("wiring_tool",new net.minecraft.world.item.Item.Properties().stacksTo(1));
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> WRENCH=ITEMS.registerSimpleItem("wrench",new net.minecraft.world.item.Item.Properties().stacksTo(1));
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> CONCEALED_POWER=ITEMS.registerSimpleItem("concealed_power_cable");
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> POWER_PATCH=ITEMS.registerSimpleItem("power_patch_lead");
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> PATCH=ITEMS.registerSimpleItem("patch_lead");
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> DISPLAY_PATCH=ITEMS.registerSimpleItem("display_patch_lead");
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> CONCEALED_NETWORK =
            ITEMS.registerSimpleItem("concealed_network_cable");
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> CONCEALED_DISPLAY =
            ITEMS.registerSimpleItem("concealed_display_cable");

    static net.minecraft.world.item.Item reel(CableRoutes.Domain domain) {
        return switch(domain) {
            case POWER -> CONCEALED_POWER.get();
            case NETWORK -> CONCEALED_NETWORK.get();
            case DISPLAY -> CONCEALED_DISPLAY.get();
        };
    }
    static ResourceLocation id(String name){return ResourceLocation.fromNamespaceAndPath("mainframe",name);}
    static <P extends CustomPacketPayload> CustomPacketPayload.Type<P> type(String name) {
        return new CustomPacketPayload.Type<>(id(name));
    }

    private WireRegistration() {}
    private static DeferredBlock<Block> block(String id, Function<BlockBehaviour.Properties,Block> factory) {
        var entry = BLOCKS.register(id, () -> factory.apply(BlockBehaviour.Properties.of().strength(2)));
        ITEMS.registerSimpleBlockItem(entry);
        return entry;
    }
    public static void install(IEventBus bus) {
        BLOCKS.register(bus);
        TYPES.register(bus);
        bus.addListener(NativePowerInterface::capabilities);
        ITEMS.addAlias(id("fibre_display_cable"),id("display_cable"));
        ITEMS.register(bus);
        Wiring.install();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e)->Wiring.observe(e));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
                (net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event)->{
                    var state=event.getState();
                    if(!event.isCanceled() && state.getBlock() instanceof CableFittings.Clip
                            && state.getValue(CableFittings.Clip.COUNT)>1
                            && event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer player
                            && event.getLevel() instanceof net.minecraft.server.level.ServerLevel world){
                        event.setCanceled(true);
                        Wiring.breakClip(player,world,event.getPos(),state);
                    }
                });
        WireView.install(bus);
        CancelCableDraft.install(bus);
    }
}
