package net.sprocketgames.mainframe.hardware;

import com.google.gson.*;
import com.mojang.logging.LogUtils;
import java.util.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.*;

public final class MiningCatalogue {
    public record Resource(String item,int miningDifficulty,int vramMb,int signatureSizeMb,int synthesisDifficulty,boolean available,boolean legacy){
        public boolean mineable(){return available && !legacy;}
        public int miningSteps(){return miningDifficulty*20;}
        public int synthesisSteps(){return synthesisDifficulty*20;}
    }
    private static Map<String,Resource> recipes=Map.of();
    private static Map<String,String> names=Map.of();
    public static Map<String,Resource> resources(){return recipes;}
    static String displayName(String id){return names.getOrDefault(id,id);}
    public static boolean matches(Resource r,String query){
        return r.mineable() && (r.item().contains(query) || names.getOrDefault(r.item(),"").contains(query));
    }
    static void install(){
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->refresh(e.getServer()));
        NeoForge.EVENT_BUS.addListener((OnDatapackSyncEvent e)->{
            if(e.getPlayer()==null)refresh(e.getPlayerList().getServer());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{recipes=Map.of();names=Map.of();});
    }
    private static int number(JsonObject row,String key){
        var value=row.getAsJsonPrimitive(key);
        if(!value.isNumber())throw new IllegalArgumentException(key+" must be a positive integer");
        int n=value.getAsBigDecimal().intValueExact();
        if(n<=0 || n>Integer.MAX_VALUE/20)throw new IllegalArgumentException("Invalid "+key);
        return n;
    }
    public static void refresh(MinecraftServer server){
        try(var input=server.getResourceManager().open(MiningPlatform.id("mainframe:mining/resources.json"))){
            byte[] bytes=input.readNBytes(2_000_001);
            if(bytes.length>2_000_000)throw new IllegalArgumentException("Mining catalogue exceeds 2 MB");
            var array=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("resources");
            if(array.size()>4096)throw new IllegalArgumentException("Mining catalogue exceeds 4096 entries");
            var next=new TreeMap<String,Resource>();
            var displayNames=new HashMap<String,String>();
            for(var entry:array){
                var row=entry.getAsJsonObject();
                String item=row.get("item").getAsString();
                if(item.length()>256 || !MiningPlatform.id(item).toString().equals(item))throw new IllegalArgumentException("Invalid item ID "+item);
                var type=MiningPlatform.item(item);
                boolean installed=type.isPresent() && !item.equals("minecraft:air");
                if(installed)displayNames.put(item,type.get().getDefaultInstance().getHoverName().getString().toLowerCase(Locale.ROOT));
                if(!installed)LogUtils.getLogger().warn("Mining target {} is unavailable",item);
                var recipe=new Resource(item,number(row,"mining_difficulty"),number(row,"vram_mb"),
                        number(row,"signature_size_mb"),number(row,"synthesis_difficulty"),installed,
                        row.has("legacy") && row.get("legacy").getAsBoolean());
                if(next.putIfAbsent(item,recipe)!=null)throw new IllegalArgumentException("Duplicate mining target "+item);
            }
            recipes=Collections.unmodifiableMap(next);
            names=Map.copyOf(displayNames);
        }catch(Exception e){LogUtils.getLogger().error("Cannot load mainframe:mining/resources.json. Keeping the previous mining catalogue.",e);}
    }
}
