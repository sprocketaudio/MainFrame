package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.DelegatingResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.*;

final class NativeThermalStation extends ThermalStationNode implements EnergyHandler {
    NativeThermalStation(BlockPos pos,BlockState state){super(pos,state);}

    private static final class Feed extends SnapshotJournal<Integer> implements ResourceHandler<FluidResource>{
        private final ThermalStationNode node;
        private final Direction side;
        private ThermalStationNode target;
        Feed(ThermalStationNode node,Direction side){this.node=node;this.side=side;}
        public int size(){return 1;}
        public FluidResource getResource(int i){return getAmountAsLong(i)>0?FluidResource.of(Fluids.WATER):FluidResource.EMPTY;}
        public long getAmountAsLong(int i){
            var source=node.feedSource(side);
            return i==0 && source!=null?source.feedWater:0;
        }
        public long getCapacityAsLong(int i,FluidResource r){return i==0?ThermalStationNode.FEED_CAPACITY:0;}
        public boolean isValid(int i,FluidResource r){return i==0 && r.equals(FluidResource.of(Fluids.WATER));}
        public int insert(int i,FluidResource r,int amount,TransactionContext tx){
            var source=node.feedSource(side);
            if(source==null || !isValid(i,r))return 0;
            int accepted=source.feedAccept(amount);
            if(accepted>0){
                target=source;
                updateSnapshots(tx);
                source.feedWater+=accepted;
            }
            return accepted;
        }
        public int extract(int i,FluidResource r,int amount,TransactionContext tx){return 0;}
        protected Integer createSnapshot(){return target.feedWater;}
        protected void revertToSnapshot(Integer water){target.feedWater=water;}
        protected void onRootCommit(Integer water){target.setChanged();}
    }

    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.Fluid.BLOCK,PowerRegistration.THERMAL_STATIONS.get(),
                (node,side)->node.kind()==ThermalStationBlock.Kind.WATER_FEED && side==node.front()?new Feed(node,side):null);
        event.registerBlockEntity(Capabilities.Item.BLOCK,PowerRegistration.THERMAL_STATIONS.get(),
                (node,side)->node.fuelFace(side)?new DelegatingResourceHandler<ItemResource>(VanillaContainerWrapper.of(node.inventory)){
                    @Override public int insert(int slot,ItemResource item,int amount,TransactionContext tx){
                        return node.fuelFace(side) && !item.isEmpty() && fuel(item.toStack())!=null
                                ?super.insert(slot,item,amount,tx):0;
                    }
                    @Override public int insert(ItemResource item,int amount,TransactionContext tx){
                        return node.fuelFace(side) && !item.isEmpty() && fuel(item.toStack())!=null
                                ?super.insert(item,amount,tx):0;
                    }
                    @Override public int extract(int slot,ItemResource item,int amount,TransactionContext tx){
                        return node.fuelFace(side)?super.extract(slot,item,amount,tx):0;
                    }
                    @Override public int extract(ItemResource item,int amount,TransactionContext tx){
                        return node.fuelFace(side)?super.extract(item,amount,tx):0;
                    }
                }:null);
        event.registerBlockEntity(Capabilities.Energy.BLOCK,PowerRegistration.THERMAL_STATIONS.get(),
                (node,side)->node.kind()==ThermalStationBlock.Kind.OUTPUT && node.socket()==side?node:null);
    }

    @Override int push(ServerLevel world,BlockPos pos,Direction side,boolean wired){
        int offer=available();
        if(offer==0)return 0;
        var target=wired?net.sprocketgames.mainframe.hardware.wiring.NativePowerInterface.wiredTarget(world,pos,side)
                :world.getCapability(Capabilities.Energy.BLOCK,pos,side);
        if(target==null)return 0;
        try(var tx=Transaction.openRoot()){
            int accepted=target.insert(offer,tx);
            if(accepted<=0 || accepted>offer || extract(accepted,tx)!=accepted)return 0;
            tx.commit();
            return accepted;
        }
    }

    @Override public int insert(int quantity,TransactionContext tx){return 0;}
    @Override public int extract(int quantity,TransactionContext tx){
        var source=source();
        if(source==null)return 0;
        int accepted=Math.clamp(quantity,0,available());
        if(accepted>0){
            withdrawals.track(tx);
            spend(source,accepted);
        }
        return accepted;
    }
    @Override public long getAmountAsLong(){var source=source();return source==null?0:source.stored;}
    @Override public long getCapacityAsLong(){return ThermalPlant.BUFFER;}

    private record Balance(ThermalStationNode source,int energy,int sent,int delivered){}
    private final Withdrawals withdrawals=new Withdrawals();
    private final class Withdrawals extends SnapshotJournal<Balance>{
        void track(TransactionContext tx){updateSnapshots(tx);}
        @Override protected Balance createSnapshot(){
            var source=source();
            return new Balance(source,source.stored,sent,source.delivered);
        }
        @Override protected void revertToSnapshot(Balance previous){
            previous.source.stored=previous.energy;previous.source.delivered=previous.delivered;sent=previous.sent;
        }
        @Override protected void onRootCommit(Balance previous){previous.source.setChanged();}
    }

    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        dropInventory();super.preRemoveSideEffects(pos,state);
    }

    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(owner!=null)out.store("owner",UUIDUtil.CODEC,owner);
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
        out.store("fuel",ItemStack.OPTIONAL_CODEC,inventory.getItem(0));
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        owner=in.read("owner",UUIDUtil.CODEC).orElse(null);
        restore(in.getBooleanOr("enabled",true),in.getIntOr("energy",0),in.getDoubleOr("burnHU",Double.NaN),in.getDoubleOr("burn",0),
                in.getIntOr("fuelType",-1),in.getDoubleOr("temperature",20),in.read("fuel",ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY));
        restoreFeed(in.getIntOr("feedWater",0),in.getDoubleOr("feedHeat",0));
        boolean charcoal=in.getBooleanOr("heldCharcoal",false);
        heldFuel=in.getBooleanOr("heldBlock",false)?
                (charcoal?ThermalPlant.Fuel.CHARCOAL_BLOCK:ThermalPlant.Fuel.COAL_BLOCK):
                (charcoal?ThermalPlant.Fuel.CHARCOAL:ThermalPlant.Fuel.COAL);
        heldTicks=heldFuel.restoreBurn(in.getDoubleOr("heldCoalHU",0),0);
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
