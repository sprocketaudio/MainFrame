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
    double energy,charge;
    boolean steam;
    long failedEpoch=Long.MIN_VALUE;
    ReservoirNetwork.Group formed;
    ReservoirNode(BlockPos p, BlockState s){super(PowerRegistration.RESERVOIR.get(),p,s);}
    ReservoirNetwork.Group group(){
        if(isRemoved() || !(level instanceof ServerLevel w) || !w.getServer().isSameThread()
            || LoadedWorld.blockEntity(w,worldPosition)!=this || (owner!=null && !AccessPolicy.allowed(w,worldPosition,owner)))return null;
        return formed==null ? ReservoirNetwork.form(this,w) : formed;
    }
    ReservoirNetwork.Group port(Direction face){
        if(face==null || role()!=ReservoirBlock.Role.INPUT || face!=getBlockState().getValue(BlockStateProperties.FACING))return null;
        var g=group();
        return g!=null && g.permitted() ? g : null;
    }
    ReservoirBlock.Role role(){return ((ReservoirBlock)getBlockState().getBlock()).role;}
    void saveShare(){
        if(formed==null)return;
        var tank=formed.tank;
        int count=formed.members.size();
        stored=tank.volume()/count+(index<tank.volume()%count?1:0);
        double share=tank.volume()==0?0:(double)stored/tank.volume();
        steam=stored>0 && tank.fluid().steam();
        energy=tank.energy()*share;
        charge=tank.charge()*share;
    }
    @Override public void onLoad(){super.onLoad();ReservoirNetwork.supply(this,true);ReservoirNetwork.schedule(this);}
    @Override public void setRemoved(){ReservoirNetwork.supply(this,false);ReservoirNetwork.invalidate(this);super.setRemoved();}
    @Override public void onChunkUnloaded(){ReservoirNetwork.supply(this,false);ReservoirNetwork.invalidate(this);super.onChunkUnloaded();}
}
