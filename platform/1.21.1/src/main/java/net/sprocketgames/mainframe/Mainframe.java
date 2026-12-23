package net.sprocketgames.mainframe;

import java.util.function.Function;
import net.sprocketgames.mainframe.manufacturing.MachineBlock;
import net.sprocketgames.mainframe.manufacturing.NativeMachine;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.*;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;

@Mod(Mainframe.ID)
public final class Mainframe {
    public static final String ID = "mainframe";
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);
    static final DeferredBlock<Block> COMPUTER = block("basic_computer", BasicComputerBlock::new);
    static final DeferredBlock<Block> SENSOR = block("sensor", p -> new DeviceBlock(p.noOcclusion(), DeviceBlock.Role.SENSOR));
    static final DeferredBlock<Block> ACTUATOR = block("actuator", p -> new DeviceBlock(p.noOcclusion(), DeviceBlock.Role.ACTUATOR));
    static final DeferredBlock<Block> CABLE = block("network_cable", NetworkCable::new);
    static final DeferredBlock<Block> INTERFACE = block("resource_interface", p -> new DeviceBlock(p.noOcclusion(), DeviceBlock.Role.INTERFACE));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DeviceEntity>> DEVICE = ENTITIES.register(
            "device", () -> BlockEntityType.Builder.of(DeviceEntity::new, COMPUTER.get(), SENSOR.get(),
                    ACTUATOR.get(), INTERFACE.get()).build(null));
    static final DeferredHolder<MenuType<?>, MenuType<ComputerMenu>> MENU = MENUS.register("computer",
            () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(ComputerMenu::new));

    static final DeferredBlock<Block> BIO_SYNTHESISER = block("bio_synthesiser", p -> new MachineBlock(p,net.sprocketgames.mainframe.manufacturing.MachineKind.BIO_SYNTHESISER));
    static final DeferredBlock<Block> SYNTHESISER = block("material_synthesiser", p -> new MachineBlock(p,false));
    static final DeferredBlock<Block> FURNACE = block("induction_furnace", p -> new MachineBlock(p,true));
    private static final DeferredBlock<Block> INJECTOR = block("reagent_injector",
            net.sprocketgames.mainframe.manufacturing.NativeInjector.Housing::new);
    private static final DeferredBlock<Block> FIELD = block("field_modulator",
            net.sprocketgames.mainframe.manufacturing.FieldModulatorBlock::new);
    private static final DeferredBlock<Block> TRANSPOSER = block("dimensional_transposer",
            p->new net.sprocketgames.mainframe.manufacturing.NativeInjector.Housing(p,net.sprocketgames.mainframe.core.AttachmentTopology.Kind.DIMENSIONAL));
    private static final DeferredBlock<Block> EXTRACTOR = block("mineral_extractor",
            properties -> new MachineBlock(properties,false,true));
    private static final DeferredBlock<Block> PRESS = block("industrial_press",
            properties -> new MachineBlock(properties,net.sprocketgames.mainframe.manufacturing.MachineKind.PRESS));
    private static final DeferredBlock<Block> LASER = block("laser_fabricator",
            properties -> new MachineBlock(properties,net.sprocketgames.mainframe.manufacturing.MachineKind.LASER));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<net.sprocketgames.mainframe.manufacturing.NativeInjector>> INJECTOR_ENTITY =
            ENTITIES.register("reagent_injector", () -> BlockEntityType.Builder.of(net.sprocketgames.mainframe.manufacturing.NativeInjector::new,INJECTOR.get(),FIELD.get(),TRANSPOSER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<NativeMachine>> MACHINES = ENTITIES.register(
            "manufacturing", () -> BlockEntityType.Builder.of(NativeMachine::new,SYNTHESISER.get(),BIO_SYNTHESISER.get(),FURNACE.get(),EXTRACTOR.get(),PRESS.get(),LASER.get()).build(null));
    public Mainframe(IEventBus bus, net.neoforged.fml.ModContainer container) {
        net.sprocketgames.mainframe.runtime.NetworkConfig.register(container);
        net.sprocketgames.mainframe.audio.MachineSounds.install(bus,container);
        HardwareBlocks.register(bus, Mainframe::block);
        net.sprocketgames.mainframe.hardware.SynthesisTrigger.install(bus);
        net.sprocketgames.mainframe.runtime.AdvancedNetwork.install(NetworkRuntime::classify);
        net.sprocketgames.mainframe.terminal.StationPlatform.install(bus);
        net.sprocketgames.mainframe.hardware.power.PowerRegistration.install(bus);
        net.sprocketgames.mainframe.hardware.display.DisplayRegistration.install(bus);
        net.sprocketgames.mainframe.hardware.wiring.WireRegistration.install(bus);
        NativeMachine.install(bus);
        bus.addListener(net.sprocketgames.mainframe.manufacturing.NativeInjector::capabilities);
        BLOCKS.register(bus);
        Geology.register(bus, (id, factory) -> block(id, factory), ITEMS,
                (height, width, properties) -> new net.minecraft.world.level.block.AmethystClusterBlock(height, (16-width)/2, properties));
        net.sprocketgames.mainframe.ElectronicsComponents.register(ITEMS);
        net.sprocketgames.mainframe.hardware.BiologicalScanner.install(bus);
        net.sprocketgames.mainframe.wear.Visors.install(bus);
        net.sprocketgames.mainframe.watch.WatchService.install(bus);
        net.sprocketgames.mainframe.software.Software.install(bus);
        net.sprocketgames.mainframe.cartography.Cartography.install(bus);
        if(net.neoforged.fml.loading.FMLEnvironment.dist==net.neoforged.api.distmarker.Dist.CLIENT){
            net.sprocketgames.mainframe.wear.VisorClient.install(bus);
            net.sprocketgames.mainframe.watch.WatchClient.install(bus);
        }
        var scanner=ITEMS.register("biological_scanner", () -> new net.sprocketgames.mainframe.hardware.BiologicalScanner(new net.minecraft.world.item.Item.Properties()) {
            @Override public net.minecraft.world.InteractionResultHolder<net.minecraft.world.item.ItemStack> use(net.minecraft.world.level.Level world,
                    net.minecraft.world.entity.player.Player player,net.minecraft.world.InteractionHand hand){
                player.startUsingItem(hand);
                return net.minecraft.world.InteractionResultHolder.consume(player.getItemInHand(hand));
            }
        });
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event)->
                event.registerItem(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.ITEM,
                        (stack,access)->new net.neoforged.neoforge.energy.ComponentEnergyStorage(stack,
                                net.sprocketgames.mainframe.hardware.BiologicalScanner.ENERGY.get(),
                                net.sprocketgames.mainframe.hardware.BiologicalScanner.CAPACITY,512,0),scanner.get()));
        ITEMS.register("precision_pickaxe", () -> new PickaxeItem(Tiers.DIAMOND, new Item.Properties()) {
            @Override public boolean supportsEnchantment(net.minecraft.world.item.ItemStack stack, net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment){
                return !enchantment.is(net.minecraft.world.item.enchantment.Enchantments.FORTUNE) && super.supportsEnchantment(stack,enchantment);
            }
            @Override public net.minecraft.world.item.enchantment.ItemEnchantments getAllEnchantments(net.minecraft.world.item.ItemStack stack, net.minecraft.core.HolderLookup.RegistryLookup<net.minecraft.world.item.enchantment.Enchantment> lookup){
                return net.sprocketgames.mainframe.hardware.PrecisionPickaxe.withSilkTouch(stack,lookup);
            }
        });
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        net.sprocketgames.mainframe.runtime.BasicComputerSync.install(bus);
        net.sprocketgames.mainframe.runtime.PeripheralConfig.install(bus);
        net.sprocketgames.mainframe.MainframeItems.install(bus);
        bus.addListener(ResourcePort::register);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH,
                (ServerTickEvent.Post event) -> NetworkRuntime.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load event) -> NetworkRuntime.dirty(event.getLevel()));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> NetworkRuntime.dirty(event.getLevel()));
        NeoForge.EVENT_BUS.addListener(NetworkRuntime::stop);
        NeoForge.EVENT_BUS.addListener(NetworkRuntime::switchPlaced);
        NeoForge.EVENT_BUS.addListener(NetworkRuntime::switchBroken);
    }

    private static DeferredBlock<Block> block(String name, Function<BlockBehaviour.Properties, Block> factory) {
        var result = BLOCKS.register(name, () -> factory.apply(BlockBehaviour.Properties.of().strength(2)));
        if (name.equals("network_cable")) ITEMS.registerSimpleItem(name);
        else if (!net.sprocketgames.mainframe.hardware.NetworkHardware.retired(name)) ITEMS.registerSimpleBlockItem(result);
        return result;
    }

}
