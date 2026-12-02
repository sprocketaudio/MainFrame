package net.sprocketgames.basecontrol.runtime;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.basecontrol.core.StarterRule;

/** Changes to this lamp update the model without notifying neighbouring redstone. */
public final class PeripheralIndicator {
    private static final Map<BlockEntity,Long> samples=new WeakHashMap<>();
    private PeripheralIndicator() {}
    public static StarterRule.Reading sampled(BlockEntity device,StarterRule.Reading reading) {
        if(device.getLevel() instanceof ServerLevel level) {
            if(reading.available()) {
                samples.put(device,level.getGameTime()+20);
                if(!device.getBlockState().getValue(BlockStateProperties.LIT))
                    level.scheduleTick(device.getBlockPos(),device.getBlockState().getBlock(),20);
            } else samples.remove(device);
            show(device,reading.available());
        }
        return reading;
    }
    public static void tickSensor(BlockEntity device,ServerLevel level) {
        long left=samples.getOrDefault(device,0L)-level.getGameTime();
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
