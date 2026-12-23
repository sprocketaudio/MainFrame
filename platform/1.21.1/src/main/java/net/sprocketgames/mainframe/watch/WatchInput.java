package net.sprocketgames.mainframe.watch;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

final class WatchInput {
    private static final String CATEGORY="key.categories.mainframe.mainframe";
    static KeyMapping binding(String name,int key){
        return new KeyMapping("key.mainframe.watch."+name,InputConstants.Type.KEYSYM,key,CATEGORY);
    }
    static KeyMapping key(){
        return new KeyMapping("key.mainframe.watch",InputConstants.Type.KEYSYM,89,CATEGORY);
    }
    static void request(boolean inspect){
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new WatchService.Inspect(inspect));
    }
    static long time(){return Minecraft.getInstance().level.getDayTime();}
}
