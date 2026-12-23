package net.sprocketgames.mainframe.hardware.power;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

abstract class ThermalStationNode extends BlockEntity {
    UUID owner;
    boolean enabled=true;
    final java.util.Set<BlockPos> actuators=new java.util.HashSet<>();
    int stored, generated, delivered, activeCells;
    long availableConversion;
    // Per-pass telemetry only. No persisted energy or extra simulation state.
    int hotMedium,coldMedium,measuredCells,feedProduced;
    double extracted,rejected,fired;
    boolean outputLimited,storageLimited,commissioning,regulated;
    long sampleRevision=Long.MIN_VALUE;
    static final int FEED_CAPACITY=1000;
    // The controller retains the buffer across a port replacement.
    int feedWater;
    double feedHeat,feedPower;
    double remaining,heldTicks;
    ThermalPlant.Fuel heldFuel;
    double chamberTemperature=20, fluidTemperature=Double.NaN, coldTemperature=Double.NaN, heat;
    double circulation;
    ThermalPlant.Fuel burning;
    boolean duplicateOutput;
    String status="forming";
    ThermalStations.Assembly assembly;
    CoolingPlumbing.Link route;
    ThermalStationNode controller;
    long deliveryTick=Long.MIN_VALUE;
    long measuredTick=Long.MIN_VALUE;
    int sent;
    final SimpleContainer inventory=new SimpleContainer(1){
        @Override public boolean canPlaceItem(int slot,ItemStack stack){return fuel(stack)!=null;}
        @Override public void setChanged(){super.setChanged();ThermalStationNode.this.setChanged();}
    };

    ThermalStationNode(BlockPos pos,BlockState state){super(PowerRegistration.THERMAL_STATIONS.get(),pos,state);}
    ThermalStationBlock.Kind kind(){return ((ThermalStationBlock)getBlockState().getBlock()).kind;}
    Direction front(){return getBlockState().getValue(BlockStateProperties.FACING);}
    Direction socket(){return front().getOpposite();}

    @Override public void onLoad(){super.onLoad();if(level instanceof ServerLevel world)ThermalStations.add(world,this);}
    @Override public void setRemoved(){
        if(level instanceof ServerLevel world)ThermalStations.remove(world,this);
        super.setRemoved();
    }
    @Override public void onChunkUnloaded(){if(level instanceof ServerLevel world)ThermalStations.remove(world,this);super.onChunkUnloaded();}
    boolean permitted(UUID player){
        return level instanceof ServerLevel world && !isRemoved() && owner!=null && AccessPolicy.canUse(owner,player)
                && AccessPolicy.allowed(world,worldPosition,player);
    }
    int queuedCount(){return inventory.getItem(0).getCount();}
    boolean fuelFace(Direction face){return kind()==ThermalStationBlock.Kind.FUEL && front()==face && permitted(owner);}
    static ThermalPlant.Fuel fuel(ItemStack stack){
        if(stack.isEmpty())return null;
        String id=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        for(var fuel:ThermalPlant.Fuel.values())if(fuel.item.equals(id))return fuel;
        return stack.is(PowerRegistration.CHARCOAL_BLOCKS)?ThermalPlant.Fuel.CHARCOAL_BLOCK:null;
    }
    void dropInventory(){if(level instanceof ServerLevel world)Containers.dropContents(world,worldPosition,inventory);}

    ThermalStationNode source(){
        if(!(level instanceof ServerLevel world) || !world.getServer().isSameThread() || !permitted(owner)
                || controller==null || controller.isRemoved() || controller.assembly==null
                || !ThermalStations.current(world,controller.assembly) || !controller.assembly.allowed(world,controller.owner)
                || !controller.enabled || ThermalStations.pausedBySignal(world,controller)
                || LoadedWorld.blockEntity(world,controller.getBlockPos())!=controller)return null;
        return controller;
    }
    ThermalStationNode feedSource(Direction face){
        if(isRemoved() || kind()!=ThermalStationBlock.Kind.WATER_FEED || front()!=face)return null;
        var node=source();
        if(node==null || node.assembly.feed()!=this || !permitted(node.owner) || node.route==null)return null;
        var group=node.route.group;
        return group.valid && group.industrial && group.tank.fluid().steam()
                && group.tank.volume()>0 && group.permitted() && node.route.allowed()?node:null;
    }
    int feedAccept(int amount){
        return Math.clamp(amount,0,Math.min(FEED_CAPACITY-feedWater,route.group.freeSpace()));
    }
    void restoreFeed(int water,double heat){
        feedWater=Math.clamp(water,0,FEED_CAPACITY);
        feedHeat=feedWater>0 && Double.isFinite(heat)?Math.max(0,heat):0;
    }
    int available(){
        var source=source();
        if(source==null)return 0;
        long now=level.getGameTime();
        if(now!=deliveryTick){sent=0;deliveryTick=now;}
        source.advanceDelivery(now);
        return Math.min(source.stored,ThermalPlant.OUTPUT_RATE-sent);
    }
    void advanceDelivery(long now){
        if(measuredTick!=now){delivered=0;measuredTick=now;}
    }
    void spend(ThermalStationNode source,int amount){
        source.stored-=amount;sent+=amount;source.delivered+=amount;
    }
    abstract int push(ServerLevel world,BlockPos target,Direction face,boolean wired);
}
