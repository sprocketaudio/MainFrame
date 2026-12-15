package net.sprocketgames.mainframe.runtime;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.sprocketgames.mainframe.core.StarterPower;

public interface PoweredStarter {
    StarterPower starterPower();
    default int spendStarterWork(int requested,boolean rule){
        var power=starterPower();
        int before=power.stored();
        int paid=power.spendWork(requested);
        if(paid>0){
            var block=(BlockEntity)this;
            long tick=block.getLevel().getGameTime();
            power.consumed(tick,before-power.stored());
            power.worked(tick,paid,rule);
            if(block.getLevel() instanceof net.minecraft.server.level.ServerLevel world && this instanceof WiredDevice device)
                net.sprocketgames.mainframe.hardware.MainframeMilestones.award(world,device.ownerId(),net.sprocketgames.mainframe.hardware.MainframeMilestones.HELLO_WORLD);
            block.setChanged();
        }
        return paid;
    }
    default int acceptStarter(int amount,boolean simulate){
        int accepted=starterPower().accept(amount,simulate);
        if(!simulate && accepted>0){
            var block=(BlockEntity)this;
            starterPower().received(block.getLevel().getGameTime(),accepted);
            block.setChanged();
        }
        return accepted;
    }
    default boolean spendStarter(int cost){
        if(!starterPower().spend(cost))return false;
        if(cost>0){
            var block=(BlockEntity)this;
            starterPower().consumed(block.getLevel().getGameTime(),cost);
            block.setChanged();
        }
        return true;
    }
}
