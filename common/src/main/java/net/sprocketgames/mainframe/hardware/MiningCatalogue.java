package net.sprocketgames.mainframe.hardware;

import com.google.gson.*;
import com.mojang.logging.LogUtils;
import java.util.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.*;
import net.sprocketgames.mainframe.manufacturing.ManufacturingService;

public final class MiningCatalogue {
    public record Resource(String item,int miningDifficulty,int vramMb,int signatureSizeMb,int synthesisDifficulty,boolean available,boolean legacy){
        public boolean mineable(){return available && !legacy;}
        public int miningSteps(){return miningDifficulty*20;}
        public int synthesisSteps(){return synthesisDifficulty*20;}
    }
    private static Map<String,Resource> recipes=Map.of();
    private static Map<String,Resource> legacy=Map.of();
    private static Map<String,String> names=Map.of();
    private static final Set<DriveEntity> pendingDrives=Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<CpuEntity> pendingCpus=Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean ready;
    public static Map<String,Resource> resources(){return recipes;}
    public static Map<String,Resource> synthesis(){return legacy;}
    static void upgradeWhenReady(DriveEntity disk){
        if(ready)disk.upgradeSignatures();
        else pendingDrives.add(disk);
    }
    static void upgradeWhenReady(CpuEntity cpu){
        if(ready)cpu.mining.upgrade(cpu);
        else pendingCpus.add(cpu);
    }
    static void retainLegacyStock(ServerLevel world,Set<String> ids){
        var missing=new TreeMap<String,Resource>();
        for(String id:ids)if(!legacy.containsKey(id)){
            try{
                if(!id.equals("minecraft:air") && MiningPlatform.item(id).isPresent())
                    missing.put(id,new Resource(id,0,0,0,500,true,true));
            }catch(RuntimeException invalid){
                LogUtils.getLogger().warn("Cannot resolve legacy signature item {}",id);
            }
        }
        if(missing.isEmpty())return;
        MaterialWorldState.at(world).remember(missing);
        var saved=new TreeMap<>(legacy);
        saved.putAll(missing);
        legacy=Collections.unmodifiableMap(saved);
    }
    static String displayName(String id){return names.getOrDefault(id,id);}
    public static boolean matches(Resource r,String query){
        return r.mineable() && (r.item().contains(query) || names.getOrDefault(r.item(),"").contains(query));
    }
    static void install(){
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->refresh(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{
            ready=false;
            recipes=Map.of();legacy=Map.of();names=Map.of();
            pendingDrives.clear();pendingCpus.clear();
            MaterialCatalogue.clear();
            BiologicalCatalogue.clear();
        });
    }
    private static int number(JsonObject row,String key){
        var value=row.getAsJsonPrimitive(key);
        if(!value.isNumber())throw new IllegalArgumentException(key+" must be a positive integer");
        int n=value.getAsBigDecimal().intValueExact();
        if(n<=0 || n>Integer.MAX_VALUE/20)throw new IllegalArgumentException("Invalid "+key);
        return n;
    }
    public static void refresh(MinecraftServer server){
        var world=server.overworld();
        if(world==null)return;
        ManufacturingService.clearRecipes();
        MaterialCatalogue.refresh(world);
        BiologicalCatalogue.refresh(world);
        var next=new TreeMap<String,Resource>();
        var displayNames=new HashMap<String,String>();
        for(var family:MaterialCatalogue.families().values()){
            next.put(family.id(),new Resource(family.id(),family.miningWork(),family.vramMb(),family.sizeMb(),0,true,false));
            displayNames.put(family.id(),family.name().toLowerCase(Locale.ROOT));
        }
        recipes=Collections.unmodifiableMap(next);
        names=Map.copyOf(displayNames);
        var old=new TreeMap<String,Resource>();
        for(var resource:server.getResourceManager().getResourceStack(MiningPlatform.id("mainframe:mining/resources.json"))){
            try(var input=resource.open()){
                old.putAll(readLegacy(input));
            }catch(java.io.IOException | RuntimeException invalid){
                LogUtils.getLogger().error("Ignoring {} from {}: {}","mainframe:mining/resources.json",resource.sourcePackId(),invalid.toString());
            }
        }
        var state=MaterialWorldState.at(world);
        state.reconcile(MaterialCatalogue.materials(),world.getGameTime());
        state.remember(old);
        var saved=new TreeMap<>(old);
        saved.putAll(state.legacy());
        saved.replaceAll((id,entry)->new Resource(id,entry.miningDifficulty(),entry.vramMb(),entry.signatureSizeMb(),
                entry.synthesisDifficulty(),MiningPlatform.item(id).isPresent() && !id.equals("minecraft:air"),entry.legacy()));
        legacy=Collections.unmodifiableMap(saved);
        ready=true;
        for(var disk:pendingDrives)if(!disk.isRemoved())disk.upgradeSignatures();
        for(var cpu:pendingCpus)if(!cpu.isRemoved())cpu.mining.upgrade(cpu);
        pendingDrives.clear();
        pendingCpus.clear();
    }

    private static Map<String,Resource> readLegacy(java.io.InputStream input)throws java.io.IOException{
        byte[] bytes=input.readNBytes(2_000_001);
        if(bytes.length>2_000_000)throw new IllegalArgumentException("Mining catalogue exceeds 2 MB");
        var array=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("resources");
        if(array.size()>4096)throw new IllegalArgumentException("Mining catalogue exceeds 4096 entries");
        var next=new TreeMap<String,Resource>();
        for(var entry:array){
            var row=entry.getAsJsonObject();
            String item=row.get("item").getAsString();
            if(item.length()>256 || !MiningPlatform.id(item).toString().equals(item))throw new IllegalArgumentException("Invalid item ID "+item);
            var type=MiningPlatform.item(item);
            boolean installed=type.isPresent() && !item.equals("minecraft:air");
            if(!installed)LogUtils.getLogger().warn("Mining target {} is unavailable",item);
            var recipe=new Resource(item,number(row,"mining_difficulty"),number(row,"vram_mb"),
                    number(row,"signature_size_mb"),number(row,"synthesis_difficulty"),installed,
                    row.has("legacy") && row.get("legacy").getAsBoolean());
            if(next.putIfAbsent(item,recipe)!=null)throw new IllegalArgumentException("Duplicate mining target "+item);
        }
        return next;
    }
}
