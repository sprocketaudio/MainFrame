package net.sprocketgames.mainframe.wear;

import java.lang.reflect.Method;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.fml.ModList;

/** World Awakened owns mutation provenance, eligibility and journal receipts. */
final class ThreatMutations {
    private ThreatMutations(){}
    private record Bridge(Method applied,Method discover){}
    private static final Bridge BRIDGE=resolve();

    private static Bridge resolve(){
        if(!ModList.get().isLoaded("worldawakened"))return null;
        try{
            var notes=Class.forName("net.sprocketgames.worldawakened.progression.FieldNotes");
            return new Bridge(notes.getMethod("appliedMutations",Mob.class),
                    notes.getMethod("discoverByScan",ServerPlayer.class,Mob.class));
        }catch(ReflectiveOperationException | LinkageError unavailable){
            com.mojang.logging.LogUtils.getLogger().info("Installed World Awakened lacks Field Notes scan support.");
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String,String> applied(Mob mob){
        if(BRIDGE!=null)try{
            return (Map<String,String>)BRIDGE.applied.invoke(null,mob);
        }catch(ReflectiveOperationException | LinkageError failure){
            report(failure);
        }
        return Map.of();
    }

    static void discover(ServerPlayer player,Mob mob){
        if(BRIDGE!=null)try{
            BRIDGE.discover.invoke(null,player,mob);
        }catch(ReflectiveOperationException | LinkageError failure){
            report(failure);
        }
    }

    private static boolean reported;
    private static void report(Throwable failure){
        if(reported)return;
        reported=true;
        com.mojang.logging.LogUtils.getLogger().warn("World Awakened Field Notes scan failed",failure);
    }
}
