package net.sprocketgames.mainframe.manufacturing;

import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

final class RecoveryRecipes {
    record Batch(int inputs,int outputs,int reagent,int work) {
        Batch {
            if(inputs<1 || inputs>64 || outputs<1 || outputs>64 || reagent<0 || reagent>64 || work<1 || work>1_000_000)
                throw new IllegalArgumentException("Invalid recovery batch");
        }
    }
    record Stages(String input,String output,String reagent,Batch base,Batch precision,Batch assisted) {}
    record Extraction(String input,String output,String reagent,Batch base,Batch precision,Batch assisted) {
        Batch select(String mode){
            return switch(mode){case "standard" -> base;case "precision" -> precision;case "assisted" -> assisted;default -> null;};
        }
    }
    record Assembly(boolean known,boolean thermal,InjectorEntity injector) {
        String mode(){return modeFor(known,thermal,injector!=null);}
    }
    record Process(String key,ItemStack output,int inputs,int work,String reagent,int amount,InjectorEntity injector) {
        String waiting(ItemStack input,ItemStack buffer) {
            return batchWait(inputs,output.getCount(),amount,input.getCount(),
                    amount==0 || injector.available(reagent,amount)?amount:0,MachineEntity.room(buffer,output));
        }
    }
    private static Map<String,Stages> recipes;
    private RecoveryRecipes() {}

    static void clear(){recipes=null;}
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
        var parts=MachineAttachment.modules(world,machine.getBlockPos(),actor);
        var pos=parts.get(Kind.REAGENT);
        var injector=pos!=null && world.getBlockEntity(pos) instanceof InjectorEntity entity && !entity.isRemoved()?entity:null;
        return new Assembly(MachineAttachment.known(world,machine.getBlockPos(),actor) && (pos==null || injector!=null),
                parts.containsKey(machine.extractor?Kind.RESONANCE:Kind.THERMAL),injector);
    }

    static boolean supports(ServerLevel world,FurnaceRecipes.Variant recipe,ItemStack input,String mode){
        if(recipe.extraction()!=null)return recipe.extraction().select(mode)!=null;
        if(mode.equals("standard"))return true;
        return enhanced(mode) && furnaceSupports(mode,metal(world,input,recipe.output())!=null);
    }

    private static boolean enhanced(String mode){return mode.equals("precision") || mode.equals("assisted");}

    static boolean furnaceSupports(String mode,boolean recovery){
        return mode.equals("standard") || recovery && enhanced(mode);
    }

    static Process process(ServerLevel world,FurnaceRecipes.Variant nativeRecipe,ItemStack input,Assembly assembly){
        var extraction=nativeRecipe.extraction();
        if(extraction!=null){
            var batch=extraction.select(assembly.mode());
            if(batch==null)return null;
            return batchProcess("extraction/"+nativeRecipe.id()+"/"+extraction,NativeMachine.itemStack(extraction.output()),
                    batch,extraction.reagent(),assembly);
        }
        var output=NativeMachine.result(world,nativeRecipe.recipe(),input);
        if(output.isEmpty() || !supports(world,nativeRecipe,input,assembly.mode()))return null;
        var stages=metal(world,input,MachineEntity.item(output));
        if(!assembly.thermal()){
            if(stages!=null && stages.base!=null)
                return batchProcess("recovery/"+nativeRecipe.id()+"/"+stages,output,stages.base,"",assembly);
            return new Process(nativeRecipe.id(),output,1,NativeMachine.steps(nativeRecipe.recipe()),"",0,null);
        }
        if(stages==null)return null;
        var batch=assembly.injector()==null?stages.precision:stages.assisted;
        return batchProcess("recovery/"+nativeRecipe.id()+"/"+stages,output,batch,stages.reagent,assembly);
    }

    private static Process batchProcess(String key,ItemStack output,Batch batch,String reagent,Assembly assembly){
        var injector=assembly.injector();
        return new Process(key+"/"+assembly.mode()+"/"+(injector==null?"":injector.identity),
                output.copyWithCount(batch.outputs),batch.inputs,batch.work,reagent,batch.reagent,injector);
    }

    static java.util.List<FurnaceRecipes.Variant> extractionVariants(ServerLevel world){
        var entries=new TreeMap<String,FurnaceRecipes.Variant>();
        var conflicts=new java.util.HashSet<String>();
        world.getServer().getResourceManager().listResources("mineral_extraction",id->id.getPath().endsWith(".json")).forEach((id,resource)->{
            try(var reader=resource.openAsReader()){
                var entry=MachineEntity.JSON.fromJson(reader,Extraction.class);
                if(entry==null || !NativeInjector.mineralOre(NativeMachine.itemStack(entry.input))
                        || NativeMachine.itemStack(entry.output).isEmpty()
                        || NativeInjector.mineralOre(NativeMachine.itemStack(entry.output))
                        || !NativeInjector.reagent(NativeMachine.itemStack(entry.reagent))
                        || entry.base==null || entry.precision==null || entry.assisted==null
                        || entry.base.reagent!=0 || entry.precision.reagent!=0 || entry.assisted.reagent<1)
                    throw new IllegalArgumentException("Invalid mineral extraction recipe");
                var variant=new FurnaceRecipes.Variant(id.toString(),entry.output,java.util.List.of(entry.input),null,entry);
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
                var entry=MachineEntity.JSON.fromJson(reader,Stages.class);
                if(entry==null || !NativeInjector.raw(NativeMachine.itemStack(entry.input))
                        || NativeMachine.itemStack(entry.output).isEmpty() || entry.input.equals(entry.output)
                        || !NativeInjector.reagent(NativeMachine.itemStack(entry.reagent))
                        || entry.base!=null && entry.base.reagent!=0
                        || entry.precision==null || entry.assisted==null || entry.precision.reagent!=0 || entry.assisted.reagent<1)
                    throw new IllegalArgumentException("Invalid metal recovery recipe");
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
