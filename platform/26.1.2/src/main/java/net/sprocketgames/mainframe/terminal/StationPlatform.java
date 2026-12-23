package net.sprocketgames.mainframe.terminal;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredItem;

public final class StationPlatform {
    static void sendOrders(OrderChannel.Request request){
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(request);
    }
    static void sendInterface(net.sprocketgames.mainframe.runtime.PeripheralConfig.Request request){
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(request);
    }
    static String interfaceChemicalName(int id){return "";}
    public static boolean provider(String id){
        if(id.equals("ae2"))return net.neoforged.fml.ModList.get().isLoaded(id);
        return false;
    }

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("mainframe");
    static final DeferredItem<Item> DISK = ITEMS.registerSimpleItem("configuration_floppy",p -> p.stacksTo(1));
    static final DeferredItem<Item> TABLET = ITEMS.registerSimpleItem("tablet",p -> p.stacksTo(1));
    static final DeferredItem<Item> GUIDE_TABLET = ITEMS.registerSimpleItem("guide_tablet",p -> p.stacksTo(1));
    public static java.util.Set<Identifier> resources(net.sprocketgames.mainframe.core.StarterRule.Input input) {
        if(input.chemical()) return java.util.Set.of();
        return input.fluid()?net.minecraft.core.registries.BuiltInRegistries.FLUID.keySet():net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet();
    }
    public static boolean resourceExists(net.sprocketgames.mainframe.core.StarterRule.Input input,String id) {
        return id.isEmpty() || input.selectable() && net.sprocketgames.mainframe.core.TransferProfile.validId(id)
                && resources(input).contains(Identifier.parse(id));
    }
    public static String clientDimension(net.minecraft.world.level.Level level){return level.dimension().identifier().toString();}
    public static String dimension(net.minecraft.server.level.ServerLevel level) {return level.dimension().identifier().toString();}
    public static String text(ItemStack stack,String key) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getStringOr(key,"");
    }
    static String pairing(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getStringOr("mainframe_pair","");
    }
    private StationPlatform() {}
    public static <P extends CustomPacketPayload> CustomPacketPayload.Type<P> type(String name) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("mainframe",name));
    }
    public static void install(IEventBus bus) {
        ConfigurationFloppy.install(bus);
        ITEMS.register(bus);
        StationRoom.install(bus);
        net.sprocketgames.mainframe.runtime.RadioLinks.install();
    }
}
