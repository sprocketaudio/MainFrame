package net.sprocketgames.mainframe.terminal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.*;
import net.sprocketgames.mainframe.watch.Abilities;

public final class PairingMenu extends AbstractContainerMenu {
    static final int WIDTH=218,HEIGHT=198;
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"mainframe");
    public static final java.util.function.Supplier<MenuType<PairingMenu>> TYPE=MENUS.register("communications_array",
            ()->new MenuType<>(PairingMenu::new,net.minecraft.world.flag.FeatureFlags.VANILLA_SET));
    public static void install(IEventBus bus){MENUS.register(bus);}
    private final CpuEntity array;
    private final Player viewer;
    private final DataSlot status=DataSlot.standalone();
    private final DataSlot pulse=DataSlot.standalone();
    private final java.util.UUID identity;
    private static HardwareSurvey.Pos point(BlockPos pos){return new HardwareSurvey.Pos(pos.getX(),pos.getY(),pos.getZ());}
    private static boolean allowed(ServerLevel level,BlockPos pos,Player player){
        return player.isAlive() && !player.isSpectator() && level==player.level() && Abilities.menuRange(player,pos)
                && AccessPolicy.allowed(level,pos,player.getUUID())
                && CpuLifecycle.mayInspectModule(level,point(pos),HardwareSurvey.Category.COMMUNICATIONS,player.getUUID());
    }
    private static CpuEntity host(ServerLevel level,BlockPos pos,Player player){
        return CpuLifecycle.peripheralHost(level,point(pos),HardwareSurvey.Part.COMMUNICATIONS_ARRAY,player.getUUID());
    }
    public static void open(ServerLevel level,BlockPos pos,ServerPlayer player){
        if(!allowed(level,pos,player)){PlayerFeedback.accessDenied(player);return;}
        // Arrays placed before the pairing inventory was introduced have no block entity.
        if(level.getBlockEntity(pos)==null && level.getBlockState(pos).getBlock() instanceof CpuControlBlock block)
            level.setBlockEntity(block.newBlockEntity(pos,level.getBlockState(pos)));
        if(!(LoadedWorld.blockEntity(level,pos) instanceof CpuEntity array))return;
        if(array.ownerId()!=null && !AccessPolicy.canUse(array.ownerId(),player.getUUID())){PlayerFeedback.accessDenied(player);return;}
        var cpu=host(level,pos,player);
        var name=cpu==null?"":ConfigurationFloppy.computerName(cpu);
        player.openMenu(new SimpleMenuProvider((id,inventory,who)->new PairingMenu(id,inventory,array,cpu),Component.literal(name)));
    }
    public PairingMenu(int id,Inventory player){this(id,player,null,null);}
    private PairingMenu(int id,Inventory player,CpuEntity array,CpuEntity cpu){
        super(TYPE.get(),id);
        this.array=array;viewer=player.player;
        identity=cpu==null?null:cpu.computerId();
        var slots=array==null?new SimpleContainer(2):array.pairing();
        for(int i=0;i<2;i++){
            int index=i;
            addSlot(new Slot(slots,i,55+92*i,55){
                @Override public boolean mayPlace(ItemStack stack){return index==0 && WirelessPairing.device(stack) && stillValid(viewer);}
                @Override public boolean mayPickup(Player player){return stillValid(player);}
                @Override public int getMaxStackSize(){return 1;}
            });
        }
        for(int i=0;i<36;i++)addSlot(new Slot(player,(i+9)%36,29+i%9*18,108+i/9*18+(i>=27?4:0)));
        addDataSlot(status);addDataSlot(pulse);
    }
    @Override public boolean stillValid(Player player){
        if(array==null)return true;
        if(player!=viewer || array.isRemoved() || !(array.getLevel() instanceof ServerLevel level))return false;
        var pos=array.getBlockPos();
        try(var scope=AccessPolicy.interaction((ServerPlayer)player)){
            return LoadedWorld.blockEntity(level,pos)==array && allowed(level,pos,player)
                    && (array.ownerId()==null || AccessPolicy.canUse(array.ownerId(),player.getUUID()));
        }
    }
    @Override public void broadcastChanges(){
        if(array!=null && stillValid(viewer))try(var scope=AccessPolicy.interaction((ServerPlayer)viewer)){
            var cpu=host((ServerLevel)array.getLevel(),array.getBlockPos(),viewer);
            var slots=array.pairing();
            if(cpu==null)status.set(1);
            else if(!cpu.computerId().equals(identity)){
                viewer.closeContainer();
                return;
            }else if(cpu.formation()==null || !PowerSystem.displayStatus(cpu).online()
                    || !PowerSystem.canRun((ServerLevel)array.getLevel(),cpu.getBlockPos()))status.set(2);
            else if(!slots.getItem(1).isEmpty())status.set(slots.getItem(0).isEmpty()?3:4);
            else if(WirelessPairing.device(slots.getItem(0))){
                var device=slots.getItem(0);
                WirelessPairing.pair(device,cpu);
                slots.removeItemNoUpdate(0);
                slots.setItem(1,device);
                status.set(3);pulse.set(pulse.get()+1);
            }else status.set(0);
        }
        super.broadcastChanges();
    }
    int pulse(){return pulse.get();}
    int status(){return status.get();}
    @Override public ItemStack quickMoveStack(Player player,int index){
        if(!stillValid(player) || index<0 || index>=slots.size())return ItemStack.EMPTY;
        var slot=slots.get(index);
        var stack=slot.getItem();
        if(stack.isEmpty() || !slot.mayPickup(player))return ItemStack.EMPTY;
        var copy=stack.copy();
        if(index<2){
            if(!moveItemStackTo(stack,2,slots.size(),true))return ItemStack.EMPTY;
        }else{
            var input=slots.get(0);
            if(input.hasItem() || !input.mayPlace(stack))return ItemStack.EMPTY;
            input.set(stack.split(1));
        }
        if(stack.isEmpty())slot.set(ItemStack.EMPTY);else slot.setChanged();
        slot.onTake(player,stack);
        return copy;
    }
}
