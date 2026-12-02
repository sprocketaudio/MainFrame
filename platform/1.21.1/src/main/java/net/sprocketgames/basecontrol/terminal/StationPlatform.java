package net.sprocketgames.basecontrol.terminal;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredItem;

public final class StationPlatform {
    public static boolean provider(String id){
        if(id.equals("ae2") || id.equals("mekanism") || id.equals("create"))return net.neoforged.fml.ModList.get().isLoaded(id);
        return false;
    }

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("basecontrol");
    static final DeferredItem<Item> DISK = ITEMS.registerSimpleItem("configuration_floppy",new Item.Properties().stacksTo(1));
    static final DeferredItem<Item> TABLET = ITEMS.registerSimpleItem("tablet",new Item.Properties().stacksTo(1));
    public static java.util.Set<ResourceLocation> resources(net.sprocketgames.basecontrol.core.StarterRule.Input input) {
        if(input.chemical()) return net.sprocketgames.basecontrol.MachineMeasurements.chemicalKeys();
        return input.fluid()?net.minecraft.core.registries.BuiltInRegistries.FLUID.keySet():net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet();
    }
    public static boolean resourceExists(net.sprocketgames.basecontrol.core.StarterRule.Input input,String id) {
        return id.isEmpty() || input.selectable() && net.sprocketgames.basecontrol.core.TransferProfile.validId(id)
                && resources(input).contains(ResourceLocation.parse(id));
    }
    public static String clientDimension(net.minecraft.world.level.Level level){return level.dimension().location().toString();}
    public static String dimension(net.minecraft.server.level.ServerLevel level) {return level.dimension().location().toString();}
    public static String text(ItemStack stack,String key) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getString(key);
    }
    static String pairing(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getString("basecontrol_pair");
    }
    private StationPlatform() {}
    public static <P extends CustomPacketPayload> CustomPacketPayload.Type<P> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("basecontrol",name));
    }
    public static void install(IEventBus bus) {
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {e.accept(DISK.get()); e.accept(TABLET.get());}
        });
        StationRoom.install(bus);
        net.sprocketgames.basecontrol.runtime.RadioLinks.install();
    }
    static byte[] diskData(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getByteArray("basecontrol_programs");
    }
    static void writeDisk(ItemStack stack, byte[] data) {
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t -> t.putByteArray("basecontrol_programs",data));
    }
}
