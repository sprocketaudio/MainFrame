package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.*;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.*;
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
            face!=null && n.role()==ReservoirBlock.Role.INPUT
                && n.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)==face ? new Port(n,face) : null);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);saveShare();
        out.storeNullable("owner",UUIDUtil.CODEC,owner);out.putInt("volume",stored);out.putDouble("energy",energy);
        out.putBoolean("steam",steam);out.putDouble("vaporisation",charge);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);owner=in.read("owner",UUIDUtil.CODEC).orElse(null);
        stored=Math.max(0,in.getIntOr("volume",0));energy=in.getDoubleOr("energy",0);
        steam=in.getBooleanOr("steam",false);charge=in.getDoubleOr("vaporisation",0);
    }
    static final class Transfers extends SnapshotJournal<Portion>{
        final ReservoirNetwork.Group group;
        Transfers(ReservoirNetwork.Group g){group=g;}
        @Override protected Portion createSnapshot(){return group.tank.snapshot();}
        @Override protected void revertToSnapshot(Portion snapshot){group.tank.restore(snapshot);}
        @Override protected void onRootCommit(Portion snapshot){group.dirty();}
        void begin(TransactionContext tx){updateSnapshots(tx);}
    }
    private record Port(NativeReservoir node,Direction face) implements ResourceHandler<FluidResource>{
        public int size(){return 1;}
        public FluidResource getResource(int i){
            var g=node.port(face);if(i!=0 || g==null || getAmountAsLong(i)==0)return FluidResource.EMPTY;
            return FluidResource.of(SteamFluid.of(g.tank));
        }
        public long getAmountAsLong(int i){var g=node.port(face);return i==0 && g!=null?g.tank.volume():0;}
        public long getCapacityAsLong(int i,FluidResource r){var g=node.port(face);return i==0 && g!=null?g.tank.capacity():0;}
        public boolean isValid(int i,FluidResource r){return i==0 && SteamFluid.accepts(node.port(face),r.getFluid()) && r.equals(FluidResource.of(r.getFluid()));}
        public int insert(int i,FluidResource r,int amount,TransactionContext tx){
            var g=node.port(face);
            if(i!=0 || amount<=0 || g==null)return 0;
            if(!isValid(i,r))return 0;
            int accepted=Math.min(amount,g.tank.fluid().steam()?g.freeSpace():g.tank.capacity()-g.tank.volume());
            if(accepted==0)return 0;
            g.transfers.begin(tx);
            return g.fill(r.getFluid()!=Fluids.WATER,accepted);
        }
        public int extract(int i,FluidResource r,int amount,TransactionContext tx){
            var g=node.port(face);
            if(i!=0 || amount<=0 || g==null || g.tank.volume()==0
                    || !r.equals(FluidResource.of(SteamFluid.of(g.tank))))return 0;
            int take=Math.min(amount,g.available());if(take==0)return 0;
            g.transfers.begin(tx);g.drain(take);return take;
        }
    }
}
