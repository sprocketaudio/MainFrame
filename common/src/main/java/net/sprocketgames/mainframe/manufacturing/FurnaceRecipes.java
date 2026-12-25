package net.sprocketgames.mainframe.manufacturing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SmeltingRecipe;

/** Index one furnace job per output while retaining the native recipes and their separate ingredients. */
final class FurnaceRecipes {
    record Variant(String id,String output,List<String> inputs,SmeltingRecipe recipe,RecoveryRecipes.Extraction extraction){
        Variant(String id,String output,List<String> inputs,SmeltingRecipe recipe){this(id,output,inputs,recipe,null);}
    }
    record Index(Map<String,List<Variant>> outputs,Map<String,Variant> ids,Set<String> excludedInputs,Map<String,List<String>> previews){
        List<String> acceptedInputs(ServerLevel world,String mode){
            return previews.computeIfAbsent(mode,key->ids.values().stream()
                    .flatMap(variant->variant.inputs().stream().filter(id->{
                        var stack=NativeMachine.itemStack(id);
                        return match(world,variant.output(),stack)==variant && RecoveryRecipes.supports(world,variant,stack,mode);
                    })).distinct().sorted().toList());
        }

        ItemStack previewInput(ServerLevel world,String output,String mode){
            return previewInput(world,output,mode,0);
        }

        ItemStack previewInput(ServerLevel world,String output,String mode,long frame){
            var choices=new java.util.LinkedHashMap<String,ItemStack>();
            for(var variant:outputs.getOrDefault(output,List.of())){
                for(String id:variant.inputs()){
                    var stack=NativeMachine.itemStack(id);
                    if(match(world,output,stack)==variant && RecoveryRecipes.supports(world,variant,stack,mode)){
                        if(frame==0)return stack;
                        choices.putIfAbsent(id,stack);
                    }
                }
            }
            if(choices.isEmpty())return ItemStack.EMPTY;
            return new ArrayList<>(choices.values()).get(Math.floorMod(frame,choices.size()));
        }

        Variant match(ServerLevel level,String output,ItemStack input){
            if(input.isEmpty())return null;
            String id=MachineEntity.item(input);
            if(excludedInputs.contains(id))return null;
            for(var variant:outputs.getOrDefault(output,List.of())){
                if(variant.extraction()!=null){
                    if(variant.inputs().contains(id) && NativeInjector.mineralOre(input))return variant;
                    continue;
                }
                if(NativeMachine.matches(level,variant.recipe(),input) &&
                        MachineEntity.item(NativeMachine.result(level,variant.recipe(),input)).equals(output))return variant;
            }
            return null;
        }
    }

    private static final Index[] INDEX=new Index[2];
    private FurnaceRecipes(){}

    static Index at(ServerLevel level){
        return at(level,false);
    }
    static Index at(ServerLevel level,boolean extraction){
        int slot=extraction?1:0;
        if(INDEX[slot]==null){
            var outputs=new TreeMap<String,List<Variant>>();
            var ids=new TreeMap<String,Variant>();
            Set<String> excludedInputs=extraction?Set.of():at(level,true).ids().values().stream()
                    .flatMap(variant->variant.inputs().stream()).collect(Collectors.toUnmodifiableSet());
            for(var variant:extraction?RecoveryRecipes.extractionVariants(level):NativeMachine.smeltingVariants(level)){
                if(!extraction){
                    var allowed=variant.inputs().stream().filter(input->!excludedInputs.contains(input)).toList();
                    if(allowed.isEmpty())continue;
                    if(allowed.size()!=variant.inputs().size())
                        variant=new Variant(variant.id(),variant.output(),allowed,variant.recipe());
                }
                ids.put(variant.id(),variant);
                outputs.computeIfAbsent(variant.output(),key->new ArrayList<>()).add(variant);
            }
            outputs.replaceAll((id,variants)->List.copyOf(variants));
            INDEX[slot]=new Index(Collections.unmodifiableMap(outputs),Collections.unmodifiableMap(ids),excludedInputs,new java.util.HashMap<>());
        }
        return INDEX[slot];
    }
    static void clear(){java.util.Arrays.fill(INDEX,null);}
}
