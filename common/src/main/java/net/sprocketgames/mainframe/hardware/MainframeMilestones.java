package net.sprocketgames.mainframe.hardware;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Server achievements recorded at the successful operation, even if its owner is offline. */
public enum MainframeMilestones {
    HELLO_WORLD, ITS_ALIVE, LOOK_NO_HANDS, KEEPING_YOUR_COOL, INDUSTRIAL_REVOLUTION, NUMBER_CRUNCHER, BEYOND_GRAPHICS, MATTER_OF_FACT, DIAMONDS_FROM_DATA, ACROSS_THE_VOID, BEYOND_REALITY, MATERIAL_MASTERY;

    static final int SYNTHESIS_MASTERY_MIGRATED=1<<15;
    private static final int RETIRED_MASTER_OF_MATTER=1<<12;

    private final String path="mainframe:"+name().toLowerCase(java.util.Locale.ROOT);
    int bit(){return 1<<ordinal();}

    public static void award(ServerLevel world,UUID owner,MainframeMilestones milestone){
        if(owner==null || !MaterialWorldState.at(world).earn(owner,milestone.bit()))return;
        var player=world.getServer().getPlayerList().getPlayer(owner);
        if(player!=null)deliver(player,milestone.path);
    }

    public static void deliverPending(ServerPlayer player){
        var state=MaterialWorldState.at((ServerLevel)player.level());
        int flags=state.milestones(player.getUUID());
        for(var milestone:values())if((flags & milestone.bit())!=0
                && (milestone!=MATERIAL_MASTERY || (flags & SYNTHESIS_MASTERY_MIGRATED)!=0))deliver(player,milestone.path);
    }

    static void reconcileMastery(ServerLevel world,UUID owner,boolean complete){
        var state=MaterialWorldState.at(world);
        var player=world.getServer().getPlayerList().getPlayer(owner);
        var advancement=world.getServer().getAdvancements().get(MiningPlatform.id(MATERIAL_MASTERY.path));
        if(player==null || advancement==null || !state.writable())return;
        if(state.migrateMastery(owner,MATERIAL_MASTERY.bit(),RETIRED_MASTER_OF_MATTER,complete)){
            if(complete)deliver(player,MATERIAL_MASTERY.path);
            else player.getAdvancements().revoke(advancement,"achieved");
        }else if(complete){
            award(world,owner,MATERIAL_MASTERY);
        }
    }

    private static void deliver(ServerPlayer player,String path){
        var manager=player.level().getServer().getAdvancements();
        var milestone=manager.get(MiningPlatform.id(path));
        if(milestone==null || player.getAdvancements().getOrStartProgress(milestone).isDone())return;
        var root=manager.get(MiningPlatform.id("mainframe:root"));
        if(root!=null)player.getAdvancements().award(root,"achieved");
        player.getAdvancements().award(milestone,"achieved");
    }
}
