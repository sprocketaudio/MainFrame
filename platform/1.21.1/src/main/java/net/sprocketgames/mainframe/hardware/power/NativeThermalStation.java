package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.energy.IEnergyStorage;

final class NativeThermalStation extends ThermalStationNode implements IEnergyStorage {
    NativeThermalStation(BlockPos pos,BlockState state){super(pos,state);}

    private record Feed(ThermalStationNode node,Direction side) implements IFluidHandler{
        public int getTanks(){return 1;}
        public FluidStack getFluidInTank(int i){
            var source=node.feedSource(side);
            return i==0 && source!=null && source.feedWater>0?new FluidStack(Fluids.WATER,source.feedWater):FluidStack.EMPTY;
        }
        public int getTankCapacity(int i){return i==0?ThermalStationNode.FEED_CAPACITY:0;}
        public boolean isFluidValid(int i,FluidStack stack){
            return i==0 && FluidStack.isSameFluidSameComponents(stack,new FluidStack(Fluids.WATER,1));
        }
        public int fill(FluidStack stack,FluidAction action){
            var source=node.feedSource(side);
            if(source==null || !isFluidValid(0,stack))return 0;
            int accepted=source.feedAccept(stack.getAmount());
            if(action.execute() && accepted>0){
                source.feedWater+=accepted;
                source.setChanged();
            }
            return accepted;
        }
        public FluidStack drain(FluidStack stack,FluidAction action){return FluidStack.EMPTY;}
        public FluidStack drain(int amount,FluidAction action){return FluidStack.EMPTY;}
    }

    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK,PowerRegistration.THERMAL_STATIONS.get(),
                (node,side)->node.kind()==ThermalStationBlock.Kind.WATER_FEED && side==node.front()?new Feed(node,side):null);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,PowerRegistration.THERMAL_STATIONS.get(),
                (node,side)->node.fuelFace(side)?new InvWrapper(node.inventory){
                    @Override public void setStackInSlot(int slot,ItemStack stack){
                        if(node.fuelFace(side) && (stack.isEmpty() || fuel(stack)!=null))super.setStackInSlot(slot,stack);
                    }
                    @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){
                        return node.fuelFace(side) && fuel(stack)!=null?super.insertItem(slot,stack,simulate):stack;
                    }
                    @Override public ItemStack extractItem(int slot,int amount,boolean simulate){
                        return node.fuelFace(side)?super.extractItem(slot,amount,simulate):ItemStack.EMPTY;
                    }
                }:null);
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,PowerRegistration.THERMAL_STATIONS.get(),
                (node,side)->node.kind()==ThermalStationBlock.Kind.OUTPUT && node.socket()==side?node:null);
    }

    @Override int push(ServerLevel world,BlockPos pos,Direction side,boolean wired){
        int offer=available();
        if(offer==0)return 0;
        var target=wired?net.sprocketgames.mainframe.hardware.wiring.NativePowerInterface.wiredTarget(world,pos,side)
                :world.getCapability(Capabilities.EnergyStorage.BLOCK,pos,side);
        var source=source();
        if(target==null || source==null || !target.canReceive())return 0;
        spend(source,offer);
        int accepted=0;
        try{
            accepted=Math.clamp(target.receiveEnergy(offer,false),0,offer);
            return accepted;
        }finally{
            int rejected=offer-accepted;
            source.stored+=rejected;source.delivered-=rejected;sent-=rejected;
            if(accepted>0)source.setChanged();
        }
    }

    @Override public int receiveEnergy(int quantity,boolean simulate){return 0;}
    @Override public int extractEnergy(int quantity,boolean simulate){
        var source=source();
        if(source==null)return 0;
        int accepted=Math.clamp(quantity,0,available());
        if(accepted>0 && !simulate){spend(source,accepted);source.setChanged();}
        return accepted;
    }
    @Override public int getEnergyStored(){var source=source();return source==null?0:source.stored;}
    @Override public int getMaxEnergyStored(){return ThermalPlant.BUFFER;}
    @Override public boolean canReceive(){return false;}
    @Override public boolean canExtract(){return source()!=null;}

    static class Housing extends ThermalStationBlock{
        Housing(Properties properties,Kind kind){super(properties,kind);}
        @Override protected void onRemove(BlockState state,net.minecraft.world.level.Level world,BlockPos pos,BlockState next,boolean moving){
            if(!state.is(next.getBlock()) && world.getBlockEntity(pos) instanceof ThermalStationNode node)node.dropInventory();
            super.onRemove(state,world,pos,next,moving);
        }
    }

    @Override protected void saveAdditional(CompoundTag out,HolderLookup.Provider lookup){
        super.saveAdditional(out,lookup);
        if(owner!=null)out.putUUID("owner",owner);
        out.putBoolean("enabled",enabled);
        out.putInt("energy",stored);
        out.putDouble("burnHU",burning==null?0:remaining*burning.heat);
        out.putInt("fuelType",burning==null?-1:burning.ordinal());
        if(feedWater>0){
            out.putInt("feedWater",feedWater);
            out.putDouble("feedHeat",feedHeat);
        }
        if(heldTicks>0){
            out.putDouble("heldCoalHU",heldTicks*heldFuel.heat);
            out.putBoolean("heldBlock",heldFuel==ThermalPlant.Fuel.COAL_BLOCK || heldFuel==ThermalPlant.Fuel.CHARCOAL_BLOCK);
            out.putBoolean("heldCharcoal",heldFuel==ThermalPlant.Fuel.CHARCOAL || heldFuel==ThermalPlant.Fuel.CHARCOAL_BLOCK);
        }
        out.putDouble("temperature",chamberTemperature);
        if(!inventory.isEmpty())out.put("fuel",inventory.getItem(0).save(lookup));
    }
    @Override protected void loadAdditional(CompoundTag in,HolderLookup.Provider lookup){
        super.loadAdditional(in,lookup);
        owner=in.hasUUID("owner")?in.getUUID("owner"):null;
        restore(!in.contains("enabled") || in.getBoolean("enabled"),in.getInt("energy"),in.contains("burnHU")?in.getDouble("burnHU"):Double.NaN,in.getDouble("burn"),
                in.contains("fuelType")?in.getInt("fuelType"):-1,in.contains("temperature")?in.getDouble("temperature"):20,
                ItemStack.parseOptional(lookup,in.getCompound("fuel")));
        restoreFeed(in.getInt("feedWater"),in.getDouble("feedHeat"));
        boolean charcoal=in.getBoolean("heldCharcoal");
        heldFuel=in.getBoolean("heldBlock")?
                (charcoal?ThermalPlant.Fuel.CHARCOAL_BLOCK:ThermalPlant.Fuel.COAL_BLOCK):
                (charcoal?ThermalPlant.Fuel.CHARCOAL:ThermalPlant.Fuel.COAL);
        heldTicks=heldFuel.restoreBurn(in.getDouble("heldCoalHU"),0);
    }

    private void restore(boolean running,int buffer,double burnHU,double burn,int type,double temperature,ItemStack stack){
        var fuels=ThermalPlant.Fuel.values();
        enabled=running;
        stored=Math.clamp(buffer,0,ThermalPlant.BUFFER);
        burning=type>=0 && type<fuels.length?fuels[type]:null;
        remaining=burning==null?0:burning.restoreBurn(burnHU,burn);
        chamberTemperature=Double.isFinite(temperature)?Math.clamp(temperature,-273,1000):20;
        inventory.setItem(0,fuel(stack)==null?ItemStack.EMPTY:stack);
    }
}
