package net.sprocketgames.mainframe.hardware;

import java.util.List;

public final class ProductionRecipePresentationCheck {
    public static void main(String[] args){
        var full=new ProductionRecipeLayout(3,0);
        for(int slots=1;slots<=3;slots++)for(int attachments=0;attachments<=4;attachments++){
            var recipe=new ProductionRecipeLayout(slots,attachments);
            for(int i=0;i<slots;i++){
                check(recipe.inputColour(i,false)==ProductionRecipeLayout.INPUT,"ordinary ingredients stay orange");
                check(recipe.inputColour(i,true)==(i==slots-1?ProductionRecipeLayout.CONSUMABLE:ProductionRecipeLayout.INPUT),
                        "only the actual reagent is green");
            }
            check(recipe.barCenter()==full.barCenter() && recipe.segmentCount()==full.segmentCount(),
                    "work indicator centre and segment count stay fixed");
            for(int segment=0;segment<full.segmentCount();segment++)
                check(recipe.segmentX(segment)==full.segmentX(segment),"every segment stays aligned across recipes");
            check(recipe.inputX(slots-1)+18<recipe.barStart(),"bar clear of the last ingredient slot");
            check(recipe.segmentX(0)>=recipe.barStart(),"segments fit within the start");
            check(recipe.segmentX(recipe.segmentCount()-1)+4<=recipe.barEnd(),"segments fit within the end");
            check(recipe.inputX(0)==(slots==3?2:22),"inputs occupy the correct reserved positions");
            if(slots>1)check(recipe.inputX(slots-1)==42,"multiple inputs finish in the right slot");
            if(attachments==3)check(recipe.attachmentX(1)+16==ProductionRecipeLayout.OUTPUT_X+17,"middle attachment aligns with output frame");
            check(recipe.segmentX(0)==66,"progress bar starts at the existing position");
        }
        var source=List.of("[visible]","\\=minecraft:crafting","\\=minecraft:tag_recipes/block","\\=example:other",
                "\\=mainframe:laser_fabrication","\\=minecraft:smelting","[hidden]","\\=mainframe:industrial_pressing");
        var result=JeiManufacturingOrder.prioritise(source);
        check(result.indexOf("\\=mainframe:laser_fabrication")<result.indexOf("\\=minecraft:tag_recipes/block"),"fabrication before Block Tags");
        check(result.indexOf("\\=mainframe:industrial_pressing")>result.indexOf("[hidden]"),"explicitly hidden categories stay hidden");
        check(result.stream().filter(s->!s.startsWith("\\=mainframe:")).toList()
                .equals(source.stream().filter(s->!s.startsWith("\\=mainframe:")).toList()),"unrelated categories retain relative order");
        check(result.equals(JeiManufacturingOrder.prioritise(result)),"order update is idempotent");
        System.out.println("JEI heading alignment, ingredient spacing and category order checked");
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
