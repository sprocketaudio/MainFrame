package net.sprocketgames.mainframe.terminal;

import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.sprocketgames.mainframe.hardware.CpuEntity;

/** One persistent inventory for all viewers of the same array. */
public final class PairingSlots extends SimpleContainer {
    private final CpuEntity array;
    private static final String KEY="mainframe_pairing_";
    private boolean loading=true;
    public PairingSlots(CpuEntity array){
        super(2);
        this.array=array;
        var ops=array.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for(int i=0;i<2;i++){
            var data=array.getPersistentData().get(KEY+i);
            if(data!=null)setItem(i,ItemStack.CODEC.parse(ops,data).getOrThrow());
        }
        loading=false;
    }
    @Override public void setChanged(){
        super.setChanged();
        if(loading)return;
        var ops=array.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for(int i=0;i<2;i++){
            var stack=getItem(i);
            if(stack.isEmpty())array.getPersistentData().remove(KEY+i);
            else array.getPersistentData().put(KEY+i,ItemStack.CODEC.encodeStart(ops,stack).getOrThrow());
        }
        array.setChanged();
    }
    public void drop(){
        if(!(array.getLevel() instanceof ServerLevel level))return;
        for(int i=0;i<2;i++)Block.popResource(level,array.getBlockPos(),removeItemNoUpdate(i));
        setChanged();
    }
}
