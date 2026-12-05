package net.sprocketgames.mainframe.runtime;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public final class ResourcePortName extends DeviceName {
    public void restore(int savedNumber,String savedName){
        restore(savedNumber,savedName,false);
    }

    public void ensureNumber(ServerLevel world,Runnable changed){
        ensureNumber(world,"resource_interface",changed);
    }

    public String displayName(){
        return displayName(Component.translatable("block.mainframe.resource_interface")).getString();
    }
}
