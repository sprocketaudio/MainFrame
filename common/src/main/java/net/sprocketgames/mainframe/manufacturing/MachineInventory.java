package net.sprocketgames.mainframe.manufacturing;

import net.sprocketgames.mainframe.watch.Abilities;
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
    public static final String COLLECTION_SLOT=":collect/";
    public static final String SUPPLY_SLOT=":supply";
    public static final String EMPTY_LANE=":lane";
    private static final int REAGENT_BUFFER=0;
    public record Buffer(int slot,ItemStack stack) {}
    public record Row(String job,Buffer input,Buffer output,List<Buffer> extraInputs) {
        public Row(String job,Buffer input,Buffer output){this(job,input,output,List.of());}
        public boolean hasSlot(int slot){
            return input.slot()==slot || output.slot()==slot || extraInputs.stream().anyMatch(b->b.slot()==slot);
        }
    }
    private final MachineEntity machine;
    private int machineSlot=-1;
    private MaterialSynthesis.ModuleSlot moduleSlot;

    MachineInventory(MachineEntity machine,ServerPlayer player){
        super(player);
        this.machine=machine;
        attach(new Slot(new SimpleContainer(1),0,0,0){
            @Override public ItemStack getItem(){return moduleSlot==null?machine.stack(machineSlot):moduleSlot.module().inventory.getItem(moduleSlot.slot());}
            @Override public boolean mayPlace(ItemStack stack){
                if(machine.settings.collectionPending)return false;
                if(moduleSlot!=null)return moduleSlot.module().accepts(moduleSlot.slot(),stack);
                return machine.acceptsManual(machineSlot,stack);
            }
            @Override public int getMaxStackSize(ItemStack stack){
                return moduleSlot!=null && moduleSlot.id().equals(":calibration")?1:super.getMaxStackSize(stack);
            }
            @Override public void set(ItemStack stack){
                if(moduleSlot==null)machine.set(machineSlot,stack);
                else moduleSlot.module().inventory.setItem(moduleSlot.slot(),stack);
                setChanged();
            }
            @Override public ItemStack remove(int count){
                var stack=getItem();
                var removed=stack.split(count);
                if(!removed.isEmpty())setChanged();
                return removed;
            }
            @Override public void setChanged(){if(moduleSlot==null)machine.setChanged();else moduleSlot.module().setChanged();}
        });
        if(machine.hasSupply())for(int i=0;i<MachineEntity.SUPPLY_SLOTS;i++){
            final int buffer=MachineEntity.SUPPLY_BASE+i;
            addSlot(new Slot(new SimpleContainer(1),0,0,0){
                @Override public ItemStack getItem(){return machine.stack(buffer);}
                @Override public boolean mayPlace(ItemStack stack){return machine.acceptsSupply(stack);}
                @Override public void set(ItemStack stack){
                    machine.set(buffer,stack);
                    if(!stack.isEmpty())machine.ensureSupplyRow(stack);
                    machine.setChanged();
                }
                @Override public ItemStack remove(int count){
                    var stored=getItem();var removed=stored.split(count);set(stored);return removed;
                }
                @Override public void setChanged(){machine.setChanged();}
            });
        }
    }

    public void transfer(SupplyTransfer.Request request){
        if(!stillValid(player) || !getCarried().isEmpty() || !player.inventoryMenu.getCarried().isEmpty()
                || !machine.hasSupply() || machine.settings.collectionPending || !machine.type().equals(request.machine())
                || !(machine.getLevel() instanceof ServerLevel world) || !world.hasChunkAt(machine.getBlockPos())
                || world.getBlockEntity(machine.getBlockPos())!=machine)return;
        var actor=player.getUUID();
        var catalogue=ProductionCatalogue.previews(world,actor);
        ProductionCatalogue.Row row;
        List<String> variants;
        if(!machine.furnace && !machine.kind.fabrication())return;
        {
            var rows=catalogue.stream()
                    .filter(r->r.machine().equals(machine.type()) && r.stage().equals(request.stage())
                            && !r.output().isEmpty() && r.output().equals(request.output()) && r.recipeId().equals(request.recipe())
                            && (!machine.furnace || request.inputs().contains(r.input()))).toList();
            if(rows.isEmpty())return;
            row=rows.getFirst();
            variants=rows.stream().filter(r->r.inputs()==row.inputs() && r.outputs()==row.outputs()
                    && r.yield().equals(row.yield()) && r.reagents()==row.reagents() && r.reagent().equals(row.reagent()) && r.work()==row.work())
                    .map(ProductionCatalogue.Row::input).toList();
        }
        var assembly=machine.furnace?RecoveryRecipes.assembly(machine,actor):null;
        var injector=assembly==null?null:assembly.injector();
        var result=SupplyTransfer.plan(catalogue,row,variants,assembly==null?"":assembly.mode(),machine.supply,
                injector==null?null:injector.stack(),player,request.maximum());
        if(!result.ok())return;
        for(int i=0;i<result.supply().size();i++){
            var next=result.supply().get(i);
            if(next.getCount()!=machine.supply.get(i).getCount() && !machine.acceptsSupply(next))return;
        }
        if(row.reagents()>0 && (injector==null || !injector.accepts(0,result.reagent())
                || result.reagent().getCount()>injector.inventory.getMaxStackSize(result.reagent())))return;
        if(machine.kind.fabrication() && !machine.preferTransfer(world,row.recipeId(),result.batches()))return;
        // The station handler runs synchronously on the server thread. Nothing above writes a slot.
        var inventory=player.getInventory();
        for(int i=0;i<36;i++)if(inventory.getItem(i).getCount()!=result.inventory().get(i).getCount())
            inventory.setItem(i,result.inventory().get(i));
        for(int i=0;i<result.supply().size();i++)if(machine.supply.get(i).getCount()!=result.supply().get(i).getCount())
            machine.set(MachineEntity.SUPPLY_BASE+i,result.supply().get(i));
        if(row.reagents()>0 && result.reagent().getCount()!=injector.stack().getCount())
            injector.inventory.setItem(0,result.reagent());
        machine.setChanged();
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    public UUID machineId(){return machine.deviceId();}

    // The physical screen keeps the vanilla inventory menu open. JEI and machine
    // slot gestures must read and write the same cursor throughout the session.
    @Override public ItemStack getCarried(){return player.inventoryMenu.getCarried();}
    @Override public void setCarried(ItemStack stack){player.inventoryMenu.setCarried(stack);}

    public List<net.sprocketgames.mainframe.terminal.StationPacket.Work> work(){
        if(machine.synthesiser!=null)return machine.synthesiser.workRows();
        var rows=new ArrayList<net.sprocketgames.mainframe.terminal.StationPacket.Work>();
        for(var job:machine.settings.jobs){
            if(job==null || job.primary!=null)continue;
            var reading=job;
            if(machine.furnace){
                for(var buffer:machine.settings.jobs)
                    if(buffer!=null && buffer.primary==job && buffer.lastWork>reading.lastWork)reading=buffer;
            }
            long completed=machine.kind.fabrication() && machine.orders.request(job)!=null
                    ?machine.orders.produced(job.orderJob):job.produced;
            rows.add(new net.sprocketgames.mainframe.terminal.StationPacket.Work(job.rowKey(),reading.progress,
                    reading.displayedGoal,completed,"Working".equals(machine.state(reading))));
            if(rows.size()==16)break;
        }
        return List.copyOf(rows);
    }
    @Override public boolean stillValid(Player viewer){
        return !machine.isRemoved() && viewer==player && viewer.isAlive() && !viewer.isSpectator() && viewer.containerMenu==viewer.inventoryMenu &&
                viewer.level()==machine.getLevel() && Abilities.menuRange(viewer,machine.getBlockPos()) &&
                machine.allowed(viewer.getUUID());
    }

    static List<Row> contents(MachineEntity machine,List<String> jobs,UUID actor){
        if(machine.settings.collectionPending){
            return machine.collectionSlots.stream().map(slot->new Row(COLLECTION_SLOT+slot,
                    new Buffer(-1,ItemStack.EMPTY),buffer(machine,slot))).toList();
        }
        if(machine.synthesiser!=null){
            machine.synthesiser.importReleasedJobs();
            var rows=new ArrayList<Row>();
            if(machine.hasSupply())for(int i=0;i<MachineEntity.SUPPLY_SLOTS;i++)
                rows.add(new Row(SUPPLY_SLOT+i,buffer(machine,MachineEntity.SUPPLY_BASE+i),new Buffer(-1,ItemStack.EMPTY)));
            for(var slot:machine.synthesiser.slots((ServerLevel)machine.getLevel(),actor)){
                rows.add(new Row(slot.id(),new Buffer(slot.index(),slot.module().inventory.getItem(slot.slot()).copy()),
                        new Buffer(-1,ItemStack.EMPTY)));
            }
            for(String id:jobs)rows.add(new Row(id,new Buffer(-1,ItemStack.EMPTY),buffer(machine,machine.synthesiser.outputSlot(id))));
            return rows;
        }
        if(machine.furnace)machine.prepareFurnace((ServerLevel)machine.getLevel());
        var rows=new ArrayList<Row>(jobs.size());
        if(machine.hasSupply())for(int i=0;i<MachineEntity.SUPPLY_SLOTS;i++)
            rows.add(new Row(SUPPLY_SLOT+i,buffer(machine,MachineEntity.SUPPLY_BASE+i),new Buffer(-1,ItemStack.EMPTY)));
        if(machine.kind.fabrication()){
            for(int slot=0;slot<machine.size();slot+=machine.slotsPerRow()){
                var job=machine.at(slot);
                if(job!=null && jobs.contains(job.rowKey()))
                    rows.add(new Row(job.rowKey(),buffer(machine,slot),buffer(machine,slot+3),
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
            var injector=reagentSlot(machine,actor);
            if(injector!=null)rows.add(new Row(REAGENT_SLOT,new Buffer(injector.index(),injector.module().stack().copy()),
                    new Buffer(-1,ItemStack.EMPTY)));
        }
        return List.copyOf(rows);
    }
    private static Buffer buffer(MachineEntity machine,int slot){return new Buffer(slot,machine.stack(slot).copy());}
    private static MaterialSynthesis.ModuleSlot reagentSlot(MachineEntity machine,UUID actor){
        if(!machine.furnace)return null;
        var injector=RecoveryRecipes.assembly(machine,actor).injector();
        return injector==null?null:new MaterialSynthesis.ModuleSlot(REAGENT_SLOT,REAGENT_BUFFER,injector,0);
    }

    private void interactAttachment(MaterialSynthesis.ModuleSlot slot,InventoryAction action,int button,List<Integer> targets){
        moduleSlot=slot;
        try{gesture(action,button,targets);}finally{moduleSlot=null;}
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
        if(machine.settings.collectionPending){
            if(!job.equals(COLLECTION_SLOT+buffer) || !machine.collectionSlots.contains(buffer)
                    || machine.stack(buffer).isEmpty() || !getCarried().isEmpty()
                    || targets.isEmpty() || targets.getFirst()!=0 || targets.stream().anyMatch(i->i<0 || i>36))return;
            machineSlot=buffer;
            try{gesture(action,button,targets);}finally{machineSlot=-1;}
            if(machine.collectionSlots.stream().allMatch(slot->machine.stack(slot).isEmpty())){
                machine.finishCollection();
                machine.setChanged();
            }
            return;
        }
        if(job.equals(SUPPLY_SLOT)){
            if(!machine.hasSupply() || targets.stream().anyMatch(i->i==0 || i>=slots.size()))return;
            if(action==InventoryAction.QUICK_MOVE && targets.stream().anyMatch(i->i<37))return;
            gesture(action,button,targets);
            return;
        }
        if(REAGENT_SLOT.equals(job)){
            var slot=reagentSlot(machine,player.getUUID());
            if(slot!=null && slot.index()==buffer)interactAttachment(slot,action,button,targets);
            return;
        }
        if(machine.synthesiser!=null && job.startsWith(":")){
            var slot=machine.synthesiser.slots((ServerLevel)machine.getLevel(),player.getUUID()).stream()
                    .filter(candidate->candidate.id().equals(job) && candidate.index()==buffer).findFirst().orElse(null);
            if(slot!=null)interactAttachment(slot,action,button,targets);
            return;
        }
        if(machine.furnace)machine.prepareFurnace((ServerLevel)machine.getLevel());
        if(machine.kind.fabrication()){
            if(machine.at(buffer)==null || !machine.at(buffer).rowKey().equals(job))return;
        }else if(machine.synthesiser!=null){
            if(machine.synthesiser.outputSlot(job)!=buffer)return;
        }else if(visibleSlot(machine,job,buffer&1)!=buffer)return;
        machineSlot=buffer;
        var before=machine.isInput(buffer)?machine.stack(buffer).copy():ItemStack.EMPTY;
        gesture(action,button,targets);
        machine.inputChanged(buffer,before);
    }

    /** Bind a vacant lane using a carried stack or a direct drag from the player's inventory. */
    public void startLane(int cell,int button,InventoryAction action,List<Integer> targets){
        if(machine.settings.collectionPending || !stillValid(player) || button<0 || button>1 || cell<0 || cell>=12 || !machine.kind.hasInputs())return;
        Slot source=null;
        if(action==InventoryAction.DRAG && targets.size()==2 && targets.getFirst()>0 &&
                targets.getFirst()<=36 && targets.getLast()==0 && getCarried().isEmpty()){
            source=slots.get(targets.getFirst());
        }else if(action!=InventoryAction.PICKUP || targets.size()!=1 || targets.getFirst()!=0)return;
        int index=cell/3,column=cell%3;
        var jobs=machine.settings.jobs;
        var stack=source==null?getCarried():source.getItem();
        if(stack.isEmpty() || index<jobs.size() && jobs.get(index)!=null || !machine.hasLane())return;
        var world=(ServerLevel)machine.getLevel();
        var actor=player.getUUID();
        if(net.sprocketgames.mainframe.hardware.MaterialCatalogue.concealed(world,actor,MachineEntity.item(stack)))return;
        MachineEntity.Job job;
        if(machine.furnace){
            if(column!=0)return;
            String output=machine.unconfiguredFurnaceOutput(world,stack,actor);
            if(output==null)return;
            job=new MachineEntity.Job(output);
            job.smeltingOutput=output;
        }else{
            if(!FabricationRecipes.acceptsIngredient(world,machine.type(),stack))return;
            job=new MachineEntity.Job(MachineEntity.MANUAL_INPUT);
            job.manualRow=UUID.randomUUID();
        }
        job.operator=actor;
        job.automaticRecipe=true;
        job.ingredient(column,stack.split(button==1?1:stack.getCount()));
        if(source!=null){
            if(stack.isEmpty())source.set(ItemStack.EMPTY);
            else source.setChanged();
            player.inventoryMenu.broadcastChanges();
        }else if(stack.isEmpty())setCarried(ItemStack.EMPTY);
        machine.installLane(index,job);
        machine.setChanged();
    }

    public void dropCarried(int button){
        if(!stillValid(player) || getCarried().isEmpty() || button<0 || button>1)return;
        // Vanilla handles both the world drop and the cursor stack, including right-click splitting.
        NativeMachine.clickInventory(this,-999,button,false,player);
        player.inventoryMenu.broadcastChanges();
    }

    public void interactIntake(InventoryAction action,int button,List<Integer> targets){
        if(!stillValid(player) || button<0 || button>1 || targets.isEmpty())return;
        if(targets.stream().anyMatch(i->i<0 || i>36))return;
        if(machine.settings.collectionPending){
            if(!targets.contains(0) && action!=InventoryAction.QUICK_MOVE)gesture(action,button,targets);
            return;
        }
        if(machine.synthesiser!=null){
            if(targets.contains(0))return;
            if(action==InventoryAction.QUICK_MOVE && targets.size()==1 && targets.getFirst()>0 && targets.getFirst()<slots.size()){
                if(machine.biological()){
                    var source=slots.get(targets.getFirst());
                    int taken=machine.intakeItems(source.getItem(),source.getItem().getCount());
                    if(taken>0){source.remove(taken);source.setChanged();}
                    return;
                }
                for(var slot:machine.synthesiser.slots((ServerLevel)machine.getLevel(),player.getUUID()))
                    interact(slot.id(),slot.index(),action,button,targets);
            }else gesture(action,button,targets);
            return;
        }
        machineSlot=-1;
        if(!machine.kind.hasInputs())return;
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
            var reagent=reagentSlot(machine,player.getUUID());
            if(reagent!=null && reagent.module().accepts(reagent.slot(),stack)){
                interactAttachment(reagent,action,button,targets);
                return;
            }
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
