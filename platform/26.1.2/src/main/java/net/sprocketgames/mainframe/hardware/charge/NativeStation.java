package net.sprocketgames.mainframe.hardware.charge;

import net.minecraft.core.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.*;
import net.sprocketgames.mainframe.hardware.AdvancedEnergy;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class NativeStation extends ChargingStation {
    private final AdvancedEnergy input=new AdvancedEnergy(this);
    NativeStation(BlockPos pos,BlockState state){super(pos,state);}
    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.Energy.BLOCK,TYPE.get(),
                (station,side)->station.rear(side)?station.input:null);
    }

    static final class Housing extends ChargingBlock {
        Housing(Properties properties){super(properties);}
    }
    static BlockEntityType<NativeStation> type(Block block){return new BlockEntityType<>(NativeStation::new,true,block);}
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        drop();
        super.preRemoveSideEffects(pos,state);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putInt("energy",energy);
        out.putBoolean("wireless",wireless);
        if(owner!=null)out.store("owner",UUIDUtil.CODEC,owner);
        out.store("items",ItemStack.OPTIONAL_CODEC.listOf(),contents());
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        energy=in.getIntOr("energy",0);
        wireless=in.getBooleanOr("wireless",true);
        owner=in.read("owner",UUIDUtil.CODEC).orElse(null);
        restore(in.read("items",ItemStack.OPTIONAL_CODEC.listOf()).orElse(java.util.List.of()));
    }
    static boolean rechargeable(ItemStack stack){
        var handler=ItemAccess.forStack(stack).getCapability(Capabilities.Energy.ITEM);
        return handler!=null && handler.getCapacityAsLong()>0
                && (handler.getAmountAsLong()>=handler.getCapacityAsLong() || transfer(stack,RATE,true)>0);
    }
    static int transfer(ItemStack stack,int amount,boolean simulate){
        var handler=ItemAccess.forStack(stack).getCapability(Capabilities.Energy.ITEM);
        if(handler==null)return 0;
        try(var tx=Transaction.openRoot()){
            int accepted=handler.insert(amount,tx);
            if(!simulate && accepted>0)tx.commit();
            return accepted;
        }
    }
}
