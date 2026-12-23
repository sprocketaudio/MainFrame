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
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class CpuPlatform extends CpuEntity {
    static Component locateLink(String command,BlockPos target){
        return Component.translatable("mainframe.station.locate").withStyle(style->style
                .withColor(net.minecraft.ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(Component.literal(target.toShortString()))));
    }
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "mainframe");
    static final Supplier<BlockEntityType<CpuPlatform>> CONTROL = TYPES.register("cpu_control",
            () -> new BlockEntityType<>(CpuPlatform::new, true, HardwareBlocks.entityBlocks()));

    private CpuPlatform(BlockPos pos, BlockState state) { super(CONTROL.get(), pos, state); }
    private static final Supplier<BlockEntityType<NativeDrive>> DRIVES=TYPES.register("drive_controller",
            () -> new BlockEntityType<>(NativeDrive::new,true,HardwareBlocks.driveBlock,HardwareBlocks.platterBlock));
    static BlockEntityType<NativeDrive> driveType(){return DRIVES.get();}
    static final Supplier<BlockEntityType<QuantumAntenna.Crystal>> CRYSTALS=TYPES.register("quantum_antenna",
            () -> new BlockEntityType<>(QuantumAntenna.Crystal::new,true,HardwareBlocks.quantumAntenna));
    static CpuParts.Pipe pipe(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties) {
        return new CpuParts.Pipe(properties) {
            // Every arm layout leaves open space. Lighting must never resolve the neighbouring pipe housing.
            @Override protected boolean propagatesSkylightDown(BlockState state) { return true; }
        };
    }
    static QuantumAntenna quantumAntenna(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties) {
        return new QuantumAntenna(properties) {
            @Override protected boolean propagatesSkylightDown(BlockState state) { return true; }
        };
    }
    static CpuEntity create(BlockPos pos, BlockState state) { return new CpuPlatform(pos, state); }
    static CpuControlBlock socketHousing(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties) {
        return new CpuControlBlock.Terminal(properties) {
            @Override protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks,
                    BlockPos pos, net.minecraft.core.Direction face, BlockPos adjacent, BlockState neighbor, net.minecraft.util.RandomSource random) {
                return net.sprocketgames.mainframe.hardware.wiring.PortGeometry.arm(state,face,neighbor);
            }
        };
    }
    static AntennaElement antenna(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties) {
        return new AntennaElement(properties) {
            @Override protected boolean propagatesSkylightDown(BlockState state) { return true; }
        };
    }

    static net.minecraft.world.level.block.Block trace(net.minecraft.world.level.block.state.BlockBehaviour.Properties props, boolean bridge) {
        return new HardwareBlocks.SurfaceTrace(props,bridge) {
            @Override protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks,
                    BlockPos pos, net.minecraft.core.Direction face, BlockPos adjacent, BlockState neighbor, net.minecraft.util.RandomSource random) {
                if (face == state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING).getOpposite()
                        && !state.canSurvive(level,pos)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
                return HardwareBlocks.SurfaceTrace.connect(state,face,neighbor);
            }
        };
    }
    @Override public void removeComponentsFromTag(ValueOutput tag) {
        super.removeComponentsFromTag(tag);
        for(var key:java.util.List.of("advanced_slots","advanced_fe","advanced_disk","advanced_archive","advanced_owner","advanced_import","computer","owner","programs","monitoring","links","address_data","addresses","hardware_numbers","bridge_name","bridge_frequency","bridge_number","binding_paths","mounted_drive","legacy_history","history_data"))
            tag.discard(key);
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        if(advanced()!=null)advanced().drop();
        if(getBlockState().getBlock() instanceof HardwareBlocks.CommunicationsBlock)pairing().drop();
        if(SoftwareBay.isBay(getBlockState()))softwareBay().drop();
        super.preRemoveSideEffects(pos,state);
    }
    static CpuControlBlock arrayHousing(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties){
        return new HardwareBlocks.CommunicationsBlock(properties);
    }
    static CpuControlBlock bayHousing(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties){
        return new NetworkHardware.BayHousing(properties);
    }
    static CpuControlBlock advancedHousing(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties){
        return new CpuControlBlock.Advanced(properties) {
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
    @Override public void handleUpdateTag(ValueInput input){
        if(SoftwareBay.isBay(getBlockState()))softwareBay().receive(input.getIntOr("ModuleMask",0));
        else if(Dock.isDock(getBlockState()))dockCharge=input.getIntOr("DockCharge",-1);
        else super.handleUpdateTag(input);
    }
    @Override public void onDataPacket(net.minecraft.network.Connection connection,ValueInput input){
        if(Dock.isDock(getBlockState()) || SoftwareBay.isBay(getBlockState()))handleUpdateTag(input);
        else super.onDataPacket(connection,input);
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
                event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.Energy.BLOCK,CONTROL.get(),(device,face)->device.power(face)));
        TYPES.register(bus);
    }

    @Override int hardwareNumber(String key) { return hardwareNumbers.getIntOr(key,0); }
    @Override protected void saveAdditional(ValueOutput output) {
        net.sprocketgames.mainframe.hardware.power.PowerSystem.saveCells(this);
        super.saveAdditional(output);
        if(advanced()!=null){
            output.putInt("advanced_fe",advanced().stored());
            output.store("advanced_slots",net.minecraft.world.item.ItemStack.OPTIONAL_CODEC.listOf(),advanced().contents());
            if(advanced().platter()!=null){
                var archive=advanced().platter().snapshot();
                output.store("advanced_disk",UUIDUtil.CODEC,archive.drive());
                output.store("advanced_owner",UUIDUtil.CODEC,archive.owner());
                output.storeNullable("advanced_import",UUIDUtil.CODEC,archive.imported());
                output.store("advanced_archive",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(archive.contents()));
            }
        }
        output.store("links", com.mojang.serialization.Codec.BYTE_BUFFER, java.nio.ByteBuffer.wrap(links().bytes()));
        output.putInt("version", 1);
        output.store("computer", UUIDUtil.CODEC, computerId());
        output.storeNullable("owner", UUIDUtil.CODEC, ownerId());
        if (net.sprocketgames.mainframe.runtime.WirelessBridges.isBridge(this)) {
            output.putString("bridge_name",bridgeLabel());
            output.putInt("bridge_frequency",bridgeFrequency());
            output.putInt("bridge_number",bridgeNumber());
        }
        if (HardwareBlocks.isControl(getBlockState().getBlock())) {
            output.store("hardware_numbers",net.minecraft.nbt.CompoundTag.CODEC,hardwareNumbers);
            output.store("binding_paths",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(bindingPathsData()));
            output.putInt("guide_layout",guideLayout);
            output.putInt("guide_orientation",guideOrientation);
            output.store("monitoring", com.mojang.serialization.Codec.BYTE_BUFFER, java.nio.ByteBuffer.wrap(faultBytes()));
            output.store("programs", com.mojang.serialization.Codec.BYTE_BUFFER, java.nio.ByteBuffer.wrap(configurationBytes()));
            output.store("control_room",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(controlRoom.encode().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            output.store("chart_library",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(controlRoom.encodeCharts().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            if(!orders.empty())output.store("manufacturing_orders",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(orders.save()));
            output.store("mining",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(miningBytes()));
            output.store("recording_schedule",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(recordingSchedule()));
            if(legacyHistory().length>0)output.store("legacy_history",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(legacyHistory()));
            output.store("address_data", com.mojang.serialization.Codec.BYTE_BUFFER,
                    java.nio.charset.StandardCharsets.UTF_8.encode(addressBook().encode()));
        }
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        if(advanced()!=null){
            var disk=input.read("advanced_disk",UUIDUtil.CODEC).orElse(null);
            var bytes=input.read("advanced_archive",com.mojang.serialization.Codec.BYTE_BUFFER).map(buf->{
                var result=new byte[buf.remaining()];buf.get(result);return result;
            }).orElseGet(()->new byte[0]);
            advanced().restore(input.getIntOr("advanced_fe",0),
                    input.read("advanced_slots",net.minecraft.world.item.ItemStack.OPTIONAL_CODEC.listOf()).orElse(java.util.List.of()),
                    disk==null?null:new DriveEntity.Archive(disk,input.read("advanced_owner",UUIDUtil.CODEC).orElse(null),
                            input.read("advanced_import",UUIDUtil.CODEC).orElse(null),bytes));
        }
        input.read("hardware_numbers",net.minecraft.nbt.CompoundTag.CODEC).ifPresent(hardwareNumbers::merge);
        input.read("binding_paths",com.mojang.serialization.Codec.BYTE_BUFFER).ifPresent(buffer->{
            byte[] bytes=new byte[buffer.remaining()];buffer.get(bytes);loadBindingPaths(bytes);
        });
        restoreGuide(input.getIntOr("guide_layout",BoardLayout.COMPACT.ordinal()), input.getIntOr("guide_orientation",0));
        input.read("links", com.mojang.serialization.Codec.BYTE_BUFFER).filter(b -> b.remaining()<=8192).ifPresent(b -> { byte[] bytes=new byte[b.remaining()]; b.get(bytes); links().restore(bytes); });
        byte[] legacy=input.read("legacy_history",com.mojang.serialization.Codec.BYTE_BUFFER)
                .or(()->input.read("history_data",com.mojang.serialization.Codec.BYTE_BUFFER)).map(buffer->{
                    byte[] bytes=new byte[buffer.remaining()];buffer.slice().get(bytes);return bytes;
                }).orElseGet(()->new byte[0]);
        controlRoom.restore(input.read("control_room",com.mojang.serialization.Codec.BYTE_BUFFER).map(v->java.nio.charset.StandardCharsets.UTF_8.decode(v).toString()).orElse(""));
        controlRoom.restoreCharts(input.read("chart_library",com.mojang.serialization.Codec.BYTE_BUFFER)
                .map(v->java.nio.charset.StandardCharsets.UTF_8.decode(v).toString()).orElseGet(()->input.getStringOr("charts","")));
        input.read("monitoring",com.mojang.serialization.Codec.BYTE_BUFFER).ifPresent(buffer->{
            byte[] bytes=new byte[buffer.remaining()];buffer.get(bytes);restoreFaults(bytes);
        });
        orders.load(input.read("manufacturing_orders",com.mojang.serialization.Codec.BYTE_BUFFER).map(buffer->{
            byte[] bytes=new byte[buffer.remaining()];buffer.get(bytes);return bytes;
        }).orElseGet(()->new byte[0]));
        restoreMining(input.read("mining",com.mojang.serialization.Codec.BYTE_BUFFER).map(buffer->{
            byte[] bytes=new byte[buffer.remaining()];buffer.get(bytes);return bytes;
        }).orElseGet(()->new byte[0]));
        restoreSchedule(input.read("recording_schedule",com.mojang.serialization.Codec.BYTE_BUFFER).map(buffer->{
            byte[] bytes=new byte[buffer.remaining()];buffer.get(bytes);return bytes;
        }).orElseGet(()->new byte[0]));
        restoreDrives(legacy);
        input.read("programs", com.mojang.serialization.Codec.BYTE_BUFFER).ifPresent(buffer -> {
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            restoreConfiguration(bytes);
        });
        addressBook().restore(input.read("address_data",com.mojang.serialization.Codec.BYTE_BUFFER)
                .map(b -> java.nio.charset.StandardCharsets.UTF_8.decode(b).toString()).orElseGet(() -> input.getStringOr("addresses","")));
        restoreBridge(input.getStringOr("bridge_name",""),input.getIntOr("bridge_frequency",0),input.getIntOr("bridge_number",0));
        restoreIdentity(input.read("computer", UUIDUtil.CODEC).orElse(null),
                input.getIntOr("version", 0) == 1 ? input.read("owner", UUIDUtil.CODEC).orElse(null) : null);
    }
}
