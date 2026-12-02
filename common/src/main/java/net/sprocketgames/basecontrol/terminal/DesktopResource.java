package net.sprocketgames.basecontrol.terminal;

import net.minecraft.world.item.ItemStack;
import net.sprocketgames.basecontrol.core.StarterRule;

public record DesktopResource(String family,String id,String name,ItemStack stack) {
    static String family(StarterRule.Input input){return input.chemical()?"chemical":input.fluid()?"fluid":"item";}
    String label(){return name.equals(id)?id:name+" · "+id;}
    private static final java.util.LinkedHashMap<String,DesktopResource> cache=new java.util.LinkedHashMap<>(128,.75f,true);
    private static net.minecraft.locale.Language language;
    public static DesktopResource lookup(String family,String id){
        if(id==null || id.isEmpty())return null;
        var current=net.minecraft.locale.Language.getInstance();
        if(language!=current){cache.clear();language=current;}
        String key=family+"/"+id;
        var r=cache.get(key);
        if(r==null){
            r=NativeResources.resolve(family,id);cache.put(key,r);
            if(cache.size()>512)cache.pollFirstEntry();
        }
        return r;
    }
}
