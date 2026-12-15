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
import net.sprocketgames.mainframe.Mainframe;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.items.*;

public final class NativeMachine extends MachineEntity {
    public NativeMachine(BlockPos p,BlockState state){super(Mainframe.MACHINES.get(),p,state);}
    public static void install(IEventBus bus){
        ProductionCatalogue.install(bus);
        bus.addListener(NativeMachine::capabilities);
        NeoForge.EVENT_BUS.addListener(MachineEntity::dropped);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->ManufacturingService.clearRecipes());
    }
    static net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<ProductionCatalogue.Page> productionCatalogueType(){
        return new net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("mainframe","production_catalogue"));
    }
    static net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<MaterialRouteSync.Page> materialRouteType(){
        return new net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("mainframe","material_routes"));
    }
    @Override public void onLoad(){
        super.onLoad();
        if(level instanceof ServerLevel w && (getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)))
            w.scheduleTick(worldPosition,getBlockState().getBlock(),1);
    }
    static net.minecraft.tags.TagKey<net.minecraft.world.item.Item> fabricationTag(String id){
        return net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,net.minecraft.resources.ResourceLocation.parse(id));
    }
    static ItemStack itemStack(String name){
        var id=ResourceLocation.tryParse(name);
        return id==null?ItemStack.EMPTY:BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }
    static boolean matches(ServerLevel w,SmeltingRecipe r,ItemStack s){
        return !s.isEmpty() && r.matches(new SingleRecipeInput(s),w);
    }
    static ItemStack result(ServerLevel w,SmeltingRecipe r,ItemStack s){return r.assemble(new SingleRecipeInput(s),w.registryAccess());}
    static int steps(SmeltingRecipe r){return Math.max(1,r.getCookingTime());}
    static void clickInventory(FlyoverMenu menu,int slot,int button,boolean shift,ServerPlayer player){
        menu.clicked(slot,button,shift?net.minecraft.world.inventory.ClickType.QUICK_MOVE:net.minecraft.world.inventory.ClickType.PICKUP,player);
    }
    static void dragInventory(FlyoverMenu menu,List<Integer> slots,int button,ServerPlayer player){
        var drag=net.minecraft.world.inventory.ClickType.QUICK_CRAFT;
        menu.clicked(-999,menu.getQuickcraftMask(0,button),drag,player);
        for(int slot:slots)menu.clicked(slot,menu.getQuickcraftMask(1,button),drag,player);
        menu.clicked(-999,menu.getQuickcraftMask(2,button),drag,player);
    }
    static List<FurnaceRecipes.Variant> smeltingVariants(ServerLevel w){
        var out=new ArrayList<FurnaceRecipes.Variant>();
        for(var holder:w.getServer().getRecipeManager().getAllRecipesFor(RecipeType.SMELTING)){
            var r=holder.value();
            var inputs=Arrays.stream(r.getIngredients().getFirst().getItems()).filter(s->!s.isEmpty()).toList();
            if(inputs.isEmpty())continue;
            var output=result(w,r,inputs.getFirst());if(output.isEmpty())continue;
            out.add(new FurnaceRecipes.Variant(holder.id().toString(),item(output),inputs.stream().map(MachineEntity::item).toList(),r));
        }
        out.sort(Comparator.comparing(FurnaceRecipes.Variant::id));
        return List.copyOf(out);
    }
    static void writePortable(MachineEntity machine,ItemStack stack){
        var saved=machine.encode(machine.getLevel().registryAccess());
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->t.put("machine",saved));
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.saveAdditional(tag,lookup);tag.put("production",encode(lookup));
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup){
        super.loadAdditional(tag,lookup);
        if(tag.get("production") instanceof CompoundTag saved)decode(saved,lookup);
    }
    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,Mainframe.MACHINES.get(),(m,side)->m.face(side)==null?null:m.new Handler(side));
    }
    private final class Handler implements IItemHandler{
        final Direction side;Handler(Direction side){this.side=side;}
        public int getSlots(){return exposedSlots(face(side));}
        public ItemStack getStackInSlot(int i){return visible(side,i).copy();}
        public int getSlotLimit(int i){if(i==size() && hasIntake(face(side)))return 64;if(!openFace(face(side)) || !hasSlot(i))return 0;var s=visible(side,i);return s.isEmpty()?64:s.getMaxStackSize();}
        public boolean isItemValid(int i,ItemStack s){if(!permits(face(side),s,true))return false;
            return i==size() && hasIntake(face(side))?intake(s,true)!=null:accepts(i,s)>0;}
        public ItemStack insertItem(int i,ItemStack s,boolean simulate){
            if(!permits(face(side),s,true))return s;
            if(i==size() && hasIntake(face(side))){
                var target=intake(s,true);
                if(target==null)return s;
                int n=target.accepted(s.getCount());
                if(!simulate){insertIntake(target,s,n);setChanged();}
                return s.copyWithCount(s.getCount()-n);
            }
            int n=Math.min(s.getCount(),accepts(i,s));if(n<=0)return s;
            if(!simulate){set(i,s.copyWithCount(stack(i).getCount()+n));setChanged();}
            return s.copyWithCount(s.getCount()-n);
        }
        public ItemStack extractItem(int i,int count,boolean simulate){
            var prior=stack(i);
            if(count<=0 || isInput(i) && !canExtractInput(i) || !permits(face(side),prior,false))return ItemStack.EMPTY;
            int n=Math.min(count,prior.getCount());
            if(!simulate && n>0){
                set(i,prior.copyWithCount(prior.getCount()-n));
                inputChanged(i,prior);
                setChanged();
            }
            return prior.copyWithCount(n);
        }
    }
    static int push(MachineEntity m,ServerLevel w,BlockPos dest,Direction side,int slot,int limit,int key){
        var to=w.getCapability(Capabilities.ItemHandler.BLOCK,dest,side);if(to==null || to.getSlots()==0)return 0;
        var src=m.stack(slot);int size=to.getSlots(),start=m.destinationStart(key,size);
        for(int i=0;i<Math.min(8,size);i++){
            int at=(int)(((long)start+i)%size);
            var left=to.insertItem(at,src.copyWithCount(limit),false);
            int sent=limit-left.getCount();
            // Keep filling the last accepting slot across small batches. Advance only on refusal.
            if(sent<=0 || sent>limit){m.scanned(key,at,size);continue;}
            m.set(slot,src.copyWithCount(src.getCount()-sent));return sent;
        }
        return 0;
    }
}
