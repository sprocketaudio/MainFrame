package net.sprocketgames.mainframe.hardware.charge;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleMenuProvider;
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
import net.sprocketgames.mainframe.runtime.LoadedWorld;

public final class ChargingMenu extends AbstractContainerMenu {
    static final int WIDTH=224, HEIGHT=213, PLAYER_Y=130;
    static final int SIZE=4;
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"mainframe");
    public static final java.util.function.Supplier<MenuType<ChargingMenu>> TYPE=MENUS.register("wireless_charging_station",
            ()->new MenuType<>(ChargingMenu::new,net.minecraft.world.flag.FeatureFlags.VANILLA_SET));
    public static void install(IEventBus bus){MENUS.register(bus);}
    private final ChargingStation station;
    private final ContainerData data;

    public static void open(ServerLevel world,BlockPos pos,ServerPlayer player){
        if(!(LoadedWorld.blockEntity(world,pos) instanceof ChargingStation station))return;
        try(var scope=AccessPolicy.interaction(player)){
            if(station.allowed(player))player.openMenu(new SimpleMenuProvider(
                    (id,inventory,who)->new ChargingMenu(id,inventory,station),
                    Component.translatable("block.mainframe.wireless_charging_station")));
        }
    }

    public ChargingMenu(int id,Inventory player){this(id,player,null);}
    ChargingMenu(int id,Inventory player,ChargingStation station){
        super(TYPE.get(),id);
        this.station=station;
        // Split large FE values across vanilla menu data slots.
        data=station==null?new SimpleContainerData(5):new ContainerData(){
            @Override public int getCount(){return 5;}
            @Override public int get(int index){
                return switch(index){
                    case 0 -> station.stored() & 65535;
                    case 1 -> station.stored() >>> 16;
                    case 2 -> station.rate();
                    case 3 -> station.charging();
                    case 4 -> station.wireless()?1:0;
                    default -> 0;
                };
            }
            @Override public void set(int index,int value){}
        };
        addDataSlots(data);
        var inventory=station==null?new SimpleContainer(SIZE):station.inventory();
        for(int i=0;i<SIZE;i++){
            addSlot(new Slot(inventory,i,WIDTH/2-41+i*22,88){
                @Override public int getMaxStackSize(){return 1;}
                @Override public boolean mayPlace(ItemStack stack){
                    return stillValid(player.player) && ChargingStation.accepts(stack);
                }
                @Override public boolean mayPickup(Player who){return stillValid(who);}
            });
        }
        for(int i=0;i<36;i++)addSlot(new Slot(player,(i+9)%36,WIDTH/2-80+i%9*18,PLAYER_Y+i/9*18+(i>=27?4:0)));
    }
    int stored(){return (data.get(0)&65535) | (data.get(1)<<16);}
    int rate(){return data.get(2);}
    int charging(){return data.get(3);}
    boolean wireless(){return data.get(4)!=0;}

    @Override public boolean clickMenuButton(Player player,int button){
        if(button!=0 || station==null || !stillValid(player))return false;
        station.wireless(!station.wireless());
        broadcastChanges();
        return true;
    }
    @Override public boolean stillValid(Player player){
        if(station==null)return true;
        try(var scope=AccessPolicy.interaction((ServerPlayer)player)){return station.allowed(player);}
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
