package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.energy.IEnergyStorage;

public final class NativePowerInterface extends PowerInterface.Buffer {
    private final Port external=new Port(false);
    private final Port socket=new Port(true);

    NativePowerInterface(BlockPos pos,BlockState state){super(pos,state);}

    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,WireRegistration.INTERFACES.get(),
                (node,side)->side==null || side==PowerInterface.socket(node.getBlockState())?null:node.external);
    }

    public static IEnergyStorage wiredTarget(ServerLevel world,BlockPos pos,Direction side){
        if(world.getBlockEntity(pos) instanceof NativePowerInterface node)
            return side==PowerInterface.socket(node.getBlockState())?node.socket:null;
        return world.getCapability(Capabilities.EnergyStorage.BLOCK,pos,side);
    }

    @Override int push(ServerLevel world,BlockPos pos,Direction side,boolean wired){
        var target=wired?wiredTarget(world,pos,side):world.getCapability(Capabilities.EnergyStorage.BLOCK,pos,side);
        if(target==null || !target.canReceive())return 0;
        int accepted=Math.clamp(target.receiveEnergy(stored,false),0,stored);
        if(accepted>0){stored-=accepted;setChanged();}
        return accepted;
    }

    private final class Port implements IEnergyStorage {
        private final boolean wired;
        Port(boolean wired){this.wired=wired;}
        public boolean canReceive(){return available() && importing()!=wired;}
        public boolean canExtract(){return !wired && available() && !importing();}
        public int getEnergyStored(){return stored;}
        public int getMaxEnergyStored(){return CAPACITY;}
        public int receiveEnergy(int amount,boolean simulate){
            int n=offer(amount,wired);
            if(n>0 && !simulate){stored+=n;changed();}
            return n;
        }
        public int extractEnergy(int amount,boolean simulate){
            int n=wired?0:take(amount);
            if(n>0 && !simulate){stored-=n;changed();}
            return n;
        }
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.saveAdditional(tag,lookup);
        tag.putInt("energy",stored);
        if(owner!=null)tag.putUUID("owner",owner);
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.loadAdditional(tag,lookup);
        stored=Math.clamp(tag.getInt("energy"),0,CAPACITY);
        owner=tag.hasUUID("owner")?tag.getUUID("owner"):null;
    }
}
