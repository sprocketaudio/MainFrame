package net.sprocketgames.mainframe.software;

import net.sprocketgames.mainframe.watch.Abilities;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

/** One authoritative inventory per loaded peripheral. Only occupancy and dummy positions are public. */
public final class SoftwareBay {
    static final int SIZE=Software.MODULE_ORDER.size();
    static final String ID="mainframe:software_expansion_bay";
    private static final String KEY="mainframe_module_";
    final CpuEntity device;
    private SimpleContainer slots;
    private Set<String> apps=Set.of();
    // Lower bits indicate occupied slots. Upper bits mark fitted dummy cartridges.
    private int occupied;

    public SoftwareBay(CpuEntity device){this.device=device;}

    public static void install(IEventBus bus){
        SoftwareBayMenu.install(bus);
    }
    public static boolean isBay(BlockState state){
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(ID);
    }
    public static int mask(CpuEntity device){
        var bay=device.softwareBay();
        if(device.getLevel() instanceof ServerLevel)bay.inventory();
        return bay.occupied;
    }
    public void receive(int mask){occupied=mask;}
    public static Set<String> modules(CpuEntity device){
        if(device.isRemoved() || !(device.getLevel() instanceof ServerLevel world) || !isBay(device.getBlockState())
                || LoadedWorld.blockEntity(world,device.getBlockPos())!=device)return Set.of();
        var bay=device.softwareBay();
        bay.inventory();
        return bay.apps;
    }
    SimpleContainer inventory(){
        if(slots==null){
            var loaded=new SimpleContainer(SIZE){
                @Override public void setChanged(){
                    super.setChanged();
                    if(slots==this)refresh(true);
                }
            };
            var ops=device.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
            for(int i=0;i<SIZE;i++){
                var tag=device.getPersistentData().get(KEY+i);
                if(tag!=null)loaded.setItem(i,ItemStack.CODEC.parse(ops,tag).result().orElse(ItemStack.EMPTY));
            }
            slots=loaded;
            refresh(false);
        }
        return slots;
    }
    private void refresh(boolean save){
        int previous=occupied;
        occupied=0;
        var ids=new LinkedHashSet<String>();
        var ops=device.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for(int i=0;i<SIZE;i++){
            var stack=slots.getItem(i);
            if(stack.isEmpty()){
                if(save)device.getPersistentData().remove(KEY+i);
                continue;
            }
            occupied|=1<<i;
            if(stack.is(Software.DUMMY.get()))occupied|=1<<(i+16);
            String app=Software.moduleId(stack);
            if(!app.isEmpty())ids.add(app);
            if(save)device.getPersistentData().put(KEY+i,ItemStack.CODEC.encodeStart(ops,stack).getOrThrow());
        }
        apps=Set.copyOf(ids);
        if(save && !device.isRemoved()){
            device.setChanged();
            if(previous!=occupied)device.getLevel().sendBlockUpdated(device.getBlockPos(),device.getBlockState(),
                    device.getBlockState(),Block.UPDATE_CLIENTS);
        }
    }
    public void drop(){
        if(!(device.getLevel() instanceof ServerLevel world))return;
        var inventory=inventory();
        for(int i=0;i<SIZE;i++){
            var item=inventory.removeItemNoUpdate(i);
            if(!item.isEmpty())Block.popResource(world,device.getBlockPos(),item);
        }
        inventory.setChanged();
    }
    boolean allowed(Player actor){
        var pos=device.getBlockPos();
        return !actor.isSpectator() && !device.isRemoved() && actor.level()==device.getLevel()
                && Abilities.menuRange(actor,pos)
                && actor.level() instanceof ServerLevel world && LoadedWorld.blockEntity(world,pos)==device
                && isBay(device.getBlockState()) && AccessPolicy.canUse(device.ownerId(),actor.getUUID())
                && AccessPolicy.allowed(world,pos,actor.getUUID());
    }
    public static void open(ServerLevel world,BlockPos pos,ServerPlayer actor){
        if(!(LoadedWorld.blockEntity(world,pos) instanceof CpuEntity device) || !isBay(device.getBlockState()))return;
        var bay=device.softwareBay();
        if(!bay.allowed(actor))return;
        actor.openMenu(new SimpleMenuProvider((id,inventory,who)->new SoftwareBayMenu(id,inventory,bay),
                Component.translatable("block.mainframe.software_expansion_bay")));
    }
}
