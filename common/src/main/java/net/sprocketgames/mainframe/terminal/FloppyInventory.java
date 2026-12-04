package net.sprocketgames.mainframe.terminal;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.manufacturing.FlyoverMenu;

/** A single physical floppy held for this player's Settings session. */
final class FloppyInventory extends FlyoverMenu {
    private static final String HELD_ITEMS="mainframe_floppy_inventory";
    private ItemStack savedDisk=ItemStack.EMPTY,savedCursor=ItemStack.EMPTY;
    private final SimpleContainer drive=new SimpleContainer(1);
    private UUID token=UUID.randomUUID();

    FloppyInventory(ServerPlayer player){
        super(player);
        attach(new Slot(drive,0,0,0){
            @Override public boolean mayPlace(ItemStack stack){return ConfigurationFloppy.isFloppy(stack);}
        });

    }

    @Override public boolean stillValid(Player viewer){
        return viewer==player && viewer.isAlive() && !viewer.isSpectator() && viewer.containerMenu==viewer.inventoryMenu;
    }

    ItemStack disk(){return drive.getItem(0);}
    UUID token(){return token;}
    void changed(){token=UUID.randomUUID();}

    // Keep the two stacks in the same player save as the inventory they came from.
    // A reconnect after an interrupted session can then return both exactly once.
    void checkpoint(){
        var cursor=getCarried();
        boolean differentDisk=!ItemStack.matches(disk(),savedDisk);
        if(!differentDisk && ItemStack.matches(cursor,savedCursor))return;
        if(differentDisk)changed();
        var held=new CompoundTag();
        var ops=player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        if(!disk().isEmpty())held.put("floppy",ItemStack.CODEC.encodeStart(ops,disk()).getOrThrow());
        if(!cursor.isEmpty())held.put("cursor",ItemStack.CODEC.encodeStart(ops,cursor).getOrThrow());
        if(held.isEmpty())player.getPersistentData().remove(HELD_ITEMS);
        else player.getPersistentData().put(HELD_ITEMS,held);
        savedDisk=disk().copy();savedCursor=cursor.copy();
    }

    static boolean recover(ServerPlayer player){
        var held=player.getPersistentData().get(HELD_ITEMS);
        if(held==null)return true;
        if(!(held instanceof CompoundTag tag))return false;
        var ops=player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        try{
            var disk=tag.get("floppy");
            var cursor=tag.get("cursor");
            var menu=new FloppyInventory(player);
            if(disk!=null)menu.drive.setItem(0,ItemStack.CODEC.parse(ops,disk).getOrThrow());
            if(cursor!=null)menu.setCarried(ItemStack.CODEC.parse(ops,cursor).getOrThrow());
            menu.eject();
            return true;
        }catch(IllegalStateException unreadable){
            com.mojang.logging.LogUtils.getLogger().error("Could not return saved floppy slot for {}",player.getUUID(),unreadable);
            return false;
        }
    }

    void eject(){
        close();
        clearContainer(player,drive);
        player.getPersistentData().remove(HELD_ITEMS);
        player.inventoryMenu.broadcastChanges();
    }
}
