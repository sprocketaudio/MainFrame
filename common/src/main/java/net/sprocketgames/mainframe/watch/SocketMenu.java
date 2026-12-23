package net.sprocketgames.mainframe.watch;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public abstract class SocketMenu extends AbstractContainerMenu {
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"mainframe");
    public static final Supplier<MenuType<AugmentMenu>> TYPE=MENUS.register("watch_sockets",
            ()->new MenuType<>(AugmentMenu::new,net.minecraft.world.flag.FeatureFlags.VANILLA_SET));
    static void install(IEventBus bus){MENUS.register(bus);}
    static final int WIDTH=244,HEIGHT=216,PLAYER_Y=132;
    final int locked;
    private final ItemStack watch;
    SocketMenu(int id,Inventory inv,int selected){
        super(TYPE.get(),id);
        locked=selected;
        watch=inv.player.getMainHandItem();
        var sockets=new SimpleContainer(3){
            boolean loading=true;
            @Override public void setChanged(){
                super.setChanged();
                if(loading || !(inv.player instanceof ServerPlayer) || !SocketMenu.this.stillValid(inv.player))return;
                watch.set(Augments.CONTENTS.get(),ItemContainerContents.fromItems(List.of(getItem(0),getItem(1),getItem(2))));
                inv.setChanged();
            }
        };
        for(int i=0;i<3;i++){
            int slot=i;
            sockets.setItem(i,Augments.stack(watch,i).copy());
            addSlot(new Slot(sockets,i,88,32+28*i){
                @Override public int getMaxStackSize(){return 1;}
                @Override public boolean mayPlace(ItemStack stack){
                    var ability=Augments.ability(stack);
                    if(ability==null || !stillValid(inv.player))return false;
                    for(int j=0;j<3;j++)if(j!=slot && Augments.ability(sockets.getItem(j))==ability)return false;
                    return true;
                }
                @Override public boolean mayPickup(Player player){return stillValid(player);}
            });
        }
        sockets.loading=false;
        for(int i=0;i<36;i++){
            int inventoryIndex=(i+9)%36;
            addSlot(new Slot(inv,inventoryIndex,(WIDTH-162)/2+1+i%9*18,PLAYER_Y+i/9*18+(i>=27?4:0)){
                @Override public boolean mayPickup(Player player){return inventoryIndex!=locked;}
                @Override public boolean mayPlace(ItemStack stack){return inventoryIndex!=locked;}
            });
        }
    }
    @Override public boolean stillValid(Player player){
        return !(player instanceof ServerPlayer) || player.isAlive() && !player.isSpectator()
                && player.getMainHandItem()==watch && Watches.isWatch(watch) && watch.getCount()==1;
    }
    @Override public ItemStack quickMoveStack(Player player,int index){
        if(!stillValid(player) || index<0 || index>=slots.size())return ItemStack.EMPTY;
        var slot=getSlot(index);
        var stack=slot.getItem();
        if(stack.isEmpty() || !slot.mayPickup(player))return ItemStack.EMPTY;
        var copy=stack.copy();
        if(index<3){
            if(!moveItemStackTo(stack,3,slots.size(),true))return ItemStack.EMPTY;
        }else if(!moveItemStackTo(stack,0,3,false))return ItemStack.EMPTY;
        if(stack.isEmpty())slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player,stack);
        return copy;
    }
}
