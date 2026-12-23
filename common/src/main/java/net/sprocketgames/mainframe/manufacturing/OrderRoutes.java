package net.sprocketgames.mainframe.manufacturing;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue.Row;

/** Route policy is compiled from the same catalogue snapshot as the order planner. */
final class OrderRoutes {
    enum Rank { PREFERRED, NORMAL, MANUAL_ONLY }

    private static final TagKey<Item> INTERMEDIATES=NativeMachine.fabricationTag("mainframe:manufacturing_intermediates");
    private static final List<TagKey<Item>> EQUIPMENT=tags("c:tools","c:armors","c:armours","minecraft:swords",
            "minecraft:pickaxes","minecraft:axes","minecraft:shovels","minecraft:hoes","minecraft:head_armor",
            "minecraft:chest_armor","minecraft:leg_armor","minecraft:foot_armor");
    private static List<TagKey<Item>> tags(String... ids){
        return Arrays.stream(ids).map(NativeMachine::fabricationTag).toList();
    }

    private static final java.util.regex.Pattern RECYCLING=java.util.regex.Pattern.compile(
            "(?:^|[/:_.-])(?:recycle|recycled|recycling|salvage|salvaging|scrapping|dismantling)(?:$|[/:_.-])");
    private record Conversion(String from,String to) {}
    private record Rule(String recipe,String machine,String stage,Predicate<String> input,Predicate<String> output,Rank rank){
        boolean matches(Row row,String id,List<String> inputs){
            return (recipe.isEmpty() || recipe.equals(id)) && (machine.isEmpty() || machine.equals(row.machine()))
                    && (stage.isEmpty() || stage.equals(row.stage())) && output.test(row.output())
                    && inputs.stream().anyMatch(input);
        }
    }
    record Policy(List<Rule> rules,List<Predicate<String>> supplied) {}

    private final Map<Row,Rank> ranks=new HashMap<>();
    private final Set<String> automatic=new HashSet<>();

    OrderRoutes(ServerLevel world,List<Row> rows){this(world,rows,load(world));}

    OrderRoutes(ServerLevel world,List<Row> rows,List<Policy> policies){
        var conversions=new HashSet<Conversion>();
        var inputs=new HashMap<Row,List<String>>();
        for(var row:rows){
            var ids=row.input().isEmpty()?row.ingredients().stream().flatMap(i->i.items().stream()).distinct().toList()
                    :List.of(row.input());
            inputs.put(row,ids);
            if(row.ingredients().size()<=1)
                for(var id:ids)conversions.add(new Conversion(id,row.output()));
        }
        var equipment=new HashMap<String,Boolean>();
        var rules=policies.stream().flatMap(p->p.rules.stream()).toList();
        var supplied=policies.stream().flatMap(p->p.supplied.stream()).toList();
        for(var row:rows){
            String output=row.output();
            var ids=inputs.get(row);
            boolean equipmentInput=ids.stream().anyMatch(id->equipment.computeIfAbsent(id,OrderRoutes::equipment));
            boolean reversible=row.ingredients().size()<=1 && ids.stream()
                    .anyMatch(id->conversions.contains(new Conversion(output,id)));
            String id=row.recipeId();
            if(equipmentInput || reversible || RECYCLING.matcher(id).find()){
                ranks.put(row,Rank.MANUAL_ONLY);
                continue;
            }
            Rank rank=Rank.NORMAL;
            for(var rule:rules)if(rule.matches(row,id,ids))rank=rule.rank;
            ranks.put(row,rank);
            if(rank!=Rank.MANUAL_ONLY && NativeMachine.itemStack(output).is(INTERMEDIATES)
                    && supplied.stream().noneMatch(test->test.test(output)))automatic.add(output);
        }
    }

    Rank rank(Row row){return ranks.getOrDefault(row,Rank.MANUAL_ONLY);}
    boolean external(String output){return !automatic.contains(output);}

    private static boolean equipment(String id){
        ItemStack stack=NativeMachine.itemStack(id);
        return stack.isEmpty() || stack.isDamageableItem() || stack.getMaxStackSize()==1 || EQUIPMENT.stream().anyMatch(stack::is);
    }
    private static List<Policy> load(ServerLevel world){
        var policies=new ArrayList<Policy>();
        world.getServer().getResourceManager().listResources("manufacturing_orders",id->id.getPath().endsWith(".json"))
                .entrySet().stream().sorted(Comparator.comparing(entry->entry.getKey().toString())).forEach(entry->{
                    try(var reader=entry.getValue().openAsReader()){
                        policies.add(parse(JsonParser.parseReader(reader).getAsJsonObject()));
                    }catch(java.io.IOException | RuntimeException invalid){
                        LogUtils.getLogger().warn("Ignoring invalid manufacturing order rules {}",entry.getKey(),invalid);
                    }
                });
        return policies;
    }

    static Policy parse(JsonObject json){
        if(!Set.of("rules","supply_manually").containsAll(json.keySet()))
            throw new IllegalArgumentException("Unknown manufacturing order setting");
        var supplied=new ArrayList<Predicate<String>>();
        if(json.has("supply_manually"))for(var item:json.getAsJsonArray("supply_manually"))supplied.add(match(text(item)));
        var rules=new ArrayList<Rule>();
        if(json.has("rules"))for(var entry:json.getAsJsonArray("rules")){
            var row=entry.getAsJsonObject();
            if(row.size()<2 || !Set.of("rank","recipe","machine","stage","input","output").containsAll(row.keySet()))
                throw new IllegalArgumentException("Expected rank and at least one route selector");
            Rank rank=Rank.valueOf(text(row.get("rank")).toUpperCase(Locale.ROOT));
            String recipe=field(row,"recipe");
            if(!recipe.isEmpty())validateId(recipe);
            rules.add(new Rule(recipe,field(row,"machine"),field(row,"stage"),match(field(row,"input")),
                    match(field(row,"output")),rank));
        }
        return new Policy(List.copyOf(rules),List.copyOf(supplied));
    }

    private static String field(JsonObject row,String name){return row.has(name)?text(row.get(name)):"";}
    private static String text(JsonElement value){
        if(value==null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank())
            throw new IllegalArgumentException("Expected a non-empty string");
        return value.getAsString();
    }
    private static void validateId(String id){
        if(!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))throw new IllegalArgumentException("Invalid resource ID "+id);
    }
    private static Predicate<String> match(String selector){
        if(selector.isEmpty())return id->true;
        boolean tag=selector.startsWith("#");
        String id=tag?selector.substring(1):selector;
        validateId(id);
        if(!tag)return id::equals;
        var key=NativeMachine.fabricationTag(id);
        return item->NativeMachine.itemStack(item).is(key);
    }
}
