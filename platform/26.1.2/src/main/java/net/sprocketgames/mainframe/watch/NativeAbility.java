package net.sprocketgames.mainframe.watch;

import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;

final class NativeAbility {
    static Identifier id(String path){return Identifier.fromNamespaceAndPath("mainframe",path);}
    static void send(net.minecraft.network.protocol.common.custom.CustomPacketPayload use){net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(use);}
    static CompoundTag data(Player p){
        var root=p.getPersistentData();
        if(!root.contains(Player.PERSISTED_NBT_TAG))root.put(Player.PERSISTED_NBT_TAG,new CompoundTag());
        return root.getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
    }
    static long time(Player p,String key){return data(p).getLongOr(key,0L);}
    static boolean pvp(ServerLevel world){return world.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.PVP);}
    static boolean hurt(ServerLevel world,LivingEntity target,DamageSource source,float amount){
        return target.hurtServer(world,source,amount);
    }
    static boolean permitted(ServerPlayer p,ServerLevel level,Vec3 to){
        var event=new EntityTeleportEvent(p,level,to.x,to.y,to.z);
        return !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event).isCanceled() && event.getTarget().equals(to);
    }
    static boolean move(ServerPlayer p,ServerLevel level,Vec3 to){
        return p.teleportTo(level,to.x,to.y,to.z,Set.of(),p.getYRot(),p.getXRot(),true);
    }
}
