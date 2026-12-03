package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.*;

import net.minecraft.nbt.CompoundTag;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.fluids.FluidStack;
import net.sprocketgames.mainframe.core.CoolantReservoir.Portion;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

final class NativeReservoir extends ReservoirNode {
    NativeReservoir(BlockPos pos,BlockState state){super(pos,state);}
    static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.FluidHandler.BLOCK, PowerRegistration.RESERVOIR.get(),(n,face)->
            face!=null && (n.role()==ReservoirBlock.Role.INPUT || n.role()==ReservoirBlock.Role.OUTPUT)
                && n.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)==face ? new Port(n,face) : null);
    }
    private static Portion offered(ReservoirNetwork.Group g,FluidStack stack,int amount){
        if(stack.getFluid()!=Fluids.WATER || amount<=0)return null;
        return Portion.at(g.tank.fluid(),amount,g.tank.fluid().freshTemperature());
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.saveAdditional(tag,registries);saveShare();
        if(owner!=null)tag.putUUID("owner",owner);tag.putInt("volume",stored);tag.putDouble("energy",energy);tag.putDouble("conversionLoss",conversionLoss);
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.loadAdditional(tag,registries);owner=tag.hasUUID("owner")?tag.getUUID("owner"):null;
        stored=Math.max(0,tag.getInt("volume"));energy=tag.getDouble("energy");conversionLoss=tag.getDouble("conversionLoss");
    }
    static final class Transfers { Transfers(ReservoirNetwork.Group g){} }
    private record Port(NativeReservoir node,Direction face) implements IFluidHandler{
        public int getTanks(){return 1;}
        public FluidStack getFluidInTank(int i){var g=node.port(face);if(i!=0 || g==null)return FluidStack.EMPTY;
            return node.role()==ReservoirBlock.Role.INPUT?new FluidStack(Fluids.WATER,g.tank.volume()):new FluidStack(HotWater.STILL.get(),g.available());}
        public int getTankCapacity(int i){var g=node.port(face);return i==0 && g!=null?g.tank.capacity():0;}
        public boolean isFluidValid(int i,FluidStack s){return i==0 && s.getFluid()==(node.role()==ReservoirBlock.Role.INPUT?Fluids.WATER:HotWater.STILL.get()) && node.port(face)!=null;}
        public int fill(FluidStack stack,FluidAction action){
            var g=node.port(face);if(g==null || node.role()!=ReservoirBlock.Role.INPUT)return 0;
            var portion=offered(g,stack,Math.min(stack.getAmount(),g.tank.capacity()-g.tank.volume()));
            if(portion==null)return 0;
            if(action.simulate())return portion.volume();
            int amount=g.tank.fill(portion);g.dirty();return amount;
        }
        public FluidStack drain(FluidStack stack,FluidAction action){
            var g=node.port(face);
            if(g==null || g.tank.volume()==0 || !FluidStack.isSameFluidSameComponents(stack,new FluidStack(HotWater.STILL.get(),1)))return FluidStack.EMPTY;
            return drain(stack.getAmount(),action);
        }
        public FluidStack drain(int request,FluidAction action){
            var g=node.port(face);
            if(g==null || node.role()!=ReservoirBlock.Role.OUTPUT)return FluidStack.EMPTY;
            int take=Math.clamp(request,0,g.available());
            var stack=new FluidStack(HotWater.STILL.get(),take);
            if(take>0 && action.execute()){g.export(take);g.dirty();}
            return stack;
        }
    }
}
