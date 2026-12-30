package net.sprocketgames.mainframe.manufacturing;

import net.sprocketgames.mainframe.hardware.DiscoveryRules;

import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

public final class RecoveryRecipes {
    record Batch(int inputs,int outputs,int reagent,int work) {
        Batch {
            if(inputs<1 || inputs>64 || outputs<1 || outputs>64 || reagent<0 || reagent>64 || work<1 || work>1_000_000)
                throw new IllegalArgumentException("Invalid recovery batch");
        }
    }
    record Stages(String input,String output,String reagent,Batch base,Batch precision,Batch assisted) {}
    record Extraction(String input,String output,String reagent,Batch base,Batch precision,Batch assisted) {
        String effectiveMode(String installed){
            return assisted==null && installed.equals("assisted")?"precision":installed;
        }
        Batch select(String mode){
            return switch(mode){case "standard" -> base;case "precision" -> precision;case "assisted" -> assisted;default -> null;};
        }
    }
    record Assembly(boolean known,boolean thermal,InjectorEntity injector,BlockPos resonator,BlockPos regulator) {
        String mode(){return modeFor(known,thermal,injector!=null);}
    }
    record Process(String key,String mode,String installedMode,ItemStack output,int inputs,int work,String reagent,int amount,InjectorEntity injector) {
        // Older batches included the injector identity after the mode. The live injector
        // is always checked again before consumption, even after a replacement.
        boolean matches(String active){
            return key.equals(active) || active!=null && key.endsWith("/") && active.startsWith(key);
        }
        String waiting(ItemStack input,ItemStack buffer) {
            if(!mode.equals(installedMode))return "Incompatible mode";
            return batchWait(inputs,output.getCount(),amount,input.getCount(),
                    amount==0 || injector.available(reagent,amount)?amount:0,MachineEntity.room(buffer,output));
        }
    }
    private static Map<String,Stages> recipes;
    private RecoveryRecipes() {}

    public record RouteBatch(int inputs,int yield,int work,String reagent,int reagentCount,java.util.Set<String> attachments){}

    public static Map<String,RouteBatch> routeBatches(ServerLevel world,String machine,String input,String output,java.util.Set<String> modes){
        boolean extractor=machine.equals("mineral_extractor");
        var stack=NativeMachine.itemStack(input);
        var variant=FurnaceRecipes.at(world,extractor).match(world,output,stack);
        if(variant==null)return Map.of();
        var batches=new TreeMap<String,RouteBatch>();
        for(String mode:modes){
            if(!supports(world,variant,stack,mode))return Map.of();
            var extraction=variant.extraction();
            var metal=extractor?null:metal(world,stack,output);
            if(extraction!=null && extraction.select(mode)==null)return Map.of();
            Batch batch=extraction!=null?extraction.select(mode):metal==null?null:switch(mode){
                case "standard" -> metal.base();
                case "precision" -> metal.precision();
                default -> metal.assisted();
            };
            if(batch==null){
                batches.put(mode,new RouteBatch(1,NativeMachine.result(world,variant.recipe(),stack).getCount(),
                        NativeMachine.steps(variant.recipe()),"",0,java.util.Set.of()));
                continue;
            }
            String precision=extractor?"resonance_controller":"thermal_regulator";
            var attachments=switch(mode){
                case "standard" -> java.util.Set.<String>of();
                case "precision" -> java.util.Set.of(precision);
                default -> java.util.Set.of(precision,"reagent_injector");
            };
            String reagent=batch.reagent()==0?"":extraction==null?metal.reagent():extraction.reagent();
            batches.put(mode,new RouteBatch(batch.inputs(),batch.outputs(),batch.work(),reagent,batch.reagent(),attachments));
        }
        return Map.copyOf(batches);
    }

    private static final java.util.Map<String,DiscoveryRules> rules=new java.util.HashMap<>();
    static DiscoveryRules rules(String key){return rules.get(key);}
    static void clear(){recipes=null;rules.clear();}
    static Stages metal(ServerLevel world,ItemStack input,String output){
        if(!NativeInjector.raw(input))return null;
        if(recipes==null)load(world);
        var stages=recipes.get(MachineEntity.item(input));
        return stages!=null && stages.output.equals(output)?stages:null;
    }
    static String modeFor(boolean known,boolean thermal,boolean injector){
        return !known?"unavailable":thermal?injector?"assisted":"precision":"standard";
    }

    static String batchWait(int inputs,int outputs,int reagent,int input,int reagentStock,int room){
        if(input<inputs)return "Missing input";
        if(reagentStock<reagent)return "Waiting for reagent";
        return room<outputs?"Output full":null;
    }

    static Assembly assembly(MachineEntity machine,java.util.UUID actor){
        var world=(ServerLevel)machine.getLevel();
        var topology=MachineAttachment.assembly(world,machine.getBlockPos(),actor);
        var parts=topology.modules();
        var pos=parts.get(Kind.REAGENT);
        var injector=pos!=null && world.getBlockEntity(pos) instanceof InjectorEntity entity && !entity.isRemoved()?entity:null;
        return new Assembly(topology.known() && (pos==null || injector!=null),
                parts.containsKey(machine.extractor?Kind.RESONANCE:Kind.THERMAL),injector,parts.get(Kind.RESONANCE),parts.get(Kind.THERMAL));
    }

    static boolean supports(ServerLevel world,FurnaceRecipes.Variant recipe,ItemStack input,String mode){
        if(recipe.extraction()!=null)return recipe.extraction().select(recipe.extraction().effectiveMode(mode))!=null;
        return furnaceSupports(mode,false);
    }

    static boolean furnaceSupports(String mode,boolean metal){
        return mode.equals("standard") || (mode.equals("precision") || mode.equals("assisted"));
    }

    // Retain the paid batch for display and resumption. Resume only when the effective recipe stage matches.
    static String batchMode(String installed,String prefix,String nativeId,String active){
        if(active==null)return installed;
        if(active.equals(nativeId))return "standard";
        if(active.startsWith(prefix+"/")){
            String suffix=active.substring(prefix.length()+1);
            if(suffix.startsWith("assisted/"))return "assisted";
            if(suffix.startsWith("precision/"))return "precision";
            if(suffix.startsWith("standard/"))return "standard";
        }
        return installed;
    }

    static Process process(ServerLevel world,FurnaceRecipes.Variant recipe,ItemStack input,Assembly assembly,MachineEntity.Job job){
        if(!assembly.known())return null;
        var extraction=recipe.extraction();
        var output=extraction==null?NativeMachine.result(world,recipe.recipe(),input):NativeMachine.itemStack(extraction.output());
        if(output.isEmpty())return null;
        var stages=extraction==null?metal(world,input,MachineEntity.item(output)):null;
        String prefix=extraction!=null?"extraction/"+recipe.id()+"/"+extraction:"recovery/"+recipe.id()+"/"+stages;
        String installed=extraction==null?assembly.mode():extraction.effectiveMode(assembly.mode());
        String mode=stages==null && extraction==null?installed:batchMode(installed,prefix,recipe.id(),job.progress>0?job.activeRecipe:null);
        var batch=extraction!=null?extraction.select(mode):stages==null?null:switch(mode){
            case "precision" -> stages.precision;
            case "assisted" -> stages.assisted;
            default -> stages.base;
        };
        if(batch==null){
            if(extraction!=null || stages!=null && !mode.equals("standard"))return null;
            return new Process(recipe.id(),mode,installed,output,1,NativeMachine.steps(recipe.recipe()),"",0,null);
        }
        String reagent=batch.reagent==0?"":extraction!=null?extraction.reagent:stages.reagent;
        return new Process(prefix+"/"+mode+"/",mode,installed,output.copyWithCount(batch.outputs),
                batch.inputs,batch.work,reagent,batch.reagent,assembly.injector());
    }

    static java.util.List<FurnaceRecipes.Variant> extractionVariants(ServerLevel world){
        var entries=new TreeMap<String,FurnaceRecipes.Variant>();
        var conflicts=new java.util.HashSet<String>();
        world.getServer().getResourceManager().listResources("mineral_extraction",id->id.getPath().endsWith(".json")).forEach((id,resource)->{
            try(var reader=resource.openAsReader()){
                var json=com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
                if(!DiscoveryRules.enabled(json))return;
                var rule=DiscoveryRules.read(json);
                var entry=MachineEntity.JSON.fromJson(json,Extraction.class);
                if(entry==null || !NativeInjector.mineralOre(NativeMachine.itemStack(entry.input))
                        || NativeMachine.itemStack(entry.output).isEmpty()
                        || NativeInjector.mineralOre(NativeMachine.itemStack(entry.output))
                        || !NativeInjector.reagent(NativeMachine.itemStack(entry.reagent))
                        || entry.base==null || entry.precision==null
                        || entry.base.reagent!=0 || entry.precision.reagent!=0 || entry.assisted!=null && entry.assisted.reagent<1)
                    throw new IllegalArgumentException("Invalid mineral extraction recipe");
                var variant=new FurnaceRecipes.Variant(id.toString(),entry.output,java.util.List.of(entry.input),null,entry);
                rules.put("mineral_extractor/"+entry.input,rule);
                if(entries.putIfAbsent(entry.input,variant)!=null)conflicts.add(entry.input);
            }catch(java.io.IOException | RuntimeException error){
                com.mojang.logging.LogUtils.getLogger().warn("Ignoring mineral extraction recipe {}",id,error);
            }
        });
        conflicts.forEach(entries::remove);
        return java.util.List.copyOf(entries.values());
    }

    private static void load(ServerLevel world){
        var entries=new TreeMap<String,Stages>();
        var conflicts=new java.util.HashSet<String>();
        world.getServer().getResourceManager().listResources("metal_recovery",id->id.getPath().endsWith(".json")).forEach((id,resource)->{
            try(var reader=resource.openAsReader()){
                var json=com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
                if(!DiscoveryRules.enabled(json))return;
                var rule=DiscoveryRules.read(json);
                var entry=MachineEntity.JSON.fromJson(json,Stages.class);
                if(entry==null || !NativeInjector.raw(NativeMachine.itemStack(entry.input))
                        || NativeMachine.itemStack(entry.output).isEmpty() || entry.input.equals(entry.output)
                        || !NativeInjector.reagent(NativeMachine.itemStack(entry.reagent))
                        || entry.base!=null && entry.base.reagent!=0
                        || entry.precision==null || entry.assisted==null || entry.precision.reagent!=0 || entry.assisted.reagent<1)
                    throw new IllegalArgumentException("Invalid metal recovery recipe");
                rules.put("induction_furnace/"+entry.input,rule);
                if(entries.putIfAbsent(entry.input,entry)!=null)conflicts.add(entry.input);
            }catch(java.io.IOException | RuntimeException error){
                com.mojang.logging.LogUtils.getLogger().warn("Ignoring metal recovery recipe {}",id,error);
            }
        });
        for(var input:conflicts){
            entries.remove(input);
            com.mojang.logging.LogUtils.getLogger().warn("Ignoring duplicate metal recovery recipes for {}",input);
        }
        recipes=Map.copyOf(entries);
    }
}
