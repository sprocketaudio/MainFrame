package net.sprocketgames.mainframe.runtime;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.StarterRule;

/** Changes to this lamp update the model without notifying neighbouring redstone. */
public final class PeripheralIndicator {
    private record Sample(long expires,java.util.UUID viewer,StarterRule.Input input,long value) {}
    private static final Map<BlockEntity,Sample> samples=new WeakHashMap<>();

    public static void writeSample(BlockEntity device,java.util.UUID viewer,net.minecraft.nbt.CompoundTag tag){
        var sample=samples.get(device);
        if(sample!=null && sample.viewer.equals(viewer) && device.getLevel().getGameTime()<sample.expires)
            tag.putLongArray("sensorSample",new long[]{sample.input.ordinal(),sample.value});
    }
    private PeripheralIndicator() {}
    public static StarterRule.Reading sampled(BlockEntity device,java.util.UUID viewer,StarterRule.Input input,StarterRule.Reading reading) {
        if(device.getLevel() instanceof ServerLevel level) {
            if(reading.available()) {
                samples.put(device,new Sample(level.getGameTime()+20,viewer,input,reading.value()));
                if(!device.getBlockState().getValue(BlockStateProperties.LIT))
                    level.scheduleTick(device.getBlockPos(),device.getBlockState().getBlock(),20);
            } else samples.remove(device);
            show(device,reading.available());
        }
        return reading;
    }
    public static void tickSensor(BlockEntity device,ServerLevel level) {
        var sample=samples.get(device);
        long left=sample==null?0:sample.expires-level.getGameTime();
        if(left>0) level.scheduleTick(device.getBlockPos(),device.getBlockState().getBlock(),(int)Math.min(left,20));
        else {samples.remove(device);show(device,false);}
    }
    public static void show(BlockEntity device,boolean lit) {
        if(device.isRemoved() || !(device.getLevel() instanceof ServerLevel level))return;
        var state=device.getBlockState();
        if(state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)!=lit
                && LoadedWorld.blockEntity(level,device.getBlockPos())==device)
            level.setBlock(device.getBlockPos(),state.setValue(BlockStateProperties.LIT,lit),Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}
