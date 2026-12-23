package net.sprocketgames.mainframe.platform;

import java.util.function.Function;
import net.sprocketgames.mainframe.manufacturing.MachineBlock;
import net.sprocketgames.mainframe.manufacturing.NativeMachine;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;

@Mod("mainframe")
public final class Mainframe {
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("mainframe");
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("mainframe");
    static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "mainframe");
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, "mainframe");
    static final DeferredBlock<DeviceBlock> COMPUTER = block("basic_computer", BasicComputerBlock::new);
    static final DeferredBlock<PeripheralBlock> SENSOR = block("sensor", PeripheralBlock::new);
    static final DeferredBlock<PeripheralBlock> ACTUATOR = block("actuator", PeripheralBlock::new);
    static final DeferredBlock<PeripheralBlock> INTERFACE = block("resource_interface", PeripheralBlock::new);
    static final DeferredBlock<Block> CABLE = block("network_cable", CableBlock::new);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DeviceEntity>> DEVICE =
        ENTITIES.register("device", () -> new BlockEntityType<>(DeviceEntity::new, true,
            COMPUTER.get(), SENSOR.get(), ACTUATOR.get(), INTERFACE.get()));
    static final DeferredHolder<MenuType<?>, MenuType<ComputerMenu>> MENU =
        MENUS.register("computer", () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(ComputerMenu::new));

    private static <T extends Block> DeferredBlock<T> block(String id, Function<BlockBehaviour.Properties,T> factory) {
        var block = BLOCKS.registerBlock(id, factory, () -> BlockBehaviour.Properties.of().strength(1.5f).noOcclusion());
        if (id.equals("network_cable")) ITEMS.registerSimpleItem(id);
        else if (!net.sprocketgames.mainframe.hardware.NetworkHardware.retired(id)) ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    static final DeferredBlock<MachineBlock> BIO_SYNTHESISER = block("bio_synthesiser", p -> new MachineBlock(p,net.sprocketgames.mainframe.manufacturing.MachineKind.BIO_SYNTHESISER));
    static final DeferredBlock<MachineBlock> SYNTHESISER = block("material_synthesiser", p -> new MachineBlock(p,false));
    static final DeferredBlock<MachineBlock> FURNACE = block("induction_furnace", p -> new MachineBlock(p,true));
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
            ENTITIES.register("reagent_injector", () -> new BlockEntityType<>(net.sprocketgames.mainframe.manufacturing.NativeInjector::new,true,INJECTOR.get(),FIELD.get(),TRANSPOSER.get()));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<NativeMachine>> MACHINES = ENTITIES.register(
            "manufacturing", () -> new BlockEntityType<>(NativeMachine::new,true,SYNTHESISER.get(),BIO_SYNTHESISER.get(),FURNACE.get(),EXTRACTOR.get(),PRESS.get(),LASER.get()));
    public Mainframe(IEventBus bus, ModContainer container) {
        net.sprocketgames.mainframe.runtime.NetworkConfig.register(container);
        net.sprocketgames.mainframe.audio.MachineSounds.install(bus,container);
        net.sprocketgames.mainframe.hardware.power.PowerRegistration.install(bus);
        net.sprocketgames.mainframe.hardware.display.DisplayRegistration.install(bus);
        net.sprocketgames.mainframe.hardware.wiring.WireRegistration.install(bus);
        HardwareBlocks.register(bus, (id, factory) -> block(id, factory));
        net.sprocketgames.mainframe.runtime.AdvancedNetwork.install(ComputerService::classify);
        net.sprocketgames.mainframe.terminal.StationPlatform.install(bus);
        net.sprocketgames.mainframe.hardware.SynthesisTrigger.install(bus);
        NativeMachine.install(bus);
        bus.addListener(net.sprocketgames.mainframe.manufacturing.NativeInjector::capabilities);
        BLOCKS.register(bus);
        net.sprocketgames.mainframe.Geology.register(bus, (id, factory) -> block(id, factory), ITEMS,
                net.minecraft.world.level.block.AmethystClusterBlock::new);
        net.sprocketgames.mainframe.ElectronicsComponents.register(ITEMS);
        net.sprocketgames.mainframe.hardware.BiologicalScanner.install(bus);
        net.sprocketgames.mainframe.wear.Visors.install(bus);
        net.sprocketgames.mainframe.watch.WatchService.install(bus);
        net.sprocketgames.mainframe.software.Software.install(bus);
        net.sprocketgames.mainframe.cartography.Cartography.install(bus);
        if(net.neoforged.fml.loading.FMLEnvironment.getDist()==net.neoforged.api.distmarker.Dist.CLIENT){
            net.sprocketgames.mainframe.wear.VisorClient.install(bus);
            net.sprocketgames.mainframe.watch.WatchClient.install(bus);
        }
        var scanner=ITEMS.registerItem("biological_scanner", properties -> new net.sprocketgames.mainframe.hardware.BiologicalScanner(properties) {
            @Override public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level world,
                    net.minecraft.world.entity.player.Player player,net.minecraft.world.InteractionHand hand){
                player.startUsingItem(hand);
                return net.minecraft.world.InteractionResult.CONSUME;
            }
        });
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event)->
                event.registerItem(net.neoforged.neoforge.capabilities.Capabilities.Energy.ITEM,
                        (stack,access)->new net.neoforged.neoforge.transfer.energy.ItemAccessEnergyHandler(access,
                                net.sprocketgames.mainframe.hardware.BiologicalScanner.ENERGY.get(),
                                net.sprocketgames.mainframe.hardware.BiologicalScanner.CAPACITY,512,0),scanner.get()));
        ITEMS.registerItem("precision_pickaxe", properties -> new net.minecraft.world.item.Item(properties
                .pickaxe(net.minecraft.world.item.ToolMaterial.DIAMOND, 1.0F, -2.8F)
                .delayedComponent(net.minecraft.core.component.DataComponents.ENCHANTMENTS,
                        net.sprocketgames.mainframe.hardware.PrecisionPickaxe::silkTouchEnchantments)) {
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
        bus.addListener(InterfacePorts::register);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH,ComputerService::tick);
        NeoForge.EVENT_BUS.addListener(ComputerService::edited);
        NeoForge.EVENT_BUS.addListener(ComputerService::broken);
        NeoForge.EVENT_BUS.addListener(ComputerService::stopped);
    }

}
