package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.energy.IEnergyStorage;

final class NativeGenerator extends GeneratorNode implements IEnergyStorage {
    NativeGenerator(BlockPos pos,BlockState state){super(pos,state);}
    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,PowerRegistration.GENERATORS.get(),
                (node,face)->face==node.front().getOpposite()?node:null);
    }
    @Override int push(ServerLevel world,BlockPos pos,Direction face,boolean wired){
        int offer=available();
        if(offer==0)return 0;
        var target=wired?net.sprocketgames.mainframe.hardware.wiring.NativePowerInterface.wiredTarget(world,pos,face)
                :world.getCapability(Capabilities.EnergyStorage.BLOCK,pos,face);
        if(target==null || !target.canReceive())return 0;
        spend(offer);
        int accepted=0;
        try{
            accepted=Math.clamp(target.receiveEnergy(offer,false),0,offer);
        }finally{
            int rejected=offer-accepted;
            stored+=rejected;
            exported-=rejected;
            if(accepted>0)setChanged();
        }
        return accepted;
    }
    public int receiveEnergy(int quantity,boolean simulate){return 0;}
    public int extractEnergy(int quantity,boolean simulate){
        int accepted=Math.clamp(quantity,0,available());
        if(accepted>0 && !simulate){spend(accepted);setChanged();}
        return accepted;
    }
    public int getEnergyStored(){return stored;}
    public int getMaxEnergyStored(){return Thermoelectric.CAPACITY;}
    public boolean canReceive(){return false;}
    public boolean canExtract(){return true;}
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.saveAdditional(tag,lookup);
        tag.putInt("energy",stored);
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.loadAdditional(tag,lookup);
        stored=Math.clamp(tag.getInt("energy"),0,Thermoelectric.CAPACITY);
    }
}
