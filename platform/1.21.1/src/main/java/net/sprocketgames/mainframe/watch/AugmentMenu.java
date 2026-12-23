package net.sprocketgames.mainframe.watch;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;

public final class AugmentMenu extends SocketMenu {
    public AugmentMenu(int id,Inventory player){super(id,player,player.selected);}
    @Override public void clicked(int index,int button,ClickType type,Player player){
        if(!stillValid(player) || type==ClickType.SWAP && button==locked)return;
        super.clicked(index,button,type,player);
    }
}
