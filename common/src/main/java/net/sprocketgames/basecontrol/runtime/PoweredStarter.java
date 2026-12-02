package net.sprocketgames.basecontrol.runtime;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.sprocketgames.basecontrol.core.StarterPower;

public interface PoweredStarter {
    StarterPower starterPower();
    default boolean spendStarter(int cost){
        if(!starterPower().spend(cost))return false;
        if(cost>0)((BlockEntity)this).setChanged();
        return true;
    }
}
