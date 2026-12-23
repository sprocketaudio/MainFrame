package net.sprocketgames.mainframe.wear;

import com.mojang.serialization.Codec;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.hardware.BiologicalCatalogue;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;
import net.sprocketgames.mainframe.software.Software;
import net.sprocketgames.mainframe.terminal.StationPlatform;

public final class Visors {
    private Visors(){}
    public static final int RAM=512, STORAGE=1024, BATTERY=400000;
    static final DeferredRegister.Items ITEMS=DeferredRegister.createItems("mainframe");
    private static final DeferredRegister<DataComponentType<?>> TYPES=DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,"mainframe");
    static final Supplier<DataComponentType<Integer>> ENERGY=TYPES.register("visor_energy",
            ()->DataComponentType.<Integer>builder().persistent(Codec.intRange(0,BATTERY))
                    .networkSynchronized(ByteBufCodecs.VAR_INT).build());
    private static final Supplier<Item> BASIC=NativeVisor.register("optical_visor");

    public static Item basic(){return BASIC.get();}
    public static boolean isVisor(ItemStack item){return item.is(basic());}
    public static int capacity(ItemStack item){return isVisor(item)?BATTERY:0;}
    public static final int NAME_LIMIT=48;
    public static String customName(ItemStack item){
        var name=item.get(DataComponents.CUSTOM_NAME);
        return name==null?"":name.getString(NAME_LIMIT);
    }
    static void rename(ItemStack item,String name){
        name=name.strip();
        if(name.length()>NAME_LIMIT || name.codePoints().anyMatch(c->Character.isISOControl(c) || c==167))return;
        if(name.isEmpty())item.remove(DataComponents.CUSTOM_NAME);
        else item.set(DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal(name));
    }
    public static int battery(ItemStack item){return Math.clamp(item.getOrDefault(ENERGY.get(),0),0,capacity(item));}
    public static int charge(ItemStack item,int energy){
        int stored=battery(item),add=Math.clamp(energy,0,capacity(item)-stored);
        if(add>0)item.set(ENERGY.get(),stored+add);
        return add;
    }
    static String read(ItemStack stack,String key){return StationPlatform.text(stack,"mf_visor_"+key);}
    static void write(ItemStack stack,String key,String value){
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.putString("mf_visor_"+key,value));
    }
    public static UUID identity(ItemStack item){
        if(!isVisor(item))return null;
        try{return UUID.fromString(read(item,"id"));}
        catch(IllegalArgumentException ex){
            UUID next=UUID.randomUUID();write(item,"id",next.toString());return next;
        }
    }
    public static boolean authorise(ItemStack item,ServerPlayer player){
        if(!isVisor(item) || player==null || player.isSpectator())return false;
        String owner=read(item,"owner"),actor=player.getStringUUID();
        if(owner.isBlank()){identity(item);write(item,"owner",actor);return true;}
        return owner.equals(actor);
    }
    static boolean overlayOnly(String id){
        return switch(id){
            case StructuralScan.APP,"motion_tracking","trajectory_prediction"->true;
            default->false;
        };
    }
    static Set<String> list(ItemStack item,String key){
        String value=read(item,key);
        var ids=new LinkedHashSet<String>();
        if(value.isEmpty())return ids;
        for(String id:value.split(",")){
            if(!id.isEmpty() && !(key.equals("hidden") && overlayOnly(id)))ids.add(id);
        }
        return ids;
    }
    public static Set<String> installed(ItemStack item){return list(item,"apps");}
    static int usage(Collection<String> ids,boolean memory){
        long used=0;
        for(String id:ids){
            var app=Software.app(id);
            if(app==null)return Integer.MAX_VALUE;
            used+=memory?app.ram():app.storage();
        }
        return (int)Math.min(used,Integer.MAX_VALUE);
    }
    public static int availableRam(ItemStack item){
        return isVisor(item)?Math.max(0,RAM-usage(running(item),true)):0;
    }
    public static boolean install(ItemStack item,String id){
        if(!isVisor(item) || Software.app(id)==null)return false;
        var ids=installed(item);
        if(!ids.add(id) || usage(ids,false)>STORAGE)return false;
        // Seed a new visor once. An empty saved list can mean the owner enabled everything.
        var data=item.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        if(!data.contains("mf_visor_apps") && !data.contains("mf_visor_off"))
            write(item,"off",String.join(",",FieldNotes.DEFAULT_OFF));
        write(item,"apps",String.join(",",ids));
        return true;
    }
    public static boolean uninstall(ItemStack item,String id){
        if(!isVisor(item) || !installed(item).contains(id))return false;
        for(String key:List.of("apps","running","hidden")){
            var ids=list(item,key);
            if(ids.remove(id))write(item,key,String.join(",",ids));
        }
        return true;
    }
    static void toggle(ServerPlayer player,ItemStack item,String id,String key){
        if(!installed(item).contains(id) || key.equals("hidden") && overlayOnly(id))return;
        var ids=list(item,key);
        if(!ids.remove(id)){
            if(Software.app(id)==null)return;
            ids.add(id);
            if(key.equals("running")){
                if(battery(item)==0){PlayerFeedback.actionBar(player,"mainframe.visor.depleted");return;}
                if(usage(ids,true)>RAM){PlayerFeedback.actionBar(player,"mainframe.visor.memory");return;}
            }
        }
        write(item,key,String.join(",",ids));
    }
    public static ItemStack equipped(ServerPlayer player){
        if(!player.isAlive() || player.isSpectator())return ItemStack.EMPTY;
        var helmet=player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
        if(isVisor(helmet))return authorise(helmet,player)?helmet:ItemStack.EMPTY;
        var accessory=Accessory.find(player);
        return isVisor(accessory) && authorise(accessory,player)?accessory:ItemStack.EMPTY;
    }
    public static UUID device(ServerPlayer player){return identity(equipped(player));}
    public static String surveyChoice(ServerPlayer player,String dimension){
        return NativeVisor.data(player.getPersistentData(),"mf_field_survey_"+dimension);
    }
    public static void surveyChoice(ServerPlayer player,String dimension,String ore){
        player.getPersistentData().putString("mf_field_survey_"+dimension,ore);
    }
    public static boolean active(ServerPlayer player,String id){
        return running(equipped(player)).contains(id);
    }
    static Set<String> running(ItemStack item){
        if(item.isEmpty() || battery(item)==0)return Set.of();
        var ids=list(item,"running");
        ids.retainAll(installed(item));
        ids.removeIf(id->Software.app(id)==null);
        if(usage(ids,true)>RAM)return Set.of();
        return ids;
    }
    public static boolean hud(ServerPlayer p,String id){return active(p,id) && !list(equipped(p),"hidden").contains(id);}
    public static boolean spend(ServerPlayer player,int amount){return consume(player,amount);}
    public static boolean consume(ServerPlayer player,int amount){
        ItemStack item=equipped(player);
        if(item.isEmpty() || amount<0 || battery(item)<amount)return false;
        item.set(ENERGY.get(),battery(item)-amount);
        return true;
    }
    public static boolean enabled(ServerPlayer p,String key){return !list(equipped(p),"off").contains(key);}
    private static final Map<net.minecraft.world.entity.EntityType<?>,java.util.function.Function<net.minecraft.world.entity.LivingEntity,String>> observations=new java.util.concurrent.ConcurrentHashMap<>();
    public static void registerObservation(net.minecraft.world.entity.EntityType<?> type,java.util.function.Function<net.minecraft.world.entity.LivingEntity,String> detail){
        observations.put(type,detail);
    }
    static String extraObservation(net.minecraft.world.entity.LivingEntity creature){
        var detail=observations.get(creature.getType());
        return detail==null?"":"   "+detail.apply(creature);
    }
    public static boolean researched(ServerPlayer player,String profile){
        return BiologicalCatalogue.organisms().stream().anyMatch(o->(o.id().equals(profile) || o.target().equals(profile)
                || o.id().endsWith("/"+profile)) && BiologicalCatalogue.known((ServerLevel)player.level(),player.getUUID(),o));
    }
    public static void sync(ServerPlayer player,ItemStack item,UUID library,boolean restore){
        if(authorise(item,player) && library!=null)FieldNotes.sync(player,item,library,restore);
    }
    public static void install(IEventBus bus){
        TYPES.register(bus);
        ITEMS.register(bus);
        NativeVisor.energy(bus);
        WearPacket.register(bus);
        Profiles.install(bus);
        FieldNotes.register();
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e)->{
            if(!(e.getEntity() instanceof ServerPlayer p))return;
            if(p.tickCount%5!=0){
                FieldNotes.checkScan(p);
                return;
            }
            var item=equipped(p);
            var ids=running(item);
            if(!ids.isEmpty() && p.tickCount%20==0){
                long bill=0;
                for(String id:ids)bill+=Software.app(id).power();
                int remaining=(int)Math.max(0,battery(item)-bill);
                item.set(ENERGY.get(),remaining);
                if(remaining==0){
                    PlayerFeedback.actionBar(p,"mainframe.visor.depleted");
                    ids=Set.of();
                }
            }
            FieldNotes.tick(p,item,ids);
        });
    }
}
