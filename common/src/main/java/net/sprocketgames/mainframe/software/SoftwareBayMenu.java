package net.sprocketgames.mainframe.software;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

public final class SoftwareBayMenu extends AbstractContainerMenu {
    final int width,right,height,mainHeight,pitch,playerY,playerX;
    final boolean compact;
    private static final int SIZE=SoftwareBay.SIZE;
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"mainframe");
    public static final java.util.function.Supplier<MenuType<SoftwareBayMenu>> TYPE=MENUS.register("software_expansion_bay",
            ()->new MenuType<>(SoftwareBayMenu::new,net.minecraft.world.flag.FeatureFlags.VANILLA_SET));
    static void install(IEventBus bus){MENUS.register(bus);}
    final SoftwareBay bay;
    Software.View view;
    String selected="",dock="",notice="";
    int ticks,until;
    void update(Software.View next){
        view=next;
        if(!next.preferredDock().isEmpty())dock=next.preferredDock();
        if(!next.message().isEmpty()){notice=next.message();until=ticks+45;}
        if(!next.connected())until=0;
    }
    public SoftwareBayMenu(int id,Inventory player){this(id,player,null);}
    SoftwareBayMenu(int id,Inventory player,SoftwareBay bay){
        super(TYPE.get(),id);
        this.bay=bay;
        width=bay==null?SoftwareBayPanel.preferredWidth():388;
        compact=bay==null && SoftwareBayPanel.compact();
        right=compact?width-168:width==388?184:172;
        pitch=compact?19:18;
        mainHeight=compact?236:222;
        height=compact?mainHeight:mainHeight+94;
        playerX=compact?right:(width-162)/2;
        playerY=compact?117:mainHeight+17;
        var inventory=bay==null?new SimpleContainer(SIZE):bay.inventory();
        for(int i=0;i<SIZE;i++){
            int index=i;
            addSlot(new Slot(inventory,i,7,23+i*pitch){
                @Override public int getMaxStackSize(){return 1;}
                @Override public boolean mayPlace(ItemStack stack){
                    if(!stillValid(player.player))return false;
                    return stack.is(Software.DUMMY.get()) || Software.MODULE_ORDER.get(index).equals(Software.moduleId(stack));
                }
                @Override public boolean mayPickup(Player who){return stillValid(who);}
            });
        }
        for(int i=0;i<36;i++)addSlot(new Slot(player,(i+9)%36,playerX+1+i%9*18,playerY+i/9*18+(i>=27?4:0)));
    }
    @Override public boolean stillValid(Player player){
        if(bay==null)return true;
        try(var scope=AccessPolicy.interaction((ServerPlayer)player)){return bay.allowed(player);}
    }
    @Override public ItemStack quickMoveStack(Player player,int index){
        if(!stillValid(player) || index<0 || index>=slots.size())return ItemStack.EMPTY;
        var slot=slots.get(index);
        var stack=slot.getItem();
        if(stack.isEmpty() || !slot.mayPickup(player))return ItemStack.EMPTY;
        var copy=stack.copy();
        if(index<SIZE){
            if(!moveItemStackTo(stack,SIZE,slots.size(),true))return ItemStack.EMPTY;
        }else{
            int target=0;
            while(target<SIZE && (slots.get(target).hasItem() || !slots.get(target).mayPlace(stack)))target++;
            if(target==SIZE)return ItemStack.EMPTY;
            slots.get(target).set(stack.split(1));
        }
        if(stack.isEmpty())slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player,stack);
        return copy;
    }
}
