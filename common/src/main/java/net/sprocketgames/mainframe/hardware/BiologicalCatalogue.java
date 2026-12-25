package net.sprocketgames.mainframe.hardware;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.BioSimulation.Family;
import net.sprocketgames.mainframe.core.BioSimulation.Product;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;
import static net.sprocketgames.mainframe.hardware.MaterialCatalogue.*;

public final class BiologicalCatalogue {
    private BiologicalCatalogue() {}
    public record Acquisition(Set<String> events,String requirement){}
    private static Map<String,Acquisition> requirements=Map.of();
    public static Acquisition acquisition(Organism entry){return requirements.get(entry.id());}
    public record Definition(Family family,String sprite,String environment,String fluid) {}
    public record Recipe(Product product,int work,String input,int inputCount) {}
    public record Organism(String id,Definition definition,String target,boolean mature,int ticks,int fe,
                           float scale,float dx,float dy,float dz,boolean hidden,List<Recipe> recipes) {}
    public record Display(String target,boolean known,Recipe recipe,String sprite) {}
    static boolean listed(boolean secret,boolean scanned){return scanned || !secret;}
    public static List<Display> visible(ServerLevel world,UUID viewer){
        var rows=new ArrayList<Display>();
        for(var species:organisms()){
            boolean discovered=known(world,viewer,species);
            if(!listed(species.hidden(),discovered))continue;
            for(var recipe:species.recipes()){
                if(MaterialCatalogue.concealed(world,viewer,recipe.product().item())
                        || !recipe.input().isEmpty() && MaterialCatalogue.concealed(world,viewer,recipe.input()))continue;
                rows.add(new Display(species.target(),discovered,recipe,species.definition().sprite()));
                if(rows.size()==8192)return List.copyOf(rows);
            }
        }
        return List.copyOf(rows);
    }
    private static Map<String,Organism> byTarget=Map.of();
    private static Map<String,List<Organism>> byFamily=Map.of();
    static void clear(){byTarget=Map.of();byFamily=Map.of();}
    static Collection<Organism> members(String family){
        return family.isEmpty()?organisms():byFamily.getOrDefault(family,List.of());
    }
    static java.util.function.Predicate<Organism> discoveries(ServerLevel world,UUID actor){
        var state=MaterialWorldState.at(world);
        var personal=state.completedProductions(new MaterialResearch.Scope(actor,false));
        var shared=state.completedProductions(MaterialResearch.scope(actor));
        return o->personal.contains(o.id()) || shared.contains(o.id());
    }
    public static Collection<Organism> organisms(){return byTarget.values();}
    public static Organism target(String target){return byTarget.get(target);}

    static void refresh(ServerLevel world){
        var families=definitions(world,"biology/families","bio_family",(id,row)->{
            var family=new Family(id,number(row,"side",20,1),number(row,"height",12,1),
                    number(row,"ram_mb",65536,1),number(row,"work",10000000,1),number(row,"fluid_mb",64000,1),
                    number(row,"signature_mb",1024,1),number(row,"bonus_percent",100,0),number(row,"bonus_cap",100,0));
            String environment=identifier(row.get("environment").getAsString());
            if(BuiltInRegistries.BLOCK.getOptional(MiningPlatform.id(environment)).isEmpty())
                throw new IllegalArgumentException("Missing habitat block "+environment);
            String fluid=identifier(row.get("fluid").getAsString());
            if(fluid.equals("minecraft:empty") || BuiltInRegistries.FLUID.getOptional(MiningPlatform.id(fluid)).isEmpty())
                throw new IllegalArgumentException("Missing simulation fluid "+fluid);
            return new Definition(family,identifier(row.get("sprite").getAsString()),environment,fluid);
        });
        var rules=new HashMap<String,Acquisition>();
        var entries=definitions(world,"biology/organisms","organism",(id,row)->{
            if(row.has("excluded") && row.get("excluded").getAsBoolean())return null;
            var definition=Objects.requireNonNull(families.get(row.get("family").getAsString()),"Missing biological family");
            boolean entity=row.has("entity");
            if(entity==row.has("block"))throw new IllegalArgumentException("Expected one scan target");
            String target=identifier(row.get(entity?"entity":"block").getAsString());
            var key=MiningPlatform.id(target);
            if(entity?BuiltInRegistries.ENTITY_TYPE.getOptional(key).isEmpty():BuiltInRegistries.BLOCK.getOptional(key).isEmpty())
                throw new IllegalArgumentException("Unknown scan target "+target);
            var recipes=new ArrayList<Recipe>();
            var seen=new HashSet<String>();
            for(var value:row.getAsJsonArray("products")){
                var recipe=recipe(definition.family(),id,value.getAsJsonObject());
                if(!seen.add(recipe.product().item()) || recipes.size()>=32)throw new IllegalArgumentException("Invalid product list");
                recipes.add(recipe);
            }
            float scale=row.has("scale")?row.get("scale").getAsFloat():1;
            if(!(scale>0 && scale<=8))throw new IllegalArgumentException("Invalid scale");
            var events=new LinkedHashSet<String>();
            if(row.has("acquisition")){
                for(var event:row.getAsJsonArray("acquisition")){
                    String action=event.getAsString();
                    if(!Set.of("harvest","milk","shear","defeat","assist").contains(action))
                        throw new IllegalArgumentException("Unknown profile condition "+action);
                    events.add(action);
                }
            }else if(entity){
                events.add("defeat");
                switch(target){
                    case "minecraft:cow","minecraft:mooshroom","minecraft:goat"->events.add("milk");
                    case "minecraft:sheep"->events.add("shear");
                    case "minecraft:wither","minecraft:ender_dragon"->events.add("assist");
                }
            }else events.add("harvest");
            rules.put(id,new Acquisition(Collections.unmodifiableSet(events),row.has("requires_profile")?identifier(row.get("requires_profile").getAsString()):""));
            return new Organism(id,definition,(entity?"entity/":"block/")+target,row.has("mature") && row.get("mature").getAsBoolean(),
                    number(row,"scan_ticks",1200,1),number(row,"scan_fe",32000,1),scale,
                    offset(row,"offset_x"),offset(row,"offset_y"),offset(row,"offset_z"),
                    row.has("hide_until_scanned") && row.get("hide_until_scanned").getAsBoolean(),List.copyOf(recipes));
        });
        var unique=new TreeMap<String,Organism>();
        var duplicates=new HashSet<String>();
        for(var entry:entries.values())if(entry!=null && unique.putIfAbsent(entry.target(),entry)!=null)duplicates.add(entry.target());
        for(var target:duplicates){
            unique.remove(target);
            LogUtils.getLogger().error("Conflicting biological scan target {}",target);
        }
        requirements=Map.copyOf(rules);
        byTarget=Collections.unmodifiableMap(unique);
        byFamily=organisms().stream().collect(java.util.stream.Collectors.groupingBy(
                o->o.definition().family().id(),java.util.stream.Collectors.toUnmodifiableList()));
    }

    private static float offset(JsonObject row,String key){
        float value=row.has(key)?row.get(key).getAsFloat():0;
        if(!Float.isFinite(value) || Math.abs(value)>12)throw new IllegalArgumentException("Invalid offset");
        return value;
    }

    private static Recipe recipe(Family family,String organism,JsonObject row){
        String output=requireItem(row.get("item").getAsString(),true);
        String input=row.has("input")?requireItem(row.get("input").getAsString(),true):"";
        var modules=EnumSet.noneOf(Kind.class);
        if(row.has("attachments"))for(var value:row.getAsJsonArray("attachments")){
            var kind=Arrays.stream(Kind.values()).filter(k->k.id.equals(value.getAsString())).findFirst().orElseThrow();
            if(!modules.add(kind) || !Set.of(Kind.COMPRESSION,Kind.FIELD).contains(kind))
                throw new IllegalArgumentException("Invalid biological attachment "+kind);
        }
        var product=new Product(family,organism,output,number(row,"count",64,1),number(row,"signatures",1024,1),modules);
        return new Recipe(product,number(row,"work",10000000,1),input,input.isEmpty()?0:number(row,"input_count",64,1));
    }

    public static boolean accepts(ServerLevel world,UUID actor,net.minecraft.world.item.ItemStack stack){
        if(actor==null)return false;
        String id=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return organisms().stream().anyMatch(s->s.recipes().stream().anyMatch(r->r.input().equals(id)) && known(world,actor,s));
    }
    public static MaterialCatalogue.Material route(Recipe recipe){
        var product=recipe.product();
        var modules=product.attachments().stream().map(kind->kind.id).collect(java.util.stream.Collectors.toUnmodifiableSet());
        var sim=new MaterialCatalogue.Simulation(product.family().id(),product.cost(),modules,"none",
                recipe.work(),0,product.quantity(),0);
        return new MaterialCatalogue.Material(product.organism(),null,product.family().sizeMb(),product.item(),0,false,
                sim,null,List.of(),List.of(),null);
    }
    public static Recipe unlocked(ServerLevel world,UUID actor,String output){
        if(actor==null || MaterialCatalogue.concealed(world,actor,output))return null;
        for(var entry:organisms())for(var recipe:entry.recipes())
            if(recipe.product().item().equals(output) && known(world,actor,entry)
                    && (recipe.input().isEmpty() || !MaterialCatalogue.concealed(world,actor,recipe.input())))return recipe;
        return null;
    }
    public static boolean known(ServerLevel world,UUID actor,Organism organism){
        var state=MaterialWorldState.at(world);
        return state.completedProductions(new MaterialResearch.Scope(actor,false)).contains(organism.id())
                || state.completedProductions(MaterialResearch.scope(actor)).contains(organism.id());
    }
    public static boolean discover(ServerLevel world,UUID actor,Organism organism){
        var state=MaterialWorldState.at(world);
        state.completeSynthesis(MaterialResearch.scope(actor),organism.id());
        return known(world,actor,organism);
    }
}
