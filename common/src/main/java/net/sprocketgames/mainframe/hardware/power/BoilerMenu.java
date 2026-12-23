package net.sprocketgames.mainframe.hardware.power;

import net.sprocketgames.mainframe.watch.Abilities;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

public final class BoilerMenu extends AbstractContainerMenu {
    static final int WIDTH=184, HEIGHT=162;
    static final int PLAYER_X=(WIDTH-9*18)/2+1, PLAYER_Y=78;
    private final ThermalStationNode node;

    public BoilerMenu(int id,Inventory player){this(id,player,null);}

    BoilerMenu(int id,Inventory player,ThermalStationNode node){
        super(PowerRegistration.FUEL_MENU.get(),id);
        this.node=node;
        addSlot(new Slot(node==null?new SimpleContainer(1):node.inventory,0,WIDTH/2-8,37){
            @Override public boolean mayPlace(ItemStack stack){return ThermalStationNode.fuel(stack)!=null;}
        });
        for(int row=0;row<3;row++)for(int col=0;col<9;col++)
            addSlot(new Slot(player,9+row*9+col,PLAYER_X+col*18,PLAYER_Y+row*18));
        for(int col=0;col<9;col++)addSlot(new Slot(player,col,PLAYER_X+col*18,PLAYER_Y+3*18+4));
    }

    @Override public boolean stillValid(Player player){
        if(node==null)return true;
        try(var interaction=net.sprocketgames.mainframe.runtime.AccessPolicy.interaction(player instanceof net.minecraft.server.level.ServerPlayer viewer ? viewer : null)){
            var pos=node.getBlockPos();
            return player.level()==node.getLevel() && Abilities.menuRange(player,pos)
                    && player.level() instanceof net.minecraft.server.level.ServerLevel world
                    && LoadedWorld.blockEntity(world,pos)==node && node.permitted(player.getUUID());
        }
    }

    @Override public ItemStack quickMoveStack(Player player,int index){
        if(!stillValid(player) || index<0 || index>=slots.size())return ItemStack.EMPTY;
        var slot=slots.get(index);
        var stack=slot.getItem();
        if(stack.isEmpty() || !slot.mayPickup(player))return ItemStack.EMPTY;
        var copy=stack.copy();
        if(index==0){
            if(!moveItemStackTo(stack,1,37,true))return ItemStack.EMPTY;
        }else if(!getSlot(0).mayPlace(stack) || !moveItemStackTo(stack,0,1,false))return ItemStack.EMPTY;
        if(stack.isEmpty())slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player,stack);
        return copy;
    }
}
