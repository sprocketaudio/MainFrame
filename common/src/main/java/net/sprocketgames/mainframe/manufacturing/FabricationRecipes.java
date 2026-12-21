package net.sprocketgames.mainframe.manufacturing;

import net.sprocketgames.mainframe.hardware.DiscoveryRules;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** The resolved server catalogue is replaced when production resources are reloaded. */
public final class FabricationRecipes {
    public record Ingredient(List<String> items,int count) {
        boolean accepts(ItemStack stack){return !stack.isEmpty() && items.contains(MachineEntity.item(stack));}
    }
    public record Recipe(String id,String machine,List<Ingredient> ingredients,String output,int count,int work,int minMips,String fingerprint) {
        Recipe(String id,String machine,List<Ingredient> ingredients,String output,int count,int work){
            this(id,machine,ingredients,output,count,work,0);
        }
        Recipe(String id,String machine,List<Ingredient> ingredients,String output,int count,int work,int minMips){
            this(id,machine,ingredients,output,count,work,minMips,java.util.UUID.nameUUIDFromBytes(
                    String.join("\n",id,machine,ingredients.toString(),output,Integer.toString(count),Integer.toString(work),Integer.toString(minMips))
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString());
        }
        public ItemStack result(){return NativeMachine.itemStack(output).copyWithCount(count);}
        long batchTarget(long target){return net.sprocketgames.mainframe.core.ProductionWork.batchTarget(target,count);}
        String waiting(java.util.function.IntUnaryOperator compatibleCount,int outputRoom){
            for(int index=0;index<ingredients.size();index++)
                if(compatibleCount.applyAsInt(index)<ingredients.get(index).count())return "Missing input";
            return outputRoom<count?"Output full":null;
        }
    }

    private static Map<String,Recipe> recipes;
    private static final Map<String,java.util.Set<String>> acceptedIngredients=new HashMap<>();
    private FabricationRecipes(){}
    private static final java.util.Map<String,DiscoveryRules> rules=new java.util.HashMap<>();
    static DiscoveryRules rules(String key){return rules.get(key);}
    static void clear(){recipes=null;rules.clear();acceptedIngredients.clear();}
    static boolean acceptsIngredient(ServerLevel level,String machine,ItemStack stack){
        var catalogue=all(level);
        return acceptedIngredients.computeIfAbsent(machine,key->catalogue.values().stream()
                .filter(r->r.machine().equals(key)).flatMap(r->r.ingredients().stream()).flatMap(i->i.items().stream())
                .collect(java.util.stream.Collectors.toUnmodifiableSet())).contains(MachineEntity.item(stack));
    }
    public static Recipe get(ServerLevel level,String machine,String id){
        var recipe=all(level).get(id);
        return recipe!=null && recipe.machine().equals(machine)?recipe:null;
    }
    public static Map<String,Recipe> all(ServerLevel level){
        if(recipes!=null)return recipes;
        var loaded=new TreeMap<String,Recipe>();
        var tags=new HashMap<String,List<String>>();
        level.getServer().getResourceManager().listResources("fabrication",id->id.getPath().endsWith(".json"))
                .entrySet().stream().sorted(Map.Entry.comparingByKey()).limit(4096).forEach(entry->{
            var location=entry.getKey();
            String path=location.getPath();
            String id=location.getNamespace()+":"+path.substring("fabrication/".length(),path.length()-5);
            try(var reader=entry.getValue().openAsReader()){
                JsonObject row=JsonParser.parseReader(reader).getAsJsonObject();
                if(!DiscoveryRules.enabled(row))return;
                var rule=DiscoveryRules.read(row);
                String machine=row.get("machine").getAsString();
                if(!MachineKind.isFabrication(machine) || id.length()>256)throw new IllegalArgumentException("Invalid machine or recipe ID");
                var entries=row.getAsJsonArray("ingredients");
                if(entries.isEmpty() || entries.size()>3)throw new IllegalArgumentException("Expected one to three ingredients");
                var ingredients=new ArrayList<Ingredient>();
                for(var element:entries){
                    var input=element.getAsJsonObject();
                    if(input.has("item")==input.has("tag"))throw new IllegalArgumentException("Expected one item or tag");
                    int count=number(input,"count",64);
                    List<String> candidates=input.has("item")?List.of(input.get("item").getAsString()):
                            tags.computeIfAbsent(input.get("tag").getAsString(),FabricationRecipes::items);
                    if(candidates.isEmpty() || candidates.size()>128)throw new IllegalArgumentException("Invalid ingredient tag size");
                    candidates.forEach(item->validateStack(item,count));
                    ingredients.add(new Ingredient(candidates,count));
                }
                var result=row.getAsJsonObject("result");
                String output=result.get("item").getAsString();
                int count=number(result,"count",64);
                validateStack(output,count);
                var definition=new Recipe(id,machine,List.copyOf(ingredients),output,count,number(row,"work",1_000_000),optionalNumber(row,"min_mips",4096));
                if(ingredients.stream().flatMap(input->input.items().stream()).mapToInt(String::length).sum()>24000)
                    throw new IllegalArgumentException("Ingredient alternatives exceed sync limits");
                loaded.put(id,definition);
                rules.put(id,rule);
            }catch(java.io.IOException | RuntimeException invalid){
                LogUtils.getLogger().warn("Ignoring invalid fabrication recipe {}",id,invalid);
            }
        });
        return recipes=java.util.Collections.unmodifiableMap(loaded);
    }
    private static List<String> items(String id){
        var key=NativeMachine.fabricationTag(id);
        return BuiltInRegistries.ITEM.stream().filter(item->item.getDefaultInstance().is(key))
                .map(item->BuiltInRegistries.ITEM.getKey(item).toString()).sorted().toList();
    }
    private static void validateStack(String item,int count){
        var stack=NativeMachine.itemStack(item);
        if(item.length()>256 || stack.isEmpty() || count>stack.getMaxStackSize())
            throw new IllegalArgumentException("Invalid stack "+item);
    }
    private static int optionalNumber(JsonObject object,String key,int max){
        return object.has(key)?number(object,key,max):0;
    }
    private static int number(JsonObject object,String key,int max){
        var value=object.getAsJsonPrimitive(key);
        if(!value.isNumber())throw new IllegalArgumentException(key+" must be an integer");
        int n=value.getAsBigDecimal().intValueExact();
        if(n<1 || n>max)throw new IllegalArgumentException("Invalid "+key);
        return n;
    }
}
