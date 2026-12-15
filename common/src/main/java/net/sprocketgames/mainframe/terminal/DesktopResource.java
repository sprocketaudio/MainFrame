package net.sprocketgames.mainframe.terminal;

import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.core.StarterRule;

public record DesktopResource(String family,String id,String name,ItemStack stack,String caption) {
    public DesktopResource(String family,String id,String name,ItemStack stack){this(family,id,name,stack,id);}
    DesktopResource captioned(String text){return new DesktopResource(family,id,name,stack,text);}
    static String family(StarterRule.Input input){return input.chemical()?"chemical":input.fluid()?"fluid":"item";}
    String label(){
        if(!caption.equals(id))return caption;
        if(!name.equals(id) && !name.equals("item."+id.replace(':','.')) && !name.equals("block."+id.replace(':','.')))return name;
        return net.minecraft.network.chat.Component.translatable("mainframe.resource.unavailable").getString();
    }
    private static final java.util.LinkedHashMap<String,DesktopResource> cache=new java.util.LinkedHashMap<>(128,.75f,true);
    private static net.minecraft.locale.Language language;
    static void invalidate(){cache.clear();language=null;}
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
