package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.hardware.power.SteamFluid;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.fluids.FluidStack;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

final class NativeBioNode extends BioNode {
    private static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,"mainframe");
    static final java.util.function.Supplier<BlockEntityType<NativeBioNode>> TYPE=TYPES.register("bio_simulation",
            ()->BlockEntityType.Builder.of(NativeBioNode::new,controller,hatch).build(null));
    NativeBioNode(BlockPos pos,BlockState state){super(TYPE.get(),pos,state);}
    static void install(IEventBus bus){
        TYPES.register(bus);
        bus.addListener((RegisterCapabilitiesEvent event)->event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
                TYPE.get(),(node,side)->node.tank()?node.cells:null));
        bus.addListener((RegisterCapabilitiesEvent event)->event.registerBlockEntity(Capabilities.FluidHandler.BLOCK,
                TYPE.get(),(node,side)->node.tank()?node.input:null));
    }
    private final IItemHandler cells=new IItemHandler(){
        public int getSlots(){return 1;}
        public ItemStack getStackInSlot(int slot){return ItemStack.EMPTY;}
        public int getSlotLimit(int slot){return slot==0?cellRoom():0;}
        public boolean isItemValid(int slot,ItemStack stack){return slot==0 && tank() && cell(stack);}
        public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){
            if(!isItemValid(slot,stack))return stack;
            int received=Math.min(stack.getCount(),cellRoom());
            if(!simulate && received>0){medium=SYNAPTIC;fluid+=received*1000;setChanged();}
            return stack.copyWithCount(stack.getCount()-received);
        }
        public ItemStack extractItem(int slot,int amount,boolean simulate){return ItemStack.EMPTY;}
    };
    private final IFluidHandler input=new IFluidHandler(){
        public int getTanks(){return 1;}
        public FluidStack getFluidInTank(int i){return i==0 && tank() && fluid>0?new FluidStack(liquid(),fluid):FluidStack.EMPTY;}
        public int getTankCapacity(int i){return i==0?CAPACITY:0;}
        public boolean isFluidValid(int i,FluidStack stack){
            return i==0 && !stack.isEmpty() && accepts(stack.getFluid()) && FluidStack.isSameFluidSameComponents(stack,new FluidStack(stack.getFluid(),1));
        }
        public int fill(FluidStack stack,FluidAction action){
            if(!isFluidValid(0,stack))return 0;
            int received=Math.min(CAPACITY-fluid,stack.getAmount());
            if(received>0 && action.execute()){NativeBioNode.this.fill(stack.getFluid(),received);setChanged();}
            return received;
        }
        public FluidStack drain(int amount,FluidAction action){return FluidStack.EMPTY;}
        public FluidStack drain(FluidStack stack,FluidAction action){return FluidStack.EMPTY;}
    };
    @Override public void handleUpdateTag(CompoundTag tag,HolderLookup.Provider registries){receive(tag.getString("projection"));}
    @Override public void onDataPacket(net.minecraft.network.Connection connection,
            net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket packet,HolderLookup.Provider registries){
        handleUpdateTag(packet.getTag(),registries);
    }
    @Override protected void saveAdditional(CompoundTag out,HolderLookup.Provider registries){
        super.saveAdditional(out,registries);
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
    @Override protected void loadAdditional(CompoundTag in,HolderLookup.Provider registries){
        super.loadAdditional(in,registries);
        fluid=in.getInt("fluid");
        requested=in.getInt("requested");
        target=in.getInt("target");
        priority=in.getInt("priority");
        progress=in.getLong("progress");
        name=in.getString("name");
        family=in.getString("family");
        enabled=in.getBoolean("enabled");
        medium=in.contains("medium")?in.getString("medium"):SYNAPTIC;
        fluid=Math.clamp(fluid,0,CAPACITY);
        requested=Math.clamp(requested,1,400);
        target=Math.max(0,target);
        priority=Math.clamp(priority,1,9);
        progress=Math.max(0,progress);
    }
}
