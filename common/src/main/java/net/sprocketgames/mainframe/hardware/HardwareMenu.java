package net.sprocketgames.mainframe.hardware;

import net.sprocketgames.mainframe.watch.Abilities;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

public final class HardwareMenu extends AbstractContainerMenu {
    static final int SIZE=AdvancedComputer.SOCKETS.length;
    static final int WIDTH=236, HEIGHT=220, PLAYER_Y=137;
    static final int[] X={94,143,164,30,44,65,185};
    static final int[] Y={66,91,91,88,39,39,52};
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"mainframe");
    public static final java.util.function.Supplier<MenuType<HardwareMenu>> TYPE=MENUS.register("hardware_access",
            ()->new MenuType<>(HardwareMenu::new,net.minecraft.world.flag.FeatureFlags.VANILLA_SET));
    static void install(IEventBus bus){MENUS.register(bus);}
    private final AdvancedComputer board;
    public HardwareMenu(int id,Inventory player){this(id,player,null);}
    private HardwareMenu(int id,Inventory player,AdvancedComputer board){
        super(TYPE.get(),id);
        this.board=board;
        var inventory=board==null?new SimpleContainer(SIZE):board.slots;
        for(int i=0;i<SIZE;i++){
            int socket=i;
            addSlot(new Slot(inventory,i,X[i],Y[i]){
                @Override public int getMaxStackSize(){return 1;}
                @Override public boolean mayPlace(ItemStack stack){
                    return board==null?AdvancedComputer.matches(socket,stack):
                            stillValid(player.player) && board.accepts(socket,stack,player.player.getUUID());
                }
                @Override public boolean mayPickup(Player who){
                    return board==null || stillValid(who) && board.removable(socket,who.getUUID());
                }
            });
        }
        for(int i=0;i<36;i++)addSlot(new Slot(player,(i+9)%36,38+i%9*18,PLAYER_Y+i/9*18+(i>=27?4:0)));
    }
    private static boolean allowed(Player player,CpuEntity cpu){
        var pos=cpu.getBlockPos();
        return player.level()==cpu.getLevel() && Abilities.menuRange(player,pos)
                && player.level() instanceof ServerLevel world && LoadedWorld.blockEntity(world,pos)==cpu
                && cpu.advanced()!=null && AccessPolicy.canUse(cpu.ownerId(),player.getUUID())
                && AccessPolicy.allowed(world,pos,player.getUUID());
    }
    public static void open(ServerPlayer player,CpuEntity cpu){
        if(!allowed(player,cpu))return;
        player.openMenu(new SimpleMenuProvider((id,inventory,who)->new HardwareMenu(id,inventory,cpu.advanced()),
                Component.translatable("mainframe.advanced.access")));
    }
    @Override public boolean stillValid(Player player){
        if(board==null)return true;
        try(var scope=AccessPolicy.interaction((ServerPlayer)player)){return allowed(player,board.cpu);}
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
