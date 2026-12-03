package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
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
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "mainframe");
    private static final Supplier<BlockEntityType<CpuPlatform>> CONTROL = TYPES.register("cpu_control",
            () -> new BlockEntityType<>(CpuPlatform::new, true, HardwareBlocks.entityBlocks()));

    private CpuPlatform(BlockPos pos, BlockState state) { super(CONTROL.get(), pos, state); }
    private static final Supplier<BlockEntityType<NativeDrive>> DRIVES=TYPES.register("drive_controller",
            () -> new BlockEntityType<>(NativeDrive::new,true,HardwareBlocks.driveBlock,HardwareBlocks.platterBlock));
    static BlockEntityType<NativeDrive> driveType(){return DRIVES.get();}
    static CpuEntity create(BlockPos pos, BlockState state) { return new CpuPlatform(pos, state); }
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
        for(var key:java.util.List.of("computer","owner","programs","links","address_data","addresses","mounted_drive","legacy_history","history_data"))
            tag.discard(key);
    }
    static void install(IEventBus bus) {
        TYPES.register(bus);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        net.sprocketgames.mainframe.hardware.power.PowerSystem.saveCells(this);
        super.saveAdditional(output);
        output.store("links", com.mojang.serialization.Codec.BYTE_BUFFER, java.nio.ByteBuffer.wrap(links().bytes()));
        output.putInt("version", 1);
        output.store("computer", UUIDUtil.CODEC, computerId());
        output.storeNullable("owner", UUIDUtil.CODEC, ownerId());
        if (HardwareBlocks.isControl(getBlockState().getBlock())) {
            output.putInt("guide_layout",guideLayout);
            output.putInt("guide_orientation",guideOrientation);
            output.store("programs", com.mojang.serialization.Codec.BYTE_BUFFER, java.nio.ByteBuffer.wrap(configurationBytes()));
            output.store("control_room",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(controlRoom.encode().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            output.store("chart_library",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(controlRoom.encodeCharts().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            output.store("recording_schedule",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(recordingSchedule()));
            if(legacyHistory().length>0)output.store("legacy_history",com.mojang.serialization.Codec.BYTE_BUFFER,java.nio.ByteBuffer.wrap(legacyHistory()));
            output.store("address_data", com.mojang.serialization.Codec.BYTE_BUFFER,
                    java.nio.charset.StandardCharsets.UTF_8.encode(addressBook().encode()));
        }
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        restoreGuide(input.getIntOr("guide_layout",BoardLayout.COMPACT.ordinal()), input.getIntOr("guide_orientation",0));
        input.read("links", com.mojang.serialization.Codec.BYTE_BUFFER).filter(b -> b.remaining()<=8192).ifPresent(b -> { byte[] bytes=new byte[b.remaining()]; b.get(bytes); links().restore(bytes); });
        byte[] legacy=input.read("legacy_history",com.mojang.serialization.Codec.BYTE_BUFFER)
                .or(()->input.read("history_data",com.mojang.serialization.Codec.BYTE_BUFFER)).map(buffer->{
                    byte[] bytes=new byte[buffer.remaining()];buffer.slice().get(bytes);return bytes;
                }).orElseGet(()->new byte[0]);
        controlRoom.restore(input.read("control_room",com.mojang.serialization.Codec.BYTE_BUFFER).map(v->java.nio.charset.StandardCharsets.UTF_8.decode(v).toString()).orElse(""));
        controlRoom.restoreCharts(input.read("chart_library",com.mojang.serialization.Codec.BYTE_BUFFER)
                .map(v->java.nio.charset.StandardCharsets.UTF_8.decode(v).toString()).orElseGet(()->input.getStringOr("charts","")));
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
        restoreIdentity(input.read("computer", UUIDUtil.CODEC).orElse(null),
                input.getIntOr("version", 0) == 1 ? input.read("owner", UUIDUtil.CODEC).orElse(null) : null);
    }
}
