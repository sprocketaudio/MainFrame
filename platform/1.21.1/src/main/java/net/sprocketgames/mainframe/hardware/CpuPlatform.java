package net.sprocketgames.mainframe.hardware;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.software.Dock;
import net.sprocketgames.mainframe.software.SoftwareBay;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

final class CpuPlatform extends CpuEntity {
    static Component locateLink(String command,BlockPos target){
        return Component.translatable("mainframe.station.locate").withStyle(style->style
                .withColor(net.minecraft.ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,command)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,Component.literal(target.toShortString()))));
    }
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "mainframe");
    static final Supplier<BlockEntityType<CpuPlatform>> CONTROL = TYPES.register("cpu_control",
            () -> BlockEntityType.Builder.of(CpuPlatform::new, HardwareBlocks.entityBlocks()).build(null));

    private CpuPlatform(BlockPos pos, BlockState state) { super(CONTROL.get(), pos, state); }
    private static final Supplier<BlockEntityType<NativeDrive>> DRIVES=TYPES.register("drive_controller",
            () -> BlockEntityType.Builder.of(NativeDrive::new,HardwareBlocks.driveBlock,HardwareBlocks.platterBlock).build(null));
    static BlockEntityType<NativeDrive> driveType(){return DRIVES.get();}
    static final Supplier<BlockEntityType<QuantumAntenna.Crystal>> CRYSTALS=TYPES.register("quantum_antenna",
            () -> BlockEntityType.Builder.of(QuantumAntenna.Crystal::new,HardwareBlocks.quantumAntenna).build(null));
    static CpuParts.Pipe pipe(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties) {
        return new CpuParts.Pipe(properties) {
            // Every arm layout leaves open space. Lighting must never resolve the neighbouring pipe housing.
            @Override protected boolean propagatesSkylightDown(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) { return true; }
        };
    }
    static QuantumAntenna quantumAntenna(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties) {
        return new QuantumAntenna(properties) {
            @Override protected boolean propagatesSkylightDown(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) { return true; }
        };
    }
    static CpuEntity create(BlockPos pos, BlockState state) { return new CpuPlatform(pos, state); }
    static CpuControlBlock socketHousing(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties) {
        return new CpuControlBlock.Terminal(properties) {
            @Override protected BlockState updateShape(BlockState state, net.minecraft.core.Direction face, BlockState neighbor,
                    net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos adjacent) {
                return net.sprocketgames.mainframe.hardware.wiring.PortGeometry.arm(state,face,neighbor);
            }
        };
    }
    static AntennaElement antenna(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties) {
        return new AntennaElement(properties) {
            @Override protected boolean propagatesSkylightDown(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) { return true; }
        };
    }

    static net.minecraft.world.level.block.Block trace(net.minecraft.world.level.block.state.BlockBehaviour.Properties props, boolean bridge) {
        return new HardwareBlocks.SurfaceTrace(props,bridge) {
            @Override protected BlockState updateShape(BlockState state, net.minecraft.core.Direction face, BlockState neighbor,
                    net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos adjacent) {
                if (face == state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING).getOpposite()
                        && !state.canSurvive(level,pos)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
                return HardwareBlocks.SurfaceTrace.connect(state,face,neighbor);
            }
        };
    }
    @Override public void removeComponentsFromTag(CompoundTag tag) {
        super.removeComponentsFromTag(tag);
        for(var key:java.util.List.of("advanced_slots","advanced_fe","advanced_disk","advanced_archive","advanced_owner","advanced_import","computer","owner","programs","monitoring","links","address_data","addresses","hardware_numbers","bridge_name","bridge_frequency","bridge_number","binding_paths","mounted_drive","legacy_history","history_data"))
            tag.remove(key);
    }
    static CpuControlBlock arrayHousing(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties){
        return new HardwareBlocks.CommunicationsBlock(properties){
            @Override protected void onRemove(BlockState state,net.minecraft.world.level.Level level,BlockPos pos,BlockState next,boolean moved){
                if(!next.is(state.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel
                        && level.getBlockEntity(pos) instanceof CpuEntity cpu)cpu.pairing().drop();
                super.onRemove(state,level,pos,next,moved);
            }
        };
    }
    static CpuControlBlock bayHousing(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties){
        return new NetworkHardware.BayHousing(properties){
            @Override protected void onRemove(BlockState state,net.minecraft.world.level.Level level,BlockPos pos,BlockState next,boolean moved){
                if(!next.is(state.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel
                        && level.getBlockEntity(pos) instanceof CpuEntity cpu)cpu.softwareBay().drop();
                super.onRemove(state,level,pos,next,moved);
            }
        };
    }
    static CpuControlBlock advancedHousing(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties){
        return new CpuControlBlock.Advanced(properties) {
            @Override protected void onRemove(BlockState state,net.minecraft.world.level.Level level,BlockPos pos,BlockState next,boolean moved){
                if(!next.is(state.getBlock()) && level.getBlockEntity(pos) instanceof CpuEntity cpu && cpu.advanced()!=null)cpu.advanced().drop();
                super.onRemove(state,level,pos,next,moved);
            }
        };
    }
    int dockCharge=-1;

    @Override public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries){
        if(SoftwareBay.isBay(getBlockState())){
            var tag=new net.minecraft.nbt.CompoundTag();
            tag.putInt("ModuleMask",SoftwareBay.mask(this));
            return tag;
        }
        if(!Dock.isDock(getBlockState()))return super.getUpdateTag(registries);
        var tag=new net.minecraft.nbt.CompoundTag();
        tag.putInt("DockCharge",Dock.displayCharge(this));
        return tag;
    }
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket(){
        if(!Dock.isDock(getBlockState()) && !SoftwareBay.isBay(getBlockState()))return super.getUpdatePacket();
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public void handleUpdateTag(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider registries){
        if(SoftwareBay.isBay(getBlockState()))softwareBay().receive(tag.getInt("ModuleMask"));
        else if(Dock.isDock(getBlockState()))dockCharge=tag.getInt("DockCharge");
        else super.handleUpdateTag(tag,registries);
    }
    @Override public void onDataPacket(net.minecraft.network.Connection connection,net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket packet,net.minecraft.core.HolderLookup.Provider registries){
        if(Dock.isDock(getBlockState()) || SoftwareBay.isBay(getBlockState()))handleUpdateTag(packet.getTag(),registries);
        else super.onDataPacket(connection,packet,registries);
    }

    private AdvancedEnergy energy;
    private AdvancedEnergy power(Direction face){
        if(advanced()==null){
            if(!Dock.isDock(getBlockState()) || face!=null && face!=getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite())return null;
            if(energy==null)energy=new AdvancedEnergy(new Dock.Input(this));
            return energy;
        }
        if(energy==null)energy=new AdvancedEnergy(advanced());
        return energy;
    }
    static void install(IEventBus bus) {
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event)->
                event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,CONTROL.get(),(device,face)->device.power(face)));
        TYPES.register(bus);
    }

    @Override int hardwareNumber(String key) { return hardwareNumbers.getInt(key); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        net.sprocketgames.mainframe.hardware.power.PowerSystem.saveCells(this);
        super.saveAdditional(tag, lookup);
        if(advanced()!=null){
            tag.putInt("advanced_fe",advanced().stored());
            tag.put("advanced_slots",net.minecraft.world.item.ItemStack.OPTIONAL_CODEC.listOf()
                    .encodeStart(lookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE),advanced().contents()).getOrThrow());
            if(advanced().platter()!=null){
                var archive=advanced().platter().snapshot();
                tag.putUUID("advanced_disk",archive.drive());
                tag.putUUID("advanced_owner",archive.owner());
                if(archive.imported()!=null)tag.putUUID("advanced_import",archive.imported());
                tag.putByteArray("advanced_archive",archive.contents());
            }
        }
        tag.putByteArray("links",links().bytes());
        tag.putInt("version", 1);
        tag.putUUID("computer", computerId());
        if (ownerId() != null) tag.putUUID("owner", ownerId());
        if (net.sprocketgames.mainframe.runtime.WirelessBridges.isBridge(this)) {
            tag.putString("bridge_name",bridgeLabel());
            tag.putInt("bridge_frequency",bridgeFrequency());
            tag.putInt("bridge_number",bridgeNumber());
        }
        if (HardwareBlocks.isControl(getBlockState().getBlock())) {
            tag.put("hardware_numbers",hardwareNumbers.copy());
            tag.putByteArray("binding_paths",bindingPathsData());
            tag.putInt("guide_layout",guideLayout);
            tag.putInt("guide_orientation",guideOrientation);
            tag.putByteArray("programs", configurationBytes());
            tag.putByteArray("monitoring",faultBytes());
            tag.putByteArray("control_room",controlRoom.encode().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            tag.putByteArray("chart_library",controlRoom.encodeCharts().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if(!orders.empty())tag.putByteArray("manufacturing_orders",orders.save());
            tag.putByteArray("mining",miningBytes());
            tag.putByteArray("recording_schedule",recordingSchedule());
            if(legacyHistory().length>0)tag.putByteArray("legacy_history",legacyHistory());
            tag.putByteArray("address_data", addressBook().encode().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        if(advanced()!=null && tag.contains("advanced_slots")){
            advanced().restore(tag.getInt("advanced_fe"),net.minecraft.world.item.ItemStack.OPTIONAL_CODEC.listOf()
                    .parse(lookup.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE),tag.get("advanced_slots")).getOrThrow(),
                    !tag.hasUUID("advanced_disk")?null:new DriveEntity.Archive(tag.getUUID("advanced_disk"),tag.getUUID("advanced_owner"),
                            tag.hasUUID("advanced_import")?tag.getUUID("advanced_import"):null,tag.getByteArray("advanced_archive")));
        }
        hardwareNumbers.merge(tag.getCompound("hardware_numbers"));
        loadBindingPaths(tag.getByteArray("binding_paths"));
        restoreGuide(tag.contains("guide_layout") ? tag.getInt("guide_layout") : BoardLayout.COMPACT.ordinal(), tag.getInt("guide_orientation"));
        links().restore(tag.getByteArray("links"));
        restoreConfiguration(tag.getByteArray("programs"));
        restoreFaults(tag.getByteArray("monitoring"));
        controlRoom.restore(new String(tag.getByteArray("control_room"),java.nio.charset.StandardCharsets.UTF_8));
        controlRoom.restoreCharts(tag.contains("chart_library") ? new String(tag.getByteArray("chart_library"),java.nio.charset.StandardCharsets.UTF_8) : tag.getString("charts"));
        orders.load(tag.getByteArray("manufacturing_orders"));
        restoreMining(tag.getByteArray("mining"));
        restoreSchedule(tag.getByteArray("recording_schedule"));
        restoreDrives(tag.getByteArray(tag.contains("legacy_history")?"legacy_history":"history_data"));
        addressBook().restore(tag.contains("address_data")
                ? new String(tag.getByteArray("address_data"),java.nio.charset.StandardCharsets.UTF_8) : tag.getString("addresses"));
        restoreBridge(tag.getString("bridge_name"),tag.getInt("bridge_frequency"),tag.getInt("bridge_number"));
        restoreIdentity(tag.hasUUID("computer") ? tag.getUUID("computer") : null,
                tag.getInt("version") == 1 && tag.hasUUID("owner") ? tag.getUUID("owner") : null);
    }
}
