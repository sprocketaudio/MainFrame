package net.sprocketgames.mainframe.hardware;

import com.mojang.serialization.Codec;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;

public abstract class BiologicalScanner extends Item {
    public static final int CAPACITY=32000;
    private static final DeferredRegister<DataComponentType<?>> TYPES=DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,"mainframe");
    public static final Supplier<DataComponentType<Integer>> ENERGY=TYPES.register("scanner_energy",
            ()->DataComponentType.<Integer>builder().persistent(Codec.intRange(0,CAPACITY))
                    .networkSynchronized(ByteBufCodecs.VAR_INT).build());
    private record Aim(ServerLevel world,Object target,BiologicalCatalogue.Organism organism,boolean mature) {}
    private static final Map<ServerPlayer,Aim> sessions=new WeakHashMap<>();

    public BiologicalScanner(Properties properties){super(properties.stacksTo(1));}
    @Override public int getUseDuration(ItemStack stack,LivingEntity user){return 72000;}
    @Override public boolean isBarVisible(ItemStack stack){return true;}
    @Override public int getBarWidth(ItemStack stack){return Math.round(13f*stack.getOrDefault(ENERGY.get(),0)/CAPACITY);}
    @Override public int getBarColor(ItemStack stack){return 0xb987ff;}

    @Override
    public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context) {
        var player=context.getPlayer();
        if(player==null || !player.isShiftKeyDown() || !(context.getLevel().getBlockEntity(context.getClickedPos())
                instanceof net.sprocketgames.mainframe.hardware.power.PowerNode battery))
            return net.minecraft.world.InteractionResult.PASS;
        if(player instanceof ServerPlayer serverPlayer){
            try(var access=AccessPolicy.interaction(serverPlayer)){
                var stack=context.getItemInHand();
                int stored=stack.getOrDefault(ENERGY.get(),0);
                int added=battery.chargeScanner(player.getUUID(),CAPACITY-stored);
                if(added>0)stack.set(ENERGY.get(),stored+added);
                PlayerFeedback.actionBar(serverPlayer,"mainframe.scan.charge",stored+added,CAPACITY);
            }
        }
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

    public static void install(IEventBus bus){
        TYPES.register(bus);
        NeoForge.EVENT_BUS.addListener((LivingEntityUseItemEvent.Tick event)->{
            if(event.getEntity() instanceof ServerPlayer player && event.getItem().getItem() instanceof BiologicalScanner)
                scan(player,event.getItem(),72001-event.getDuration());
        });
        NeoForge.EVENT_BUS.addListener((LivingEntityUseItemEvent.Stop event)->{
            if(event.getEntity() instanceof ServerPlayer player && sessions.remove(player)!=null)
                PlayerFeedback.actionBar(player,"mainframe.scan.interrupted");
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent event)->sessions.clear());
    }

    private static Aim aim(ServerPlayer player){
        var world=(ServerLevel)player.level();
        var eye=player.getEyePosition();
        double reach=Math.min(6,player.blockInteractionRange());
        var end=eye.add(player.getViewVector(1).scale(reach));
        var box=new AABB(eye,end).inflate(0.5);
        for(int x=(int)Math.floor(box.minX)>>4;x<=((int)Math.floor(box.maxX)>>4);x++)
            for(int z=(int)Math.floor(box.minZ)>>4;z<=((int)Math.floor(box.maxZ)>>4);z++)
                if(!world.hasChunk(x,z))return null;
        var hit=player.pick(reach,1,false);
        double distance=eye.distanceToSqr(hit.getLocation());
        LivingEntity nearest=null;
        for(var mob:world.getEntitiesOfClass(LivingEntity.class,box,e->e!=player && e.isAlive() && !e.isSpectator())){
            var point=mob.getBoundingBox().inflate(0.05).clip(eye,end);
            if(point.isPresent() && eye.distanceToSqr(point.get())<distance){
                nearest=mob;
                distance=eye.distanceToSqr(point.get());
            }
        }
        if(nearest!=null){
            if(!AccessPolicy.allowed(world,nearest.blockPosition(),player.getUUID()))return null;
            var def=BiologicalCatalogue.target("entity/"+BuiltInRegistries.ENTITY_TYPE.getKey(nearest.getType()));
            return def==null?null:new Aim(world,nearest.getUUID(),def,!nearest.isBaby());
        }
        if(!(hit instanceof BlockHitResult block) || hit.getType()!=HitResult.Type.BLOCK)return null;
        BlockPos pos=block.getBlockPos();
        if(!AccessPolicy.allowed(world,pos,player.getUUID()))return null;
        var state=world.getBlockState(pos);
        var def=BiologicalCatalogue.target("block/"+BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        return def==null?null:new Aim(world,pos,def,state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state));
    }

    private static void scan(ServerPlayer player,ItemStack stack,int ticks){
        Aim aim;
        try(var access=AccessPolicy.inspection(player)){aim=aim(player);}
        var previous=sessions.get(player);
        if(previous!=null && !previous.equals(aim)){stop(player,"interrupted");return;}
        if(aim==null){stop(player,"invalid");return;}
        var species=aim.organism();
        if(species.mature() && !aim.mature()){stop(player,"immature");return;}
        var world=aim.world();
        var actor=player.getUUID();
        boolean known=BiologicalCatalogue.known(world,actor,species);
        if(!known){
            int energy=stack.getOrDefault(ENERGY.get(),0);
            if(!player.isCreative() && energy<species.fe()){stop(player,"power",energy,species.fe());return;}
            if(ticks<species.ticks()){
                sessions.put(player,aim);
                PlayerFeedback.actionBar(player,"mainframe.scan.progress",100*ticks/species.ticks());
                return;
            }
            if(!BiologicalCatalogue.discover(world,actor,species)){stop(player,"interrupted");return;}
            if(!player.isCreative())stack.set(ENERGY.get(),energy-species.fe());
        }
        var family=species.definition().family();
        var products=Component.empty();
        for(var recipe:species.recipes()){
            if(MaterialCatalogue.concealed(world,actor,recipe.product().item())
                    || !recipe.input().isEmpty() && MaterialCatalogue.concealed(world,actor,recipe.input()))continue;
            if(!products.getSiblings().isEmpty())products.append(", ");
            products.append(new ItemStack(MiningPlatform.item(recipe.product().item()).orElseThrow()).getHoverName());
        }
        var name=Component.translatable("mainframe.family."+family.id().replace(':','.').replace('/','.'));
        player.sendSystemMessage(Component.translatable("mainframe.scan.details",name,family.side(),family.height(),
                family.ramMb(),family.work(),family.fluidMb(),products));
        stop(player,known?"known":"complete",name);
    }

    private static void stop(ServerPlayer player,String key,Object... args){
        sessions.remove(player);
        player.stopUsingItem();
        PlayerFeedback.actionBar(player,"mainframe.scan."+key,args);
    }
}
