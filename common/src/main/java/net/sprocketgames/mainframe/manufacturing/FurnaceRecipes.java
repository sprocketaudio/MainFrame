package net.sprocketgames.mainframe.manufacturing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SmeltingRecipe;

/** Index one furnace job per output while retaining the native recipes and their separate ingredients. */
final class FurnaceRecipes {
    record Variant(String id,String output,List<String> inputs,SmeltingRecipe recipe){}
    record Index(Map<String,List<Variant>> outputs,Map<String,Variant> ids){
        Variant match(ServerLevel level,String output,ItemStack input){
            if(input.isEmpty())return null;
            for(var variant:outputs.getOrDefault(output,List.of())){
                if(NativeMachine.matches(level,variant.recipe(),input) &&
                        MachineEntity.item(NativeMachine.result(level,variant.recipe(),input)).equals(output))return variant;
            }
            return null;
        }
    }

    private static Index index;
    private FurnaceRecipes(){}

    static Index at(ServerLevel level){
        if(index==null){
            var outputs=new TreeMap<String,List<Variant>>();
            var ids=new TreeMap<String,Variant>();
            for(var variant:NativeMachine.smeltingVariants(level)){
                ids.put(variant.id(),variant);
                outputs.computeIfAbsent(variant.output(),key->new ArrayList<>()).add(variant);
            }
            outputs.replaceAll((id,variants)->List.copyOf(variants));
            index=new Index(Collections.unmodifiableMap(outputs),Collections.unmodifiableMap(ids));
        }
        return index;
    }
    static void clear(){index=null;}
}
