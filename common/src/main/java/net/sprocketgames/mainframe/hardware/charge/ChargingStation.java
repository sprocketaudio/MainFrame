package net.sprocketgames.mainframe.hardware.charge;

import net.sprocketgames.mainframe.watch.Abilities;
import java.util.*;
import java.util.function.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.hardware.EnergyInput;
import net.sprocketgames.mainframe.runtime.*;

public abstract class ChargingStation extends BlockEntity implements EnergyInput {
    public static final int CAPACITY=256000, RANGE=128, RATE=256;
    private static final String ID="wireless_charging_station";
    private static Block block;
    private static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,"mainframe");
    static final Supplier<BlockEntityType<NativeStation>> TYPE=TYPES.register(ID,()->NativeStation.type(block));

    public static void register(IEventBus bus,BiConsumer<String,Function<BlockBehaviour.Properties,Block>> registrar){
        registrar.accept(ID,properties->block=new NativeStation.Housing(properties.noOcclusion()));
        TYPES.register(bus);
        bus.addListener(NativeStation::capabilities);
        ChargingMenu.install(bus);
    }

    private final SimpleContainer slots=new SimpleContainer(4){
        @Override public int getMaxStackSize(){return 1;}
        @Override public boolean canPlaceItem(int index,ItemStack stack){return accepts(stack);}
        @Override public void setChanged(){super.setChanged(); ChargingStation.this.setChanged();}
    };
    UUID owner;
    int energy;
    boolean wireless=true;
    private int charging,rate,cursor;
    private long nextScan;
    private final List<Target> nearby=new ArrayList<>();
    private final List<ItemStack> targets=new ArrayList<>();
    private static final List<EquipmentSlot> WORN=List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,EquipmentSlot.FEET,EquipmentSlot.OFFHAND);

    ChargingStation(BlockPos pos,BlockState state){super(TYPE.get(),pos,state);}
    public SimpleContainer inventory(){return slots;}
    public int stored(){return energy;}
    public int capacity(){return CAPACITY;}
    public int rate(){return rate;}
    public int charging(){return charging;}
    public boolean wireless(){return wireless;}
    public void wireless(boolean enabled){
        wireless=enabled;
        nearby.clear();
        nextScan=0;
        setChanged();
    }
    public void placed(UUID id){owner=id;setChanged();}
    public boolean online(){
        return !isRemoved() && level instanceof ServerLevel world && world.getServer().isSameThread()
                && LoadedWorld.blockEntity(world,worldPosition)==this;
    }
    boolean rear(Direction side){
        return side==null || side==getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
    }
    public boolean allowed(Player player){
        return online() && player.level()==level && Abilities.menuRange(player,worldPosition)
                && AccessPolicy.canUse(owner,player.getUUID())
                && AccessPolicy.allowed((ServerLevel)level,worldPosition,player.getUUID());
    }
    public int receive(int amount,boolean simulate){
        if(!online())return 0;
        int accepted=Math.clamp(amount,0,CAPACITY-energy);
        if(!simulate && accepted>0){energy+=accepted;setChanged();}
        return accepted;
    }
    public static boolean accepts(ItemStack stack){return !stack.isEmpty() && NativeStation.rechargeable(stack);}
    List<ItemStack> contents(){return java.util.stream.IntStream.range(0,4).mapToObj(slots::getItem).toList();}
    void restore(List<ItemStack> items){
        energy=Math.clamp(energy,0,CAPACITY);
        for(int i=0;i<Math.min(items.size(),4);i++)slots.setItem(i,items.get(i));
    }
    void drop(){
        if(level instanceof ServerLevel world)
            for(int i=0;i<4;i++)Block.popResource(world,worldPosition,slots.removeItemNoUpdate(i));
    }

    private record Target(ServerPlayer player,Supplier<ItemStack> slot){}
    private boolean inRange(ServerPlayer player){
        return player.level()==level && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && player.distanceToSqr(worldPosition.getCenter())<=RANGE*RANGE;
    }
    private void scan(ServerLevel world){
        nearby.clear();
        nextScan=world.getGameTime()+10;
        for(var player:world.players()){
            if(!inRange(player))continue;
            var inventory=player.getInventory();
            for(int i=0;i<36;i++){
                int index=i;
                if(accepts(inventory.getItem(i)))nearby.add(new Target(player,()->inventory.getItem(index)));
            }
            for(var slot:WORN)if(accepts(player.getItemBySlot(slot)))nearby.add(new Target(player,()->player.getItemBySlot(slot)));
            CurioSlots.visit(player,slot->{if(accepts(slot.get()))nearby.add(new Target(player,slot));});
        }
    }
    void tick(ServerLevel world){
        charging=rate=0;
        if(energy>0){
            if(wireless && world.getGameTime()>=nextScan)scan(world);
            for(int i=0;i<4;i++)add(slots.getItem(i));
            for(var target:nearby)if(inRange(target.player))add(target.slot.get());
            // Rotate who gets the rounding remainder, even with only one FE available.
            int count=targets.size();
            if(count>0){
                cursor=(cursor+1)%count;
                for(int i=0;i<count && energy>0 && rate<RATE;i++){
                    int share=Math.max(1,Math.min(energy,RATE-rate)/(count-i));
                    int sent=NativeStation.transfer(targets.get((cursor+i)%count),share,false);
                    if(sent>0){energy-=sent;rate+=sent;charging++;}
                }
                targets.clear();
                if(rate>0)setChanged();
            }
        }else nearby.clear();
        int activity=rate>0?2:energy>0?1:0;
        var state=getBlockState();
        if(state.getValue(ChargingBlock.ACTIVITY)!=activity)
            world.setBlock(worldPosition,state.setValue(ChargingBlock.ACTIVITY,activity),Block.UPDATE_CLIENTS);
    }
    private void add(ItemStack stack){
        if(!stack.isEmpty() && NativeStation.transfer(stack,RATE,true)>0)targets.add(stack);
    }
}
