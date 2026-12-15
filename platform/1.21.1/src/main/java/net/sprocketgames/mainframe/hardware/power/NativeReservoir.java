package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.*;

import net.minecraft.nbt.CompoundTag;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

final class NativeReservoir extends ReservoirNode {
    NativeReservoir(BlockPos pos,BlockState state){super(pos,state);}
    static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.FluidHandler.BLOCK, PowerRegistration.RESERVOIR.get(),(n,face)->
            face!=null && n.role()==ReservoirBlock.Role.INPUT
                && n.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)==face ? new Port(n,face) : null);
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.saveAdditional(tag,registries);saveShare();
        if(owner!=null)tag.putUUID("owner",owner);tag.putInt("volume",stored);tag.putDouble("energy",energy);
        tag.putBoolean("steam",steam);tag.putDouble("vaporisation",charge);
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.loadAdditional(tag,registries);owner=tag.hasUUID("owner")?tag.getUUID("owner"):null;
        stored=Math.max(0,tag.getInt("volume"));energy=tag.getDouble("energy");
        steam=tag.getBoolean("steam");charge=tag.getDouble("vaporisation");
    }
    static final class Transfers { Transfers(ReservoirNetwork.Group g){} }
    private record Port(NativeReservoir node,Direction face) implements IFluidHandler{
        public int getTanks(){return 1;}
        public FluidStack getFluidInTank(int i){var g=node.port(face);if(i!=0 || g==null)return FluidStack.EMPTY;
            return new FluidStack(SteamFluid.of(g.tank),g.tank.volume());}
        public int getTankCapacity(int i){var g=node.port(face);return i==0 && g!=null?g.tank.capacity():0;}
        public boolean isFluidValid(int i,FluidStack s){return i==0 && SteamFluid.accepts(node.port(face),s.getFluid())
                && FluidStack.isSameFluidSameComponents(s,new FluidStack(s.getFluid(),1));}
        public int fill(FluidStack stack,FluidAction action){
            var g=node.port(face);if(g==null)return 0;
            if(!isFluidValid(0,stack))return 0;
            int accepted=Math.clamp(stack.getAmount(),0,g.tank.fluid().steam()?g.freeSpace():g.tank.capacity()-g.tank.volume());
            if(action.simulate() || accepted==0)return accepted;
            int filled=g.fill(stack.getFluid()!=Fluids.WATER,accepted);
            if(filled>0)g.dirty();
            return filled;
        }
        public FluidStack drain(FluidStack stack,FluidAction action){
            var g=node.port(face);
            if(g==null || g.tank.volume()==0 || !FluidStack.isSameFluidSameComponents(stack,new FluidStack(SteamFluid.of(g.tank),1)))return FluidStack.EMPTY;
            return drain(stack.getAmount(),action);
        }
        public FluidStack drain(int request,FluidAction action){
            var g=node.port(face);
            if(g==null)return FluidStack.EMPTY;
            int take=Math.clamp(request,0,g.available());
            var stack=new FluidStack(SteamFluid.of(g.tank),take);
            if(take>0 && action.execute()){g.drain(take);g.dirty();}
            return stack;
        }
    }
}
