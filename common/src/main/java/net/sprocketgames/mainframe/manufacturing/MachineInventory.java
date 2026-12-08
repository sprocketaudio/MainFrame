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
    public record Row(String job,Buffer input,Buffer output,List<Buffer> extraInputs) {
        public Row(String job,Buffer input,Buffer output){this(job,input,output,List.of());}
        public boolean hasSlot(int slot){
            return input.slot()==slot || output.slot()==slot || extraInputs.stream().anyMatch(b->b.slot()==slot);
        }
    }
    private final MachineEntity machine;
    private int machineSlot=-1;

    MachineInventory(MachineEntity machine,ServerPlayer player){
        super(player);
        this.machine=machine;
        attach(new Slot(new SimpleContainer(1),0,0,0){
            @Override public ItemStack getItem(){return machine.stack(machineSlot);}
            @Override public boolean mayPlace(ItemStack stack){
                return machine.acceptsManual(machineSlot,stack);
            }
            @Override public void set(ItemStack stack){
                machine.set(machineSlot,stack);
                setChanged();
            }
            @Override public ItemStack remove(int count){
                var stack=getItem();
                var removed=stack.split(count);
                if(!removed.isEmpty())setChanged();
                return removed;
            }
            @Override public void setChanged(){machine.setChanged();}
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
        if(machine.kind.fabrication()){
            for(int slot=0;slot<machine.size();slot+=machine.slotsPerRow()){
                var job=machine.at(slot);
                if(job!=null && jobs.contains(job.id))
                    rows.add(new Row(job.id,buffer(machine,slot),buffer(machine,slot+3),
                            List.of(buffer(machine,slot+1),buffer(machine,slot+2))));
            }
            return List.copyOf(rows);
        }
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
            if(injector!=null)rows.add(new Row(REAGENT_SLOT,new Buffer(-1,injector.stack().copy()),new Buffer(-1,ItemStack.EMPTY)));
        }
        return List.copyOf(rows);
    }
    private static Buffer buffer(MachineEntity machine,int slot){return new Buffer(slot,machine.stack(slot).copy());}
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
        if(!stillValid(player) || buffer<0 || job.isEmpty() || REAGENT_SLOT.equals(job))return;
        if(machine.furnace)machine.prepareFurnace((ServerLevel)machine.getLevel());
        if(machine.kind.fabrication()){
            if(machine.at(buffer)==null || !machine.at(buffer).id.equals(job))return;
        }else if(visibleSlot(machine,job,buffer&1)!=buffer)return;
        machineSlot=buffer;
        var before=machine.isInput(buffer)?machine.stack(buffer).copy():ItemStack.EMPTY;
        gesture(action,button,targets);
        machine.inputChanged(buffer,before);
    }

    public void interactIntake(InventoryAction action,int button,List<Integer> targets){
        if(!stillValid(player) || button<0 || button>1 || targets.isEmpty())return;
        machineSlot=-1;
        if(machine.kind==MachineKind.SYNTHESISER){
            if(!targets.contains(0))gesture(action,button,targets);
            return;
        }
        if(!machine.supportsBasicComputer())return;
        int first=targets.getFirst();
        if(action==InventoryAction.PICKUP && targets.size()==1 && first==0){
            var carried=getCarried();
            int accepted=machine.intakeItems(carried,button==1?1:carried.getCount());
            if(accepted==0)return;
            carried.shrink(accepted);
            if(carried.isEmpty())setCarried(ItemStack.EMPTY);
        }else if(action==InventoryAction.QUICK_MOVE && targets.size()==1 && first>0 && first<slots.size()){
            var slot=slots.get(first);
            var stack=slot.getItem();
            int accepted=machine.kind.fabrication()?fillConfigured(stack):machine.intakeItems(stack,stack.getCount());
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
    private int fillConfigured(ItemStack source){
        int remaining=source.getCount();
        for(int slot=0;slot<machine.size() && remaining>0;slot++){
            int moved=Math.min(remaining,machine.accepts(slot,source));
            if(moved==0)continue;
            machine.set(slot,source.copyWithCount(machine.stack(slot).getCount()+moved));
            remaining-=moved;
        }
        if(remaining!=source.getCount())machine.setChanged();
        return source.getCount()-remaining;
    }
}
