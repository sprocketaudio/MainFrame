package net.sprocketgames.mainframe.wear;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.*;
import net.sprocketgames.mainframe.hardware.BiologicalCatalogue;
import net.sprocketgames.mainframe.runtime.*;

final class Profiles {
    static final String APP="biological_analysis";
    private static final Map<LivingEntity,Map<UUID,Long>> assists=new WeakHashMap<>();
    private record Pending(LivingEntity mob,int milk,boolean shearing,UUID device){}
    private static final Map<ServerPlayer,Pending> interaction=new WeakHashMap<>();
    private static String target(Entity entity){return "entity/"+BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());}
    private static final net.neoforged.neoforge.registries.DeferredRegister<net.neoforged.neoforge.attachment.AttachmentType<?>> TYPES=
            net.neoforged.neoforge.registries.DeferredRegister.create(net.neoforged.neoforge.registries.NeoForgeRegistries.ATTACHMENT_TYPES,"mainframe");
    private static final java.util.function.Supplier<net.neoforged.neoforge.attachment.AttachmentType<Set<Long>>> PLACED=TYPES.register("specimens",NativeVisor::specimens);
    static void install(net.neoforged.bus.api.IEventBus bus){TYPES.register(bus);}
    static int milk(ServerPlayer p){
        var inv=p.getInventory();
        int count=0;
        for(int i=0;i<inv.getContainerSize();i++)if(inv.getItem(i).is(Items.MILK_BUCKET))count++;
        return count;
    }
    static void check(ServerPlayer p){
        var attempt=interaction.remove(p);
        if(attempt==null || !attempt.device.equals(Visors.device(p)) || attempt.mob.level()!=p.level())return;
        if(attempt.shearing && NativeVisor.sheared(attempt.mob))
            grant(p,target(attempt.mob),attempt.mob.blockPosition(),"shear");
        else if(!attempt.shearing && milk(p)>attempt.milk)grant(p,target(attempt.mob),attempt.mob.blockPosition(),"milk");
    }
    static void register(){
        var bus=NeoForge.EVENT_BUS;
        bus.addListener((BlockEvent.EntityPlaceEvent e)->{
            if(!(e.getLevel() instanceof ServerLevel level) || !level.hasChunkAt(e.getPos()))return;
            var block=e.getPlacedBlock().getBlock();
            if(block instanceof CropBlock || BiologicalCatalogue.target("block/"+BuiltInRegistries.BLOCK.getKey(block))==null)return;
            var chunk=level.getChunkAt(e.getPos());
            var next=new HashSet<>(chunk.getData(PLACED.get()));
            next.add(e.getPos().asLong());
            chunk.setData(PLACED.get(),next);
        });
        bus.addListener((BlockDropsEvent e)->{
            var world=e.getLevel();
            if(!world.hasChunkAt(e.getPos()))return;
            var block=e.getState().getBlock();
            String id="block/"+BuiltInRegistries.BLOCK.getKey(block);
            var entry=BiologicalCatalogue.target(id);
            if(entry==null)return;
            var chunk=world.getChunkAt(e.getPos());
            if(chunk.hasData(PLACED.get()) && chunk.getData(PLACED.get()).contains(e.getPos().asLong())){
                var next=new HashSet<>(chunk.getData(PLACED.get()));
                next.remove(e.getPos().asLong());
                chunk.setData(PLACED.get(),next);
                return;
            }
            if(!(e.getBreaker() instanceof ServerPlayer p))return;
            if(entry.mature() && !(block instanceof CropBlock crop && crop.isMaxAge(e.getState())))return;
            grant(p,id,e.getPos(),"harvest");
        });
        bus.addListener((PlayerInteractEvent.EntityInteract e)->{
            if(!(e.getEntity() instanceof ServerPlayer p) || !(e.getTarget() instanceof LivingEntity mob))return;
            boolean shear=NativeVisor.unsheared(mob) && e.getItemStack().is(Items.SHEARS);
            if((shear || e.getItemStack().is(Items.BUCKET)) && Visors.active(p,APP))
                interaction.put(p,new Pending(mob,milk(p),shear,Visors.device(p)));
        });
        bus.addListener((LivingDamageEvent.Post e)->{
            if(e.getSource().getEntity() instanceof ServerPlayer p && NativeVisor.damage(e)>0){
                var mob=e.getEntity();
                var entry=BiologicalCatalogue.target(target(mob));
                if(entry!=null && BiologicalCatalogue.acquisition(entry).events().contains("assist") && Visors.active(p,APP))
                    assists.computeIfAbsent(mob,k->new HashMap<>()).put(p.getUUID(),p.level().getGameTime());
                FieldNotes.encounter(p,mob,0);
            }
            if(e.getEntity() instanceof ServerPlayer p && e.getSource().getEntity() instanceof LivingEntity mob)
                FieldNotes.encounter(p,mob,NativeVisor.damage(e));
        });
        bus.addListener((LivingDeathEvent e)->{
            var mob=e.getEntity();
            if(!(mob.level() instanceof ServerLevel world))return;
            if(mob instanceof ServerPlayer p)FieldNotes.death(p);
            if(e.getSource().getEntity() instanceof ServerPlayer p)grant(p,target(mob),mob.blockPosition(),"defeat");
            var contributors=assists.remove(mob);
            if(contributors!=null)for(var p:world.players()){
                Long time=contributors.get(p.getUUID());
                if(time!=null && world.getGameTime()-time<=2400 && p.distanceToSqr(mob)<=128*128)
                    grant(p,target(mob),mob.blockPosition(),"assist");
            }
        });
    }
    private static void grant(ServerPlayer p,String target,BlockPos pos,String action){
        var entry=BiologicalCatalogue.target(target);
        if(entry==null || !Visors.active(p,APP))return;
        var rule=BiologicalCatalogue.acquisition(entry);
        var level=(ServerLevel)p.level();
        if(!rule.events().contains(action) || !level.hasChunkAt(pos) || BiologicalCatalogue.known(level,p.getUUID(),entry)
                || !rule.requirement().isEmpty() && !Visors.researched(p,rule.requirement()))return;
        try(var scope=AccessPolicy.inspection(p)){
            if(!AccessPolicy.allowed(level,pos,p.getUUID()) || !Visors.consume(p,entry.fe()))return;
            if(BiologicalCatalogue.discover(level,p.getUUID(),entry)){
                if(Visors.hud(p,APP))WearPacket.send(p,"profile",target);
                net.sprocketgames.mainframe.manufacturing.MaterialRouteSync.resend(p);
            }
        }
    }
}
