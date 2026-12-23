package net.sprocketgames.mainframe.hardware;

public record AdvancedEnergy(EnergyInput device) implements net.neoforged.neoforge.energy.IEnergyStorage {
    public int receiveEnergy(int maxReceive,boolean simulate){return device.online()?device.receive(maxReceive,simulate):0;}
    public int extractEnergy(int maxExtract,boolean simulate){return 0;}
    public boolean canReceive(){return true;}
    public boolean canExtract(){return false;}
    public int getEnergyStored(){return device.stored();}
    public int getMaxEnergyStored(){return device.capacity();}
}
