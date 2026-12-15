package net.sprocketgames.mainframe.hardware;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Server-owned knowledge and progression, independent of machine permissions and stored signatures. */
public final class MaterialResearch {
    public record Scope(UUID id,boolean party) {}
    public record Discovery(int processed,boolean unlocked) {}
    private MaterialResearch(){}

    public static Scope scope(UUID actor){
        var team=AccessPolicy.researchParty(actor);
        return team==null?new Scope(actor,false):new Scope(team,true);
    }

    public static boolean unlocked(ServerLevel world,UUID viewer,MaterialCatalogue.Material material){
        return viewer!=null && visible(world,viewer,material).unlocked();
    }

    public static Discovery visible(ServerLevel world,UUID viewer,MaterialCatalogue.Material material){
        return visible(MaterialWorldState.at(world),viewer,scope(viewer),material);
    }

    static Discovery visible(MaterialWorldState state,UUID viewer,Scope active,MaterialCatalogue.Material material){
        var personal=state.discovery(new Scope(viewer,false),material);
        if(!active.party() || personal.unlocked())return personal;
        var party=state.discovery(active,material);
        return party.unlocked() || party.processed()>personal.processed()?party:personal;
    }

    public static void processed(ServerLevel world,UUID owner,String machine,String input,int count){
        if(owner==null || count<=0)return;
        var matches=MaterialCatalogue.processing("mainframe:"+machine,input);
        if(matches.isEmpty())return;
        var state=MaterialWorldState.at(world);
        var scope=scope(owner);
        long tick=world.getServer().overworld().getGameTime();
        for(var material:matches)
            state.award(scope,material,count,tick,true);
    }

    public static void reconcileAdvancements(ServerPlayer player){
        var world=(ServerLevel)player.level();
        for(String id:MaterialCatalogue.advancementIds()){
            var advancement=world.getServer().getAdvancements().get(MiningPlatform.id(id));
            if(advancement!=null && player.getAdvancements().getOrStartProgress(advancement).isDone())
                advancement(player,id,false);
        }
    }

    public static void acquired(ServerPlayer player,net.minecraft.world.item.ItemStack stack){
        if(stack.isEmpty() || !MaterialCatalogue.hasAcquisitions())return;
        var key=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        learn(player,MaterialCatalogue.acquisition(key),true);
    }

    public static void reconcileInventory(ServerPlayer player){
        if(!MaterialCatalogue.hasAcquisitions())return;
        var inventory=player.getInventory();
        for(int i=0;i<inventory.getContainerSize();i++)acquired(player,inventory.getItem(i));
    }

    public static void advancement(ServerPlayer player,String id,boolean notify){
        learn(player,MaterialCatalogue.advancement(id),notify);
    }

    private static void learn(ServerPlayer player,java.util.List<MaterialCatalogue.Material> matches,boolean notify){
        if(matches.isEmpty())return;
        var world=(ServerLevel)player.level();
        var state=MaterialWorldState.at(world);
        var actor=player.getUUID();
        var personal=new Scope(actor,false);
        var active=scope(actor);
        long tick=world.getServer().overworld().getGameTime();
        for(var material:matches){
            state.award(active,material,0,tick,notify);
            if(active.party())state.award(personal,material,0,tick,false);
        }
    }

    public static void completeSynthesis(ServerLevel world,UUID operator,String material){
        if(operator!=null)MaterialWorldState.at(world).completeSynthesis(scope(operator),material);
    }

    public static void reconcileCompletion(ServerLevel world,UUID viewer){
        var state=MaterialWorldState.at(world);
        var routes=MaterialCatalogue.routesByFamily();
        if(routes.isEmpty())return;
        var personal=state.completedProductions(new Scope(viewer,false));
        var team=state.completedProductions(scope(viewer));
        boolean complete=routes.stream().allMatch(material->personal.contains(material.id()) || team.contains(material.id()));
        MainframeMilestones.reconcileMastery(world,viewer,complete);
    }

    public record ViewStamp(long catalogue,long personal,long active,Scope scope) {}

    public static ViewStamp viewStamp(ServerLevel world,UUID viewer){
        var state=MaterialWorldState.at(world);
        var active=scope(viewer);
        return new ViewStamp(MaterialCatalogue.revision,state.researchRevision(new Scope(viewer,false)),
                state.researchRevision(active),active);
    }
}
