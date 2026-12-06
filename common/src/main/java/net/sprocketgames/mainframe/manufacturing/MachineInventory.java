package net.sprocketgames.mainframe.manufacturing;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.sprocketgames.mainframe.terminal.StationPacket.InventoryAction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Uses vanilla slot transactions within the physical machine's station session. */
public final class MachineInventory extends FlyoverMenu {
    public static final String REAGENT_SLOT=":reagent";
    public record Buffer(int slot,ItemStack stack) {}
    public record Row(String job,Buffer input,Buffer output) {}
    private final MachineEntity machine;
    private int machineSlot=-1;
    private InjectorEntity injector;

    MachineInventory(MachineEntity machine,ServerPlayer player){
        super(player);
        this.machine=machine;
        attach(new Slot(new SimpleContainer(1),0,0,0){
            @Override public ItemStack getItem(){return injector==null?machine.stack(machineSlot):injector.stack();}
            @Override public boolean mayPlace(ItemStack stack){
                return injector==null?machine.acceptsManual(machineSlot,stack):injector.inventory.canPlaceItem(0,stack);
            }
            @Override public void set(ItemStack stack){
                if(injector==null)machine.set(machineSlot,stack);
                else injector.inventory.setItem(0,stack);
                setChanged();
            }
            @Override public ItemStack remove(int count){
                var stack=getItem();
                var removed=stack.split(count);
                if(!removed.isEmpty())setChanged();
                return removed;
            }
            @Override public void setChanged(){if(injector==null)machine.setChanged();else injector.setChanged();}
        });
    }

    public UUID machineId(){return machine.deviceId();}
    @Override public boolean stillValid(Player viewer){
        return !machine.isRemoved() && viewer==player && viewer.isAlive() && !viewer.isSpectator() && viewer.containerMenu==viewer.inventoryMenu &&
                viewer.level()==machine.getLevel() && viewer.distanceToSqr(machine.getBlockPos().getCenter())<=64 &&
                machine.allowed(viewer.getUUID());
    }

    static List<Row> contents(MachineEntity machine,List<String> jobs,UUID actor){
        if(machine.furnace)machine.prepareFurnace((ServerLevel)machine.getLevel());
        var rows=new ArrayList<Row>(jobs.size());
        var buffers=new java.util.HashMap<String,int[]>();
        for(int i=0;i<machine.size();i++){
            var job=machine.at(i);
            int kind=i&1;
            if(job==null || !machine.furnace && kind==0)continue;
            var pair=buffers.computeIfAbsent(job.selection(),ignored->new int[]{-1,-1});
            if(machine.stack(pair[kind]).isEmpty() && (job.primary==null || !machine.stack(i).isEmpty()))pair[kind]=i;
        }
        for(String job:jobs){
            var pair=buffers.get(job);
            int in=pair==null?-1:pair[0],out=pair==null?-1:pair[1];
            rows.add(new Row(job,new Buffer(in,machine.stack(in).copy()),new Buffer(out,machine.stack(out).copy())));
        }
        if(machine.furnace){
            var injector=RecoveryRecipes.assembly(machine,actor).injector();
            if(injector!=null)rows.add(new Row(REAGENT_SLOT,new Buffer(0,injector.stack().copy()),new Buffer(-1,ItemStack.EMPTY)));
        }
        return List.copyOf(rows);
    }
    private static int visibleSlot(MachineEntity machine,String key,int kind){
        if(!machine.furnace && kind==0)return -1;
        int primary=-1;
        for(int i=kind;i<machine.size();i+=2){
            var job=machine.at(i);
            if(job==null || !job.selection().equals(key))continue;
            if(!machine.stack(i).isEmpty())return i;
            if(job.primary==null)primary=i;
        }
        return primary;
    }

    public void interact(String job,int buffer,InventoryAction action,int button,List<Integer> targets){
        if(!stillValid(player) || buffer<0 || job.isEmpty())return;
        if(REAGENT_SLOT.equals(job)){
            if(!machine.furnace || buffer!=0)return;
            injector=RecoveryRecipes.assembly(machine,player.getUUID()).injector();
            if(injector!=null)try { gesture(action,button,targets); } finally { injector=null; }
            return;
        }
        if(machine.furnace)machine.prepareFurnace((ServerLevel)machine.getLevel());
        if(visibleSlot(machine,job,buffer&1)!=buffer)return;
        machineSlot=buffer;
        gesture(action,button,targets);
    }

    public void interactIntake(InventoryAction action,int button,List<Integer> targets){
        if(!stillValid(player) || !machine.furnace() || button<0 || button>1 || targets.isEmpty())return;
        machineSlot=-1;
        int first=targets.getFirst();
        if(action==InventoryAction.QUICK_MOVE && targets.size()==1 && first>0 && first<slots.size()){
            var attached=RecoveryRecipes.assembly(machine,player.getUUID()).injector();
            if(attached!=null && attached.inventory.canPlaceItem(0,slots.get(first).getItem())){
                interact(REAGENT_SLOT,0,action,button,targets);
                return;
            }
        }
        if(action==InventoryAction.PICKUP && targets.size()==1 && first==0){
            var carried=getCarried();
            int accepted=machine.intakeItems(carried,button==1?1:carried.getCount());
            if(accepted==0)return;
            carried.shrink(accepted);
            if(carried.isEmpty())setCarried(ItemStack.EMPTY);
        }else if(action==InventoryAction.QUICK_MOVE && targets.size()==1 && first>0 && first<slots.size()){
            var slot=slots.get(first);
            var stack=slot.getItem();
            int accepted=machine.intakeItems(stack,stack.getCount());
            if(accepted==0)return;
            stack.shrink(accepted);
            if(stack.isEmpty())slot.set(ItemStack.EMPTY);
            else slot.setChanged();
        }else{
            if(targets.contains(0))return;
            gesture(action,button,targets);
            return;
        }
        player.inventoryMenu.broadcastChanges();
    }
}
