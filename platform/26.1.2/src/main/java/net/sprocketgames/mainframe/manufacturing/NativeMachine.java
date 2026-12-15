package net.sprocketgames.mainframe.manufacturing;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.sprocketgames.mainframe.platform.Mainframe;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.*;

public final class NativeMachine extends MachineEntity {
    public NativeMachine(BlockPos p,BlockState state){super(Mainframe.MACHINES.get(),p,state);}
    public static void install(IEventBus bus){
        ProductionCatalogue.install(bus);
        bus.addListener(NativeMachine::capabilities);
        NeoForge.EVENT_BUS.addListener(MachineEntity::dropped);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->ManufacturingService.clearRecipes());
    }
    static net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<ProductionCatalogue.Page> productionCatalogueType(){
        return new net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("mainframe","production_catalogue"));
    }
    static net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<MaterialRouteSync.Page> materialRouteType(){
        return new net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("mainframe","material_routes"));
    }
    @Override public void onLoad(){
        super.onLoad();
        if(level instanceof ServerLevel w && (getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)))
            w.scheduleTick(worldPosition,getBlockState().getBlock(),1);
    }
    static net.minecraft.tags.TagKey<net.minecraft.world.item.Item> fabricationTag(String id){
        return net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,net.minecraft.resources.Identifier.parse(id));
    }
    static ItemStack itemStack(String name){
        var id=Identifier.tryParse(name);
        return id==null?ItemStack.EMPTY:BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }
    static boolean matches(ServerLevel w,SmeltingRecipe r,ItemStack s){
        return !s.isEmpty() && r.matches(new SingleRecipeInput(s),w);
    }
    static ItemStack result(ServerLevel w,SmeltingRecipe r,ItemStack s){return r.assemble(new SingleRecipeInput(s));}
    static int steps(SmeltingRecipe r){return Math.max(1,r.cookingTime());}
    static void clickInventory(FlyoverMenu menu,int slot,int button,boolean shift,ServerPlayer player){
        menu.clicked(slot,button,shift?net.minecraft.world.inventory.ContainerInput.QUICK_MOVE:net.minecraft.world.inventory.ContainerInput.PICKUP,player);
    }
    static void dragInventory(FlyoverMenu menu,List<Integer> slots,int button,ServerPlayer player){
        var drag=net.minecraft.world.inventory.ContainerInput.QUICK_CRAFT;
        menu.clicked(-999,menu.getQuickcraftMask(0,button),drag,player);
        for(int slot:slots)menu.clicked(slot,menu.getQuickcraftMask(1,button),drag,player);
        menu.clicked(-999,menu.getQuickcraftMask(2,button),drag,player);
    }
    static List<FurnaceRecipes.Variant> smeltingVariants(ServerLevel w){
        var out=new ArrayList<FurnaceRecipes.Variant>();
        for(var holder:w.getServer().getRecipeManager().recipeMap().byType(RecipeType.SMELTING)){
            var r=holder.value();
            var inputs=r.input().items().map(ItemStack::new).filter(s->!s.isEmpty()).toList();
            if(inputs.isEmpty())continue;
            var output=result(w,r,inputs.getFirst());if(output.isEmpty())continue;
            out.add(new FurnaceRecipes.Variant(holder.id().identifier().toString(),item(output),inputs.stream().map(MachineEntity::item).toList(),r));
        }
        out.sort(Comparator.comparing(FurnaceRecipes.Variant::id));
        return List.copyOf(out);
    }
    static void writePortable(MachineEntity machine,ItemStack stack){
        var saved=machine.encode(machine.getLevel().registryAccess());
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.put("machine",saved));
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(unreadable!=null)out.store("production",CompoundTag.CODEC,unreadable);
        else out.store("production",Snapshot.CODEC,snapshot());
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);in.read("production",CompoundTag.CODEC).ifPresent(tag->decode(tag,in.lookup()));
    }
    private final Map<Integer,SlotJournal> journals=new HashMap<>();
    private final class SlotJournal extends SnapshotJournal<ItemStack>{
        final int slot;
        SlotJournal(int slot){this.slot=slot;}
        void record(TransactionContext tx){updateSnapshots(tx);}
        protected ItemStack createSnapshot(){return stack(slot).copy();}
        protected void revertToSnapshot(ItemStack before){set(slot,before);}
        protected void onRootCommit(ItemStack before){inputChanged(slot,before);setChanged();}
    }
    // A recipe row created by an insertion must disappear if its transaction aborts.
    private final class JobListJournal extends SnapshotJournal<List<Job>>{
        void record(TransactionContext tx){updateSnapshots(tx);}
        protected List<Job> createSnapshot(){return new ArrayList<>(settings.jobs);}
        protected void revertToSnapshot(List<Job> before){
            settings.jobs.clear();
            settings.jobs.addAll(before);
            jobsChanged();
        }
        protected void onRootCommit(List<Job> before){setChanged();}
    }
    private final JobListJournal jobJournal=new JobListJournal();
    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.Item.BLOCK,Mainframe.MACHINES.get(),(m,side)->m.face(side)==null?null:m.new Handler(side));
    }
    private final class Handler implements ResourceHandler<ItemResource>{
        final Direction side;Handler(Direction side){this.side=side;}
        public int size(){return exposedSlots(face(side));}
        public ItemResource getResource(int i){return ItemResource.of(visible(side,i));}
        public long getAmountAsLong(int i){return visible(side,i).getCount();}
        public long getCapacityAsLong(int i,ItemResource r){
            if(i==NativeMachine.this.size() && hasIntake(face(side)))return r.isEmpty()?64:r.toStack().getMaxStackSize();
            return !openFace(face(side)) || !hasSlot(i)?0:r.isEmpty()?64:r.toStack().getMaxStackSize();
        }
        public boolean isValid(int i,ItemResource r){
            if(r.isEmpty())return false;
            var stack=r.toStack();
            if(!permits(face(side),stack,true))return false;
            return i==NativeMachine.this.size() && hasIntake(face(side))?intake(stack,true)!=null:accepts(i,stack)>0;
        }
        public int insert(int i,ItemResource r,int count,TransactionContext tx){
            if(count<=0 || r.isEmpty() || !permits(face(side),r.toStack(),true))return 0;
            if(i==NativeMachine.this.size() && hasIntake(face(side))){
                var stack=r.toStack();
                var target=intake(stack,true);
                if(target==null)return 0;
                int n=target.accepted(count);
                if(at(target.slot())==null)jobJournal.record(tx);
                else journals.computeIfAbsent(target.slot(),SlotJournal::new).record(tx);
                insertIntake(target,stack,n);
                return n;
            }
            int n=Math.min(count,accepts(i,r.toStack()));if(n<=0)return 0;
            journals.computeIfAbsent(i,SlotJournal::new).record(tx);
            set(i,r.toStack(stack(i).getCount()+n));return n;
        }
        public int extract(int i,ItemResource r,int count,TransactionContext tx){
            var prev=stack(i);if(count<=0 || isInput(i) && !canExtractInput(i) || !permits(face(side),prev,false) || !r.equals(ItemResource.of(prev)))return 0;
            int n=Math.min(count,prev.getCount());
            journals.computeIfAbsent(i,SlotJournal::new).record(tx);set(i,prev.copyWithCount(prev.getCount()-n));return n;
        }
    }
    static int push(MachineEntity machine,ServerLevel w,BlockPos dest,Direction side,int slot,int limit,int key){
        var to=w.getCapability(Capabilities.Item.BLOCK,dest,side);if(to==null || to.size()==0)return 0;
        var m=(NativeMachine)machine;var src=m.stack(slot);var item=ItemResource.of(src);
        int size=to.size(),start=m.destinationStart(key,size);
        try(var tx=Transaction.openRoot()){
            for(int i=0;i<Math.min(8,size);i++){
                int at=(int)(((long)start+i)%size);
                int n=to.insert(at,item,limit,tx);
                // Keep filling the last accepting slot across small batches. Advance only on refusal.
                if(n<=0 || n>limit){
                    m.scanned(key,at,size);
                    if(n!=0)return 0;
                    continue;
                }
                m.journals.computeIfAbsent(slot,m::journal).record(tx);
                m.set(slot,src.copyWithCount(src.getCount()-n));tx.commit();return n;
            }
            return 0;
        }
    }
    private SlotJournal journal(int i){return new SlotJournal(i);}
}
