package net.sprocketgames.mainframe.hardware.charge;

import net.minecraft.core.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.*;
import net.sprocketgames.mainframe.hardware.AdvancedEnergy;
import net.minecraft.nbt.*;
import net.minecraft.world.level.Level;

final class NativeStation extends ChargingStation {
    private final AdvancedEnergy input=new AdvancedEnergy(this);
    NativeStation(BlockPos pos,BlockState state){super(pos,state);}
    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,TYPE.get(),
                (station,side)->station.rear(side)?station.input:null);
    }

    static final class Housing extends ChargingBlock {
        Housing(Properties properties){super(properties);}
        @Override protected void onRemove(BlockState state,Level world,BlockPos pos,BlockState next,boolean moved){
            if(!next.is(this) && world.getBlockEntity(pos) instanceof ChargingStation station)station.drop();
            super.onRemove(state,world,pos,next,moved);
        }
    }
    static BlockEntityType<NativeStation> type(Block block){return BlockEntityType.Builder.of(NativeStation::new,block).build(null);}
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.saveAdditional(tag,lookup);
        tag.putInt("energy",energy);
        tag.putBoolean("wireless",wireless);
        if(owner!=null)tag.putUUID("owner",owner);
        tag.put("items",ItemStack.OPTIONAL_CODEC.listOf().encodeStart(lookup.createSerializationContext(NbtOps.INSTANCE),contents()).getOrThrow());
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.loadAdditional(tag,lookup);
        energy=tag.getInt("energy");
        wireless=!tag.contains("wireless") || tag.getBoolean("wireless");
        owner=tag.hasUUID("owner")?tag.getUUID("owner"):null;
        if(tag.contains("items"))restore(ItemStack.OPTIONAL_CODEC.listOf().parse(lookup.createSerializationContext(NbtOps.INSTANCE),tag.get("items")).getOrThrow());
    }
    static boolean rechargeable(ItemStack stack){
        var handler=stack.getCapability(Capabilities.EnergyStorage.ITEM);
        return handler!=null && handler.canReceive() && handler.getMaxEnergyStored()>0;
    }
    static int transfer(ItemStack stack,int amount,boolean simulate){
        var handler=stack.getCapability(Capabilities.EnergyStorage.ITEM);
        return handler!=null && handler.canReceive()?handler.receiveEnergy(amount,simulate):0;
    }
}
