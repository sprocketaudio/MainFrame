package net.sprocketgames.mainframe.hardware;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Apply MainFrame's priority through the JEI category ordering file used by both adapters. */
final class JeiManufacturingOrder {
    private static final String PREFIX="\\=";
    private static final String BLOCK_TAGS=PREFIX+"minecraft:tag_recipes/block";
    private static final List<String> MANUFACTURING=List.of(
            PREFIX+"mainframe:induction_processing",PREFIX+"mainframe:mineral_extraction",
            PREFIX+"mainframe:industrial_pressing",PREFIX+"mainframe:laser_fabrication",
            PREFIX+"mainframe:material_synthesis",PREFIX+"mainframe:signature_mining");

    static List<String> prioritise(List<String> source){
        int start=source.indexOf("[visible]"),tags=source.indexOf(BLOCK_TAGS);
        if(start<0 || tags<=start)return source;
        int end=start+1;
        while(end<source.size() && !source.get(end).startsWith("["))end++;
        if(tags>=end)return source;
        var result=new ArrayList<>(source);
        var later=new ArrayList<String>();
        for(int i=end-1;i>tags;i--){
            if(MANUFACTURING.contains(result.get(i)))later.addFirst(result.remove(i));
        }
        for(String type:MANUFACTURING)
            if(!source.contains(type))later.add(type);
        result.addAll(tags,later);
        return result;
    }

    static void apply(Path gameDirectory){
        var path=gameDirectory.resolve("config/jei/client/recipe-category-sort-order.ini");
        if(!Files.isRegularFile(path))return;
        try{
            var before=Files.readAllLines(path);
            var after=prioritise(before);
            if(after.equals(before))return;
            var update=Files.createTempFile(path.getParent(),"mainframe-order-",".ini");
            try{
                Files.write(update,after);
                if(Files.readAllLines(path).equals(before))
                    Files.move(update,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }finally{
                Files.deleteIfExists(update);
            }
        }catch(IOException e){
            com.mojang.logging.LogUtils.getLogger().warn("Could not adjust the JEI manufacturing category order",e);
        }
    }
    private JeiManufacturingOrder(){}
}
