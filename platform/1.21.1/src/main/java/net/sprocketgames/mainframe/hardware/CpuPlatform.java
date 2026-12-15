package net.sprocketgames.mainframe.hardware;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.core.BlockPos;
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
    private static final Supplier<BlockEntityType<CpuPlatform>> CONTROL = TYPES.register("cpu_control",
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
        for(var key:java.util.List.of("computer","owner","programs","monitoring","links","address_data","addresses","hardware_numbers","bridge_name","bridge_frequency","bridge_number","binding_paths","mounted_drive","legacy_history","history_data"))
            tag.remove(key);
    }
    static void install(IEventBus bus) {
        TYPES.register(bus);
    }

    @Override int hardwareNumber(String key) { return hardwareNumbers.getInt(key); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        net.sprocketgames.mainframe.hardware.power.PowerSystem.saveCells(this);
        super.saveAdditional(tag, lookup);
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
            tag.putByteArray("mining",miningBytes());
            tag.putByteArray("recording_schedule",recordingSchedule());
            if(legacyHistory().length>0)tag.putByteArray("legacy_history",legacyHistory());
            tag.putByteArray("address_data", addressBook().encode().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        hardwareNumbers.merge(tag.getCompound("hardware_numbers"));
        loadBindingPaths(tag.getByteArray("binding_paths"));
        restoreGuide(tag.contains("guide_layout") ? tag.getInt("guide_layout") : BoardLayout.COMPACT.ordinal(), tag.getInt("guide_orientation"));
        links().restore(tag.getByteArray("links"));
        restoreConfiguration(tag.getByteArray("programs"));
        restoreFaults(tag.getByteArray("monitoring"));
        controlRoom.restore(new String(tag.getByteArray("control_room"),java.nio.charset.StandardCharsets.UTF_8));
        controlRoom.restoreCharts(tag.contains("chart_library") ? new String(tag.getByteArray("chart_library"),java.nio.charset.StandardCharsets.UTF_8) : tag.getString("charts"));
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
