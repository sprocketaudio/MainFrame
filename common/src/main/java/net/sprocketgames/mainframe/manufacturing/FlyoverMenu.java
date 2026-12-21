package net.sprocketgames.mainframe.manufacturing;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.terminal.StationPacket.InventoryAction;

/** Server side of the inventory flyover. Slot zero is the selected slot. */
public abstract class FlyoverMenu extends AbstractContainerMenu {
    protected final ServerPlayer player;

    protected FlyoverMenu(ServerPlayer player){
        super(null,0);
        this.player=player;
    }

    protected final void attach(Slot selected){
        addSlot(selected);
        for(int i=0;i<36;i++)addSlot(new Slot(player.getInventory(),i,0,0));
    }

    public final void gesture(InventoryAction action,int button,List<Integer> targets){
        if(!stillValid(player) || button<0 || button>1 || targets.isEmpty()
                || targets.size()>slots.size() || targets.stream().anyMatch(id->id<0 || id>=slots.size())
                || targets.stream().distinct().count()!=targets.size())return;
        if(action==InventoryAction.DRAG){
            var destinations=targets;
            if(getCarried().isEmpty()){
                NativeMachine.clickInventory(this,targets.getFirst(),button,false,player);
                destinations=targets.subList(1,targets.size());
            }
            if(!getCarried().isEmpty() && !destinations.isEmpty()){
                if(destinations.size()==1)NativeMachine.clickInventory(this,destinations.getFirst(),button,false,player);
                else NativeMachine.dragInventory(this,destinations,button,player);
            }
        }else if(targets.size()==1 && (action==InventoryAction.PICKUP || action==InventoryAction.QUICK_MOVE)){
            NativeMachine.clickInventory(this,targets.getFirst(),button,action==InventoryAction.QUICK_MOVE,player);
        }
        player.inventoryMenu.broadcastChanges();
    }

    @Override public ItemStack quickMoveStack(Player viewer,int index){
        var slot=slots.get(index);
        var stack=slot.getItem();
        if(stack.isEmpty())return ItemStack.EMPTY;
        var original=stack.copy();
        if(index==0 || index>=37){
            moveItemStackTo(stack,10,37,false);
            if(!stack.isEmpty())moveItemStackTo(stack,1,10,false);
        }else if(slots.getFirst().mayPlace(stack)){
            moveItemStackTo(stack,0,1,false);
        }
        if(stack.getCount()==original.getCount())return ItemStack.EMPTY;
        if(stack.isEmpty())slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    public final void close(){
        removed(player);
        player.inventoryMenu.broadcastChanges();
    }
}
