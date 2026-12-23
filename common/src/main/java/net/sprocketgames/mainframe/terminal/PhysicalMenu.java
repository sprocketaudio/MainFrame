package net.sprocketgames.mainframe.terminal;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** Viewer identity only. The server's StationRoom owns the physical inventory and all slot actions. */
public final class PhysicalMenu extends AbstractContainerMenu {
    final StationScreen station;
    PhysicalMenu(StationScreen station){super(null,0);this.station=station;}
    @Override public boolean stillValid(Player player){return station.physicalDetail()!=null;}
    @Override public ItemStack quickMoveStack(Player player,int slot){return ItemStack.EMPTY;}
}
