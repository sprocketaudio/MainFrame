package net.sprocketgames.mainframe.runtime;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.sprocketgames.mainframe.core.StarterPower;

public interface PoweredStarter {
    StarterPower starterPower();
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
