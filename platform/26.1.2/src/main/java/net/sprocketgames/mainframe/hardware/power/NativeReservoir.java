package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.*;

import net.minecraft.nbt.CompoundTag;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.fluids.FluidStack;
import net.sprocketgames.mainframe.core.CoolantReservoir.Portion;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.*;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.*;

final class NativeReservoir extends ReservoirNode {
    NativeReservoir(BlockPos pos,BlockState state){super(pos,state);}
    static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.Fluid.BLOCK, PowerRegistration.RESERVOIR.get(),(n,face)->
            face!=null && (n.role()==ReservoirBlock.Role.INPUT || n.role()==ReservoirBlock.Role.OUTPUT)
                && n.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)==face ? new Port(n,face) : null);
    }
    private static Portion offered(ReservoirNetwork.Group g,FluidStack stack,int amount){
        if(stack.getFluid()!=Fluids.WATER || amount<=0)return null;
        return Portion.at(g.tank.fluid(),amount,g.tank.fluid().freshTemperature());
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);saveShare();
        out.storeNullable("owner",UUIDUtil.CODEC,owner);out.putInt("volume",stored);out.putDouble("energy",energy);out.putDouble("conversionLoss",conversionLoss);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);owner=in.read("owner",UUIDUtil.CODEC).orElse(null);
        stored=Math.max(0,in.getIntOr("volume",0));energy=in.getDoubleOr("energy",0);conversionLoss=in.getDoubleOr("conversionLoss",0);
    }
    private record Snapshot(Portion portion,double loss){}
    static final class Transfers extends SnapshotJournal<Snapshot>{
        final ReservoirNetwork.Group group;
        Transfers(ReservoirNetwork.Group g){group=g;}
        @Override protected Snapshot createSnapshot(){var t=group.tank;return new Snapshot(new Portion(t.fluid(),t.volume(),t.energy()),group.conversionLoss);}
        @Override protected void revertToSnapshot(Snapshot snapshot){group.tank.restore(snapshot.portion);group.conversionLoss=snapshot.loss;}
        @Override protected void onRootCommit(Snapshot snapshot){group.dirty();}
        void begin(TransactionContext tx){updateSnapshots(tx);}
    }
    private record Port(NativeReservoir node,Direction face) implements ResourceHandler<FluidResource>{
        public int size(){return 1;}
        public FluidResource getResource(int i){
            var g=node.port(face);if(i!=0 || g==null || getAmountAsLong(i)==0)return FluidResource.EMPTY;
            return FluidResource.of(node.role()==ReservoirBlock.Role.INPUT?Fluids.WATER:HotWater.STILL.get());
        }
        public long getAmountAsLong(int i){var g=node.port(face);return i==0 && g!=null?(node.role()==ReservoirBlock.Role.INPUT?g.tank.volume():g.available()):0;}
        public long getCapacityAsLong(int i,FluidResource r){var g=node.port(face);return i==0 && g!=null?g.tank.capacity():0;}
        public boolean isValid(int i,FluidResource r){return i==0 && r.getFluid()==(node.role()==ReservoirBlock.Role.INPUT?Fluids.WATER:HotWater.STILL.get()) && node.port(face)!=null;}
        public int insert(int i,FluidResource r,int amount,TransactionContext tx){
            var g=node.port(face);
            if(i!=0 || amount<=0 || g==null || node.role()!=ReservoirBlock.Role.INPUT)return 0;
            var portion=offered(g,r.toStack(1),Math.min(amount,g.tank.capacity()-g.tank.volume()));
            if(portion==null)return 0;
            g.transfers.begin(tx);return g.tank.fill(portion);
        }
        public int extract(int i,FluidResource r,int amount,TransactionContext tx){
            var g=node.port(face);
            if(i!=0 || amount<=0 || g==null || node.role()!=ReservoirBlock.Role.OUTPUT || g.tank.volume()==0
                    || !r.equals(FluidResource.of(HotWater.STILL.get())))return 0;
            int take=Math.min(amount,g.available());if(take==0)return 0;
            g.transfers.begin(tx);g.export(take);return take;
        }
    }
}
