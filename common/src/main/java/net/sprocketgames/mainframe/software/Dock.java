package net.sprocketgames.mainframe.software;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.wear.Visors;

public final class Dock {
    private Dock(){}
    private static final String CONTENTS="mainframe_visor";
    public static boolean isDock(BlockState state){
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("mainframe:device_dock");
    }
    static ItemStack visor(CpuEntity dock){
        var data=dock.getPersistentData().get(CONTENTS);
        if(data==null)return ItemStack.EMPTY;
        return ItemStack.CODEC.parse(dock.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE),data)
                .result().orElse(ItemStack.EMPTY);
    }
    static void store(CpuEntity dock,ItemStack stack){
        store(dock,stack,displayCharge(dock));
    }
    private static void store(CpuEntity dock,ItemStack stack,int previous){
        if(stack.isEmpty())dock.getPersistentData().remove(CONTENTS);
        else dock.getPersistentData().put(CONTENTS,ItemStack.CODEC.encodeStart(
                dock.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE),stack).getOrThrow());
        if(previous!=indicators(stack))refresh(dock);
        dock.setChanged();
    }
    private static void refresh(CpuEntity dock){
        if(!dock.isRemoved())dock.getLevel().sendBlockUpdated(dock.getBlockPos(),dock.getBlockState(),dock.getBlockState(),2);
    }
    public static int displayCharge(CpuEntity dock){return indicators(visor(dock));}
    // A flat visor still sits on the tray. Reserve the fourth light for a full battery.
    private static int indicators(ItemStack stack){
        if(stack.isEmpty())return -1;
        int stored=Visors.battery(stack);
        return stored==0?0:1+3*stored/Visors.capacity(stack);
    }

    // Standalone docks charge the inserted battery directly, independent of the data cable.
    public static final class Input implements EnergyInput {
        private final CpuEntity dock;
        private long interval=-1;
        private int delivered;
        private net.minecraft.nbt.Tag encoded;
        private ItemStack item=ItemStack.EMPTY;

        public Input(CpuEntity dock){this.dock=dock;}
        public boolean online(){
            return !dock.isRemoved() && dock.getLevel() instanceof ServerLevel world && isDock(dock.getBlockState())
                    && dock.ownerId()!=null && AccessPolicy.automationAllowed(world,dock.getBlockPos(),dock.ownerId());
        }
        private ItemStack inserted(){
            var data=dock.getPersistentData().get(CONTENTS);
            if(data!=encoded){
                encoded=data;
                item=visor(dock);
            }
            return item;
        }
        public int stored(){return inserted().isEmpty()?0:Visors.battery(item);}
        public int capacity(){return inserted().isEmpty()?0:Visors.capacity(item);}
        public int receive(int amount,boolean simulate){
            if(amount<=0 || !online())return 0;
            long now=dock.getLevel().getGameTime()/10;
            if(interval!=now){interval=now;delivered=0;}
            int accepted=Math.min(Math.min(amount,256-delivered),capacity()-stored());
            if(accepted<=0)return 0;
            if(!simulate){
                int previous=indicators(item);
                delivered+=Visors.charge(item,accepted);
                store(dock,item,previous);
                encoded=dock.getPersistentData().get(CONTENTS);
            }
            return accepted;
        }
    }

    static void interact(PlayerInteractEvent.RightClickBlock event){
        var level=event.getLevel();
        var pos=event.getPos();
        if(!HardwareBlocks.mainHandClick(event) || !level.hasChunkAt(pos) || !isDock(level.getBlockState(pos)))return;
        var hand=event.getItemStack();
        if(!hand.isEmpty() && !Visors.isVisor(hand))return;
        HardwareBlocks.consumeClick(event);
        if(!(event.getEntity() instanceof ServerPlayer player) || !(level instanceof ServerLevel world)
                || !(world.getBlockEntity(pos) instanceof CpuEntity dock))return;
        try(var access=AccessPolicy.interaction(player)){
            if(!AccessPolicy.allowed(world,pos,player.getUUID()) || !AccessPolicy.canUse(dock.ownerId(),player.getUUID()))return;
            if(hand.isEmpty()){
                var visor=visor(dock);
                if(visor.isEmpty() || !Visors.authorise(visor,player))return;
                store(dock,ItemStack.EMPTY);
                player.setItemInHand(event.getHand(),visor);
            }else if(!dock.getPersistentData().contains(CONTENTS) && Visors.authorise(hand,player)){
                store(dock,hand.copyWithCount(1));hand.shrink(1);
            }
        }
    }
    static void drop(BlockDropsEvent event){
        if(event.isCanceled() || !(event.getBlockEntity() instanceof CpuEntity dock) || !isDock(dock.getBlockState()))return;
        var stack=visor(dock);
        if(stack.isEmpty())return;
        var pos=dock.getBlockPos().getCenter();
        store(dock,ItemStack.EMPTY);
        event.getDrops().add(new ItemEntity(event.getLevel(),pos.x,pos.y,pos.z,stack));
    }
}
