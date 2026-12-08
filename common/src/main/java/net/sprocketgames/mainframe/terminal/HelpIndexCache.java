package net.sprocketgames.mainframe.terminal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.locale.Language;

/** Immutable Help content shared by screens for the current language and providers. */
final class HelpIndexCache {
    record Index(List<DesktopReference.Entry> reference,List<DesktopReference.Entry> chapters,Map<String,String> search) {}
    private static final LinkedHashMap<List<String>,Index> indexes=new LinkedHashMap<>(8,.75f,true);
    private static Language language;
    private static long revision;
    static long revision(){return revision;}
    static void invalidate(){indexes.clear();language=null;revision++;}
    static Index get(List<String> providers){
        var current=Language.getInstance();
        if(language!=current){indexes.clear();language=current;revision++;}
        var key=List.copyOf(providers);
        var cached=indexes.get(key);
        if(cached!=null)return cached;
        var reference=DesktopReference.catalog(key);
        var chapters=DesktopReference.chapters();
        var search=new java.util.HashMap<String,String>();
        for(var entry:reference)search.put(entry.id(),entry.searchText());
        for(var entry:chapters)search.put(entry.id(),entry.searchText());
        var index=new Index(reference,chapters,Map.copyOf(search));
        indexes.put(key,index);
        if(indexes.size()>8)indexes.pollFirstEntry();
        return index;
    }
    private HelpIndexCache(){}
}
