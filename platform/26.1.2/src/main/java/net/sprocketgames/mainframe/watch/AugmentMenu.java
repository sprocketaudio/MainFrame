package net.sprocketgames.mainframe.watch;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;

public final class AugmentMenu extends SocketMenu {
    public AugmentMenu(int id,Inventory player){super(id,player,player.getSelectedSlot());}
    @Override public void clicked(int index,int button,ContainerInput type,Player player){
        if(!stillValid(player) || type==ContainerInput.SWAP && button==locked)return;
        super.clicked(index,button,type,player);
    }
}
