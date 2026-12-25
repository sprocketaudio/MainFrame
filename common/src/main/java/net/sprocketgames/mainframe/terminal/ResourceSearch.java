package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/** Registry iteration and name lookup stay on the client thread. Workers sort the collected IDs and names. */
final class ResourceSearch {
    static final class Catalog {
        private Iterator<?> source;
        private final ArrayList<String> ids=new ArrayList<>();
        private CompletableFuture<List<String>> sorted;
        private final java.util.Map<String,String> names=new java.util.HashMap<>();
        private final java.util.function.Function<String,String> displayName;
        private final Comparator<String> ordering;
        Catalog(Iterator<?> source,java.util.function.Function<String,String> displayName){
            this(source,displayName,null);
        }
        Catalog(Iterator<?> source,java.util.function.Function<String,String> displayName,Comparator<String> ordering){
            this.source=source;this.displayName=displayName;ids.add("");
            this.ordering=ordering;
        }
        List<String> advance(){
            if(source!=null){
                long deadline=System.nanoTime()+600_000;
                int count=0;
                while(source.hasNext()){
                    String id=source.next().toString();
                    ids.add(id);
                    names.put(id,displayName.apply(id).toLowerCase(Locale.ROOT));
                    if(++count%8==0 && (count>=2048 || System.nanoTime()>=deadline))return null;
                }
                source=null;
                sorted=CompletableFuture.supplyAsync(()->{
                    // Keep the optional “Any” entry ahead of the named results.
                    ids.subList(1,ids.size()).sort(ordering!=null?ordering:Comparator.comparing(Catalog::namespace)
                            .thenComparing(names::get)
                            .thenComparing(Comparator.naturalOrder()));
                    return ids;
                });
            }
            return sorted.getNow(null);
        }
        private static String namespace(String id){
            int separator=id.indexOf(':');
            return separator<0?"minecraft":id.substring(0,separator);
        }
    }
    private Catalog catalog;
    private String query;
    private boolean any,ready;
    private volatile int revision;
    private int pendingRevision;
    private CompletableFuture<List<String>> pending;
    private List<String> options=List.of();

    void request(Catalog next,String text,boolean allowAny){
        String match=text.strip().toLowerCase(Locale.ROOT);
        if(next==catalog && match.equals(query) && any==allowAny)return;
        revision++;catalog=next;query=match;any=allowAny;ready=false;options=List.of();
    }
    void close(){
        if(catalog!=null){revision++;catalog=null;options=List.of();ready=false;}
    }
    boolean ready(){return ready;}
    List<String> options(){return options;}
    boolean advance(){
        if(catalog==null || ready)return false;
        var ids=catalog.advance();
        if(ids==null)return false;
        if(query.isEmpty()){
            options=any?ids:ids.subList(1,ids.size());ready=true;return true;
        }
        if(pending!=null){
            if(!pending.isDone())return false;
            var matches=pending.join();pending=null;
            if(pendingRevision==revision){options=matches;ready=true;return true;}
        }
        int generation=revision;String match=query;var indexed=catalog;
        pendingRevision=generation;
        pending=CompletableFuture.supplyAsync(()->{
            var matches=new ArrayList<String>();
            for(int i=1;i<ids.size();i++){
                if((i&255)==0 && revision!=generation)break;
                String id=ids.get(i);
                if(id.contains(match) || indexed.names.get(id).contains(match))matches.add(id);
            }
            return matches;
        });
        return false;
    }
}
