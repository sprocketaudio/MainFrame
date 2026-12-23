package net.sprocketgames.mainframe.hardware;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.*;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.NetworkConfig;

/** One physical controller with a fixed motherboard. Expansion never walks neighbouring blocks. */
public final class AdvancedComputer implements EnergyInput {
    static final int DISK=6;
    static final Part[] SOCKETS={Part.PROCESSOR,Part.RAM,Part.RAM,Part.GRAPHICS_PROCESSOR,
            Part.GRAPHICS_CAPACITY,Part.GRAPHICS_CAPACITY,Part.DRIVE_PLATTER};
    final CpuEntity cpu;
    final SimpleContainer slots=new SimpleContainer(SOCKETS.length){
        @Override public void setChanged(){
            super.setChanged();
            AdvancedComputer.this.changed();
        }
    };
    private final ItemStack[] fitted=new ItemStack[SOCKETS.length];
    private int energy;
    private long incoming;
    public long sampleInput(){
        long received=incoming;
        incoming=0;
        return received;
    }
    private GraphicsNode graphics;
    private DriveEntity disk;
    private UUID receipt;
    private boolean restoring;
    AdvancedComputer(CpuEntity cpu){
        this.cpu=cpu;
        Arrays.fill(fitted,ItemStack.EMPTY);
    }
    public int stored(){return energy;}
    public int capacity(){return 64000;}
    public int consume(int wanted){
        int paid=Math.clamp(wanted,0,energy);
        if(paid>0){energy-=paid; cpu.setChanged();}
        return paid;
    }
    public int receive(int amount,boolean simulate){
        int paid=Math.clamp(amount,0,capacity()-energy);
        if(!simulate && paid>0){energy+=paid;incoming+=paid;cpu.setChanged();}
        return paid;
    }
    public boolean online(){
        return !cpu.isRemoved() && cpu.getLevel() instanceof ServerLevel world && cpu.ownerId()!=null
                && AccessPolicy.automationAllowed(world,cpu.getBlockPos(),cpu.ownerId());
    }
    public GraphicsNode graphics(){return graphics;}
    DriveEntity platter(){return disk;}
    static boolean matches(int i,ItemStack stack){
        return i>=0 && i<SOCKETS.length && HardwareBlocks.part(Block.byItem(stack.getItem()).defaultBlockState())==SOCKETS[i];
    }
    boolean accepts(int i,ItemStack item,UUID actor){
        if(!matches(i,item))return false;
        if(i==1 || i==2)return i<=NetworkConfig.ADVANCED_MEMORY_SLOTS.get();
        if(i==4 || i==5)return i-3<=NetworkConfig.ADVANCED_VRAM_SLOTS.get();
        if(i!=DISK)return true;
        var store=DriveTransit.at((ServerLevel)cpu.getLevel());
        if(!store.readable())return false;
        var token=DriveBlock.ticket(item);
        if(token==null)return net.sprocketgames.mainframe.terminal.StationPlatform.text(item,DriveBlock.TICKET).isEmpty();
        var saved=store.peek(token);
        return saved!=null && AccessPolicy.canUse(saved.owner(),actor) && AccessPolicy.canUse(saved.owner(),cpu.ownerId());
    }
    boolean removable(int i,UUID actor){
        return i!=DISK || disk!=null && disk.allows(actor) && DriveTransit.at((ServerLevel)cpu.getLevel()).readable()
                && (disk.signatures()==null || !disk.signatures().reserved());
    }
    private DriveEntity newDisk(){
        var drive=new DriveEntity(CpuPlatform.driveType(),cpu.getBlockPos(),HardwareBlocks.platterBlock.defaultBlockState()){
            @Override public void setChanged(){cpu.setChanged();}
        };
        if(cpu.getLevel()!=null)drive.setLevel(cpu.getLevel());
        return drive;
    }
    private void changed(){
        if(restoring || !(cpu.getLevel() instanceof ServerLevel world))return;
        boolean rebuild=false;
        for(int i=0;i<SOCKETS.length;i++){
            var item=slots.getItem(i);
            if(ItemStack.matches(item,fitted[i]))continue;
            if(i==DISK){
                var store=DriveTransit.at(world);
                if(disk!=null){
                    store.returnToItem(receipt,Objects.requireNonNull(disk.eject()));
                    disk=null;
                    receipt=null;
                }
                if(!item.isEmpty()){
                    var token=DriveBlock.ticket(item);
                    var saved=token==null?null:store.take(token,cpu.ownerId());
                    disk=newDisk();
                    disk.place(cpu.ownerId(),saved);
                    // A fresh receipt prevents a copy of the incoming item accessing the next ejection.
                    receipt=UUID.randomUUID();
                    item.set(DataComponents.MAX_STACK_SIZE,1);
                    CustomData.update(DataComponents.CUSTOM_DATA,item,tag->{
                        tag.remove("platterSummary");
                        tag.putString(DriveBlock.TICKET,receipt.toString());
                    });
                }
            }
            fitted[i]=item.copy();
            rebuild=true;
        }
        cpu.setChanged();
        if(rebuild)CpuLifecycle.queue(cpu);
    }
    void drop(){
        if(!(cpu.getLevel() instanceof ServerLevel world))return;
        for(int i=0;i<SOCKETS.length;i++){
            var item=slots.removeItem(i,1);
            if(!item.isEmpty())Block.popResource(world,cpu.getBlockPos(),item);
        }
    }
    List<ItemStack> contents(){
        var items=new ArrayList<ItemStack>();
        for(int i=0;i<SOCKETS.length;i++)items.add(slots.getItem(i));
        return items;
    }
    void restore(int stored,List<ItemStack> items,DriveEntity.Archive archive){
        restoring=true;
        try{
            energy=Math.clamp(stored,0,capacity());
            for(int i=0;i<SOCKETS.length;i++){
                var item=i<items.size()?items.get(i):ItemStack.EMPTY;
                slots.setItem(i,item);
                fitted[i]=item.copy();
            }
            disk=null;
            receipt=DriveBlock.ticket(slots.getItem(DISK));
            if(receipt!=null && archive!=null){
                disk=newDisk();
                disk.restore(archive,true,false);
            }
        }finally{restoring=false;}
    }
    private int installed(int slot){return slots.getItem(slot).isEmpty()?0:1;}
    Result formation(ServerLevel world){
        var pos=cpu.getBlockPos();
        var anchor=new Pos(pos.getX(),pos.getY(),pos.getZ());
        if(disk!=null)disk.setLevel(world);
        int processors=1+installed(0);
        int banks=installed(1)+installed(2);
        int ram=NetworkConfig.ADVANCED_RAM.get()+banks*ComputingResources.MB_PER_GB;
        int memory=installed(4)+installed(5);
        var chip=Map.of(anchor,Part.PROCESSOR);
        var fins=Map.of(anchor,6);
        var gpu=Map.of(anchor,installed(3)==1?Part.GRAPHICS_PROCESSOR:Part.GRAPHICS_CONTROLLER);
        var card=new GraphicsCard(anchor,anchor,anchor,gpu,installed(3),0,memory,null,
                new CpuThermals.Layout(gpu,fins,Map.of()),List.of(),Map.of(),Set.of());
        graphics=GraphicsNode.integrated(world,pos,card);
        var mounted=disk==null?List.<Pos>of():List.of(anchor);
        var inspection=new Inspection(1,1,0,0,0,anchor,null,true,Map.of(),Map.of(),Map.of(),
                Map.of(anchor,card),disk==null?Map.of():Map.of(anchor,mounted),Map.of(anchor,banks),Map.of());
        return new Result(Status.FORMED,anchor,1,1,NetworkConfig.ADVANCED_CPU.get()+installed(0)*CpuThermals.baseCapacity(1),
                1,1,ram,0,List.of(),List.of(),List.of(),List.of(anchor),Map.of(anchor,memory),
                disk==null?Map.of():Map.of(anchor,1),Map.of(),Set.of(),processors,0,false,Map.of(anchor,ram),mounted,
                new CpuThermals.Layout(chip,fins,Map.of()),inspection,List.of(anchor));
    }
}
