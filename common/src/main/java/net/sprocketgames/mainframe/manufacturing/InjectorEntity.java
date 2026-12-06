package net.sprocketgames.mainframe.manufacturing;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class InjectorEntity extends BlockEntity {
    UUID identity=UUID.randomUUID();
    private boolean released;
    final SimpleContainer inventory=new SimpleContainer(1) {
        @Override public boolean canPlaceItem(int slot,ItemStack stack){return !released && !isRemoved() && NativeInjector.reagent(stack);}
        @Override public void setChanged(){super.setChanged();InjectorEntity.this.setChanged();}
    };

    protected InjectorEntity(BlockEntityType<?> type,BlockPos pos,BlockState state){super(type,pos,state);}
    ItemStack stack(){return inventory.getItem(0);}
    boolean available(String reagent,int count){
        return !released && !isRemoved() && MachineEntity.item(stack()).equals(reagent) && stack().getCount()>=count;
    }
    void consume(int count){inventory.removeItem(0,count);}
    void release(){
        if(released || !(level instanceof ServerLevel world))return;
        released=true;
        var drop=inventory.removeItemNoUpdate(0);
        if(!drop.isEmpty())Block.popResource(world,worldPosition,drop);
    }
}
