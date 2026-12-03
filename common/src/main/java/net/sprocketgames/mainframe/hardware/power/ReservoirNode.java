package net.sprocketgames.mainframe.hardware.power;

import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.CoolantReservoir;
import net.sprocketgames.mainframe.runtime.*;

abstract class ReservoirNode extends BlockEntity {
    UUID owner;
    int stored, index;
    double energy,conversionLoss;
    long failedEpoch=Long.MIN_VALUE;
    ReservoirNetwork.Group formed;
    ReservoirNode(BlockPos p, BlockState s){super(PowerRegistration.RESERVOIR.get(),p,s);}
    ReservoirNetwork.Group group(){
        if(isRemoved() || !(level instanceof ServerLevel w) || !w.getServer().isSameThread()
            || LoadedWorld.blockEntity(w,worldPosition)!=this || (owner!=null && !AccessPolicy.allowed(w,worldPosition,owner)))return null;
        return formed==null ? ReservoirNetwork.form(this,w) : formed;
    }
    ReservoirNetwork.Group port(Direction face){
        if(face==null || face!=getBlockState().getValue(BlockStateProperties.FACING))return null;
        var g=group();
        return g!=null && g.permitted() ? g : null;
    }
    ReservoirBlock.Role role(){return ((ReservoirBlock)getBlockState().getBlock()).role;}
    void saveShare(){
        if(formed==null)return;
        var tank=formed.tank;
        int count=formed.members.size();
        conversionLoss=formed.conversionLoss/count;
        stored=tank.volume()/count+(index<tank.volume()%count?1:0);
        energy=tank.volume()==0?0:tank.energy()*((double)stored/tank.volume());
    }
    @Override public void onLoad(){super.onLoad();ReservoirNetwork.schedule(this);}
    @Override public void setRemoved(){ReservoirNetwork.invalidate(this);super.setRemoved();}
    @Override public void onChunkUnloaded(){ReservoirNetwork.invalidate(this);super.onChunkUnloaded();}
}
