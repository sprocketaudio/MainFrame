package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.hardware.power.SteamFluid;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.*;

final class NativeBioNode extends BioNode {
    private static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,"mainframe");
    static final java.util.function.Supplier<BlockEntityType<NativeBioNode>> TYPE=TYPES.register("bio_simulation",
            ()->new BlockEntityType<>(NativeBioNode::new,true,controller,hatch));
    NativeBioNode(BlockPos pos,BlockState state){super(TYPE.get(),pos,state);}
    static void install(IEventBus bus){
        TYPES.register(bus);
        bus.addListener((RegisterCapabilitiesEvent event)->event.registerBlockEntity(Capabilities.Item.BLOCK,
                TYPE.get(),(node,side)->node.tank()?node.cells:null));
        bus.addListener((RegisterCapabilitiesEvent event)->event.registerBlockEntity(Capabilities.Fluid.BLOCK,
                TYPE.get(),(node,side)->node.tank()?node.input:null));
    }
    private final Input input=new Input();
    private final ResourceHandler<ItemResource> cells=new ResourceHandler<>(){
        public int size(){return 1;}
        public ItemResource getResource(int i){return ItemResource.EMPTY;}
        public long getAmountAsLong(int i){return 0;}
        public long getCapacityAsLong(int i,ItemResource r){return i==0?cellRoom():0;}
        public boolean isValid(int i,ItemResource r){return i==0 && tank() && !r.isEmpty() && cell(r.toStack());}
        public int insert(int i,ItemResource r,int amount,TransactionContext tx){
            if(amount<=0 || !isValid(i,r))return 0;
            int received=Math.min(amount,cellRoom());
            return input.insert(0,FluidResource.of(SteamFluid.SYNAPTIC.get()),received*1000,tx)/1000;
        }
        public int extract(int i,ItemResource r,int amount,TransactionContext tx){return 0;}
    };
    private final class Input extends SnapshotJournal<Tank> implements ResourceHandler<FluidResource>{
        public int size(){return 1;}
        public FluidResource getResource(int i){return getAmountAsLong(i)>0?FluidResource.of(liquid()):FluidResource.EMPTY;}
        public long getAmountAsLong(int i){return i==0 && tank()?fluid:0;}
        public long getCapacityAsLong(int i,FluidResource r){return i==0?CAPACITY:0;}
        public boolean isValid(int i,FluidResource r){return i==0 && !r.isEmpty() && accepts(r.getFluid()) && r.equals(FluidResource.of(r.getFluid()));}
        public int insert(int i,FluidResource r,int amount,TransactionContext tx){
            if(amount<=0 || !isValid(i,r))return 0;
            int received=Math.min(CAPACITY-fluid,amount);
            if(received>0){updateSnapshots(tx);fill(r.getFluid(),received);}
            return received;
        }
        public int extract(int i,FluidResource r,int amount,TransactionContext tx){return 0;}
        protected Tank createSnapshot(){return new Tank(fluid,medium);}
        protected void revertToSnapshot(Tank previous){fluid=previous.amount();medium=previous.medium();}
        protected void onRootCommit(Tank previous){setChanged();}
    }
    @Override public void handleUpdateTag(ValueInput input){receive(input.getStringOr("projection",""));}
    @Override public void onDataPacket(net.minecraft.network.Connection connection,ValueInput input){handleUpdateTag(input);}
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putInt("fluid",fluid);
        out.putString("medium",medium);
        out.putInt("requested",requested);
        out.putInt("target",target);
        out.putInt("priority",priority);
        out.putLong("progress",progress);
        out.putString("name",name);
        out.putString("family",family);
        out.putBoolean("enabled",enabled);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        fluid=in.getIntOr("fluid",0);
        requested=in.getIntOr("requested",1);
        target=in.getIntOr("target",256);
        priority=in.getIntOr("priority",5);
        progress=in.getLongOr("progress",0);
        name=in.getStringOr("name","");
        family=in.getStringOr("family","");
        enabled=in.getBooleanOr("enabled",false);
        medium=in.getStringOr("medium",SYNAPTIC);
        fluid=Math.clamp(fluid,0,CAPACITY);
        requested=Math.clamp(requested,1,400);
        target=Math.max(0,target);
        priority=Math.clamp(priority,1,9);
        progress=Math.max(0,progress);
    }
}
