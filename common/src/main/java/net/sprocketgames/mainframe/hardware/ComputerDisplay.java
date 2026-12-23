package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.PoweredStarter;

/** Only the operating band crosses the network. The atlas animates each display locally. */
public final class ComputerDisplay {
    public static final IntegerProperty ACTIVITY=IntegerProperty.create("activity",0,2);
    private ComputerDisplay(){}

    public static void sample(Level level,BlockPos pos,BlockState state,BlockEntity device){
        long now=level.getGameTime();
        if(Math.floorMod(now+pos.hashCode(),10)!=0)return;
        int band;
        if(device instanceof PoweredStarter basic){
            var usage=basic.starterPower().usage(now);
            band=!usage.powered()?0:usage.working()?2:1;
        }else if(device instanceof CpuEntity cpu && cpu.advanced()!=null){
            // The operating system consumes one work unit even when idle.
            var usage=PowerSystem.displayStatus(cpu);
            band=!usage.online()?0:usage.workDone()>1?2:1;
        }else return;
        if(state.getValue(ACTIVITY)!=band)
            level.setBlock(pos,state.setValue(ACTIVITY,band),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
    }
}
