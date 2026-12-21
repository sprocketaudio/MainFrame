package net.sprocketgames.mainframe.hardware;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.util.*;
import java.util.function.BiFunction;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.SignaturePlatter;
import net.sprocketgames.mainframe.manufacturing.RecoveryRecipes;

/** The server's validated material definitions. A disabled or removed route never changes saved stock. */
public final class MaterialCatalogue {
    public record Family(String id,String name,String icon,int miningWork,int vramMb,int sizeMb,String sprite) {}
    public record Simulation(String family,int signatures,Set<String> attachments,String calibration,
                             int cpuWork,int gpuWork,int yield,int minMips) {
        public boolean meetsMinimumMips(int ratedMips){return ratedMips>=minMips;}
    }
    public record Recovery(String machine,String output,Set<String> modes,Map<String,RecoveryRecipes.RouteBatch> batches) {}
    public record Material(String id,Unlock unlock,int sizeMb,
                           String output,int synthesisWork,boolean pending,Simulation simulation,Recovery recovery,
                           List<String> oldTargets,List<String> oldStock,DiscoveryRules rules) {}
    public record Unlock(String type,int required,Set<String> items,List<String> machines,
                         List<String> inputs,String advancement,String requirement) {}
    private record ProcessingKey(String machine,String item) {}
    private static Map<ProcessingKey,List<Material>> processing=Map.of();
    private static Map<String,List<Material>> advancements=Map.of();
    private static Map<String,List<Material>> acquisitions=Map.of();
    static List<Material> acquisition(String id){return acquisitions.getOrDefault(id,List.of());}
    static boolean hasAcquisitions(){return !acquisitions.isEmpty();}

    static List<Material> processing(String machine,String item){return processing.getOrDefault(new ProcessingKey(machine,item),List.of());}
    static List<Material> advancement(String id){return advancements.getOrDefault(id,List.of());}
    static Set<String> advancementIds(){return advancements.keySet();}

    private static final Set<String> ATTACHMENTS=Set.of("thermal_regulator","resonance_controller",
            "compression_unit","field_modulator","dimensional_transposer");
    private static final String ROOT="material_evolution/";
    private static Map<String,Family> families=Map.of();
    private static Map<String,Material> materials=Map.of();
    private static List<Material> routesByFamily=List.of();
    private static Map<String,Material> routesByOutput=Map.of();
    static long revision;
    private static Map<String,String> targets=Map.of();
    private static Map<String,String> stock=Map.of();

    private MaterialCatalogue(){}
    public static Map<String,Family> families(){return families;}
    private static final List<String> FAMILY_ORDER=List.of("mainframe:family/geological","mainframe:family/substrata",
            "mainframe:family/metallic","mainframe:family/crystalline","mainframe:family/hydric",
            "mainframe:family/energetic","mainframe:family/exotic");

    public static int compareFamilies(String left,String right){
        int aRank=FAMILY_ORDER.indexOf(left),bRank=FAMILY_ORDER.indexOf(right);
        if(aRank>=0 || bRank>=0)return Integer.compare(aRank<0?FAMILY_ORDER.size():aRank,bRank<0?FAMILY_ORDER.size():bRank);
        var a=families.get(left);
        var b=families.get(right);
        if(a==null || b==null)return a==null && b==null?left.compareTo(right):a==null?1:-1;
        int names=String.CASE_INSENSITIVE_ORDER.compare(a.name(),b.name());
        return names==0?left.compareTo(right):names;
    }
    public static Map<String,Material> materials(){return materials;}
    public static List<Material> routesByFamily(){return routesByFamily;}
    public static Material routeForOutput(String output){return routesByOutput.get(output);}
    static String oldFamily(String item){
        String family=targets.get(item);
        if(family!=null)return family;
        String materialId=stock.get(item);
        var material=materialId==null?null:materials.get(materialId);
        return material==null?null:material.simulation().family();
    }
    static String oldMaterial(String item){return stock.get(item);}
    public static boolean mappedLegacyStock(String item){return stock.containsKey(item);}
    public static boolean concealed(ServerLevel level,java.util.UUID viewer,String output){
        var route=routeForOutput(output);
        return route!=null && !route.rules().visibility().equals("locked") && !MaterialResearch.unlocked(level,viewer,route);
    }
    static void clear(){families=Map.of();materials=Map.of();routesByFamily=List.of();routesByOutput=Map.of();processing=Map.of();advancements=Map.of();acquisitions=Map.of();targets=Map.of();stock=Map.of();}

    static void refresh(ServerLevel world){
        revision++;
        families=read(world,"families","family",(id,row)->{
            String name=row.get("name").getAsString().strip();
            if(name.isEmpty() || name.length()>80)throw new IllegalArgumentException("Invalid family name");
            String sprite=row.has("sprite")?identifier(row.get("sprite").getAsString()):"";
            String icon=sprite.isEmpty() || row.has("icon")?item(row,"icon",true):"";
            return new Family(id,name,icon,number(row,"mining_work",Integer.MAX_VALUE/20),
                    number(row,"vram_mb",1_000_000),number(row,"signature_mb",SignaturePlatter.CAPACITY),sprite);
        });
        var parsed=read(world,"routes","material",(id,row)->material(world,id,row));
        var output=new HashMap<String,String>();
        var oldTargets=new HashMap<String,String>();
        var oldStock=new HashMap<String,String>();
        var conflicts=new HashSet<String>();
        for(var material:parsed.values()){
            if(!material.pending()){
                unique(output,material.output(),material.id(),conflicts,"output");
            }
            material.oldTargets().forEach(item->unique(oldTargets,item,material.id(),conflicts,"old mining target"));
            material.oldStock().forEach(item->unique(oldStock,item,material.id(),conflicts,"old signature"));
        }
        var accepted=new TreeMap<String,Material>();
        var nextTargets=new HashMap<String,String>();
        var nextStock=new HashMap<String,String>();
        for(var material:parsed.values())if(!conflicts.contains(material.id())){
            accepted.put(material.id(),material);
            if(material.pending())continue;
            material.oldTargets().forEach(item->nextTargets.put(item,material.simulation().family()));
            material.oldStock().forEach(item->nextStock.put(item,material.id()));
        }
        materials=Collections.unmodifiableMap(accepted);
        routesByFamily=materials.values().stream().filter(material->!material.pending())
                .sorted(Comparator.comparing(material->material.simulation().family(),MaterialCatalogue::compareFamilies)).toList();
        var byInput=new HashMap<ProcessingKey,List<Material>>();
        var byAdvancement=new HashMap<String,List<Material>>();
        var byAcquisition=new HashMap<String,List<Material>>();
        var byOutput=new HashMap<String,Material>();
        for(var material:routesByFamily){
            byOutput.put(material.output(),material);
            var unlock=material.unlock();
            if(unlock.type().equals("processing")){
                for(String machine:unlock.machines())for(String item:unlock.items())
                    byInput.computeIfAbsent(new ProcessingKey(machine,item),key->new ArrayList<>()).add(material);
            }else if(unlock.type().equals("item_acquisition")){
                for(String item:unlock.items())byAcquisition.computeIfAbsent(item,key->new ArrayList<>()).add(material);
            }else if(unlock.type().equals("advancement")){
                byAdvancement.computeIfAbsent(unlock.advancement(),key->new ArrayList<>()).add(material);
            }
        }
        routesByOutput=Map.copyOf(byOutput);
        processing=Map.copyOf(byInput);
        advancements=Map.copyOf(byAdvancement);
        acquisitions=Map.copyOf(byAcquisition);
        targets=Map.copyOf(nextTargets);
        stock=Map.copyOf(nextStock);
    }

    private static void unique(Map<String,String> index,String key,String id,Set<String> conflicts,String type){
        String other=index.putIfAbsent(key,id);
        if(other==null)return;
        conflicts.add(id);
        conflicts.add(other);
        LogUtils.getLogger().error("Ambiguous {} {} in {} and {}",type,key,routeFile(id),routeFile(other));
    }

    private static String routeFile(String id){return id.replace(":material/",":"+ROOT+"routes/")+".json ("+id+")";}

    private static Material material(ServerLevel world,String id,JsonObject row){
        boolean pending=row.has("pending") && row.get("pending").getAsBoolean();
        String output=item(row,"output",!pending);
        if(!pending && !net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(MiningPlatform.id(output)))
            throw new IllegalArgumentException("Synthesis output must be a registered block: "+output);
        var unlock=unlock(world,row.getAsJsonObject("unlock"));
        var plan=row.getAsJsonObject("simulation");
        String family=identifier(plan.get("family").getAsString());
        if(!families.containsKey(family))throw new IllegalArgumentException("Unknown family "+family);
        var attachments=Set.copyOf(strings(plan,"attachments",false));
        if(!ATTACHMENTS.containsAll(attachments))throw new IllegalArgumentException("Unknown simulation attachment");
        String calibration=plan.get("calibration").getAsString();
        if(!Set.of("none","nether","end").contains(calibration)
                || calibration.equals("none")==attachments.contains("dimensional_transposer"))
            throw new IllegalArgumentException("Calibration must match the installed Dimensional Transposer");
        // Older packs may still supply the redundant consumables field.
        if(plan.has("vram_mb"))LogUtils.getLogger().warn("Route {} uses obsolete simulation.vram_mb. Use simulation.min_mips for a CPU requirement.",id);
        var simulation=new Simulation(family,number(plan,"family_signatures",4096),attachments,calibration,
                number(plan,"cpu_work",1_000_000),number(plan,"gpu_work",Integer.MAX_VALUE/20),
                number(plan,"yield",SignaturePlatter.CAPACITY),minimumMips(plan));
        Recovery recovery=null;
        if(row.has("recovery")){
            var entry=row.getAsJsonObject("recovery");
            String machine=entry.get("machine").getAsString();
            String product=item(entry,"output",!pending);
            var modes=Set.copyOf(strings(entry,"modes",false));
            if(!Set.of("induction_furnace","mineral_extractor").contains(machine) || output.equals(product)
                    || !modes.contains("standard") || !Set.of("standard","precision","assisted").containsAll(modes))
                throw new IllegalArgumentException("Invalid recovery path for "+output+" in "+machine);
            var batches=pending?Map.<String,RecoveryRecipes.RouteBatch>of():RecoveryRecipes.routeBatches(world,machine,output,product,modes);
            if(!pending && batches.size()!=modes.size())
                throw new IllegalArgumentException("Missing recovery recipe or mode for "+output+" in "+machine);
            recovery=new Recovery(machine,product,modes,batches);
        }
        String path=MiningPlatform.id(output).getPath();
        if(recovery==null && (path.endsWith("_ore") || path.endsWith("_deposit") || path.equals("ancient_debris")))
            throw new IllegalArgumentException("Missing recovery path for "+output);
        var oldTargets=strings(row,"old_targets",true);
        var oldStock=strings(row,"old_stock",true);
        int size=number(row,"signature_mb",SignaturePlatter.CAPACITY);
        return new Material(id,unlock,size,output,number(row,"synthesis_work",1_000_000),
                pending,simulation,recovery,oldTargets,oldStock,DiscoveryRules.read(row));
    }

    private static Unlock unlock(ServerLevel world,JsonObject row){
        if(row==null)return new Unlock("known",0,Set.of(),List.of(),List.of(),"","");
        String type=row.get("type").getAsString();
        String requirement=row.has("requirement")?row.get("requirement").getAsString():"";
        if(requirement.length()>160)throw new IllegalArgumentException("Unlock requirement text is too long");
        return switch(type){
            case "known" -> new Unlock(type,0,Set.of(),List.of(),List.of(),"","");
            case "advancement" -> {
                String id=identifier(row.get("advancement").getAsString());
                if(world.getServer().getAdvancements().get(MiningPlatform.id(id))==null)
                    throw new IllegalArgumentException("Unknown advancement "+id);
                yield new Unlock(type,0,Set.of(),List.of(),List.of(),id,requirement);
            }
            case "processing","item_acquisition" -> {
                boolean acquisition=type.equals("item_acquisition");
                var machines=strings(row,"machines",true);
                if(!acquisition && (machines.isEmpty() || !Set.of("mainframe:induction_furnace","mainframe:mineral_extractor").containsAll(machines)))
                    throw new IllegalArgumentException("Invalid processing machines");
                var inputs=strings(row,acquisition?"items":"inputs",false);
                if(inputs.isEmpty() || inputs.size()>32)throw new IllegalArgumentException("Invalid processing inputs");
                var items=new LinkedHashSet<String>();
                for(String input:inputs){
                    if(input.startsWith("#")){
                        var key=net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                                MiningPlatform.id(identifier(input.substring(1))));
                        var tag=world.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ITEM).get(key)
                                .orElseThrow(()->new IllegalArgumentException("Missing item tag "+input));
                        tag.forEach(holder->items.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(holder.value()).toString()));
                    }else items.add(requireItem(input,true));
                }
                if(items.isEmpty() || items.size()>4096)throw new IllegalArgumentException("Invalid resolved processing inputs");
                yield new Unlock(type,acquisition?0:number(row,"required",1_000_000),Set.copyOf(items),machines,inputs,"",requirement);
            }
            default -> throw new IllegalArgumentException("Unknown unlock type "+type);
        };
    }

    private static <T> Map<String,T> read(ServerLevel world,String folder,String kind,BiFunction<String,JsonObject,T> parse){
        return definitions(world,ROOT+folder,kind,parse);
    }

    static <T> Map<String,T> definitions(ServerLevel world,String directory,String kind,BiFunction<String,JsonObject,T> parse){
        var files=new TreeMap<>(world.getServer().getResourceManager().listResources(directory,id->id.getPath().endsWith(".json")));
        var result=new TreeMap<String,T>();
        if(files.size()>4096){
            LogUtils.getLogger().error("Too many definitions in {}",directory);
            return Map.of();
        }
        files.forEach((file,resource)->{
            String id=file.getNamespace()+":"+kind+"/"+file.getPath().substring(directory.length()+1,file.getPath().length()-5);
            try(var input=resource.open()){
                byte[] bytes=input.readNBytes(65_537);
                if(bytes.length>65_536)throw new IllegalArgumentException("Definition exceeds 64 KB");
                identifier(id);
                var row=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                if(DiscoveryRules.enabled(row))result.put(id,parse.apply(id,row));
            }catch(java.io.IOException | RuntimeException invalid){
                LogUtils.getLogger().error("Ignoring definition {} ({}) from {}: {}",file,id,resource.sourcePackId(),invalid.toString());
            }
        });
        return Collections.unmodifiableMap(result);
    }

    private static List<String> strings(JsonObject row,String key,boolean identifiers){
        if(!row.has(key))return List.of();
        var values=new LinkedHashSet<String>();
        for(var value:row.getAsJsonArray(key)){
            String name=value.getAsString();
            if(!values.add(identifiers?identifier(name):name))throw new IllegalArgumentException("Duplicate "+key+" entry "+name);
        }
        return List.copyOf(values);
    }

    static int minimumMips(JsonObject plan){
        return plan.has("min_mips")?number(plan,"min_mips",4096):0;
    }

    private static int number(JsonObject row,String key,int max){return number(row,key,max,1);}
    static int number(JsonObject row,String key,int max,int min){
        var value=row.get(key);
        if(value==null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("Expected integer "+key);
        int number=value.getAsBigDecimal().intValueExact();
        if(number<min || number>max)throw new IllegalArgumentException("Invalid "+key+": "+number);
        return number;
    }

    private static String item(JsonObject row,String key,boolean installed){return requireItem(row.get(key).getAsString(),installed);}
    static String requireItem(String item,boolean installed){
        identifier(item);
        if(item.equals("minecraft:air") || installed && MiningPlatform.item(item).isEmpty())
            throw new IllegalArgumentException("Unknown item "+item);
        return item;
    }
    static String identifier(String key){
        if(key.length()>256 || !MiningPlatform.id(key).toString().equals(key))throw new IllegalArgumentException("Invalid ID "+key);
        return key;
    }
}
