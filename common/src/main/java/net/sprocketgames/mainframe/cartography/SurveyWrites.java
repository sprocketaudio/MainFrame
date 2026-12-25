package net.sprocketgames.mainframe.cartography;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Serial, bounded observations that yield the archive worker to other readers and writers. */
final class SurveyWrites {
    private static final Set<SurveyWrites> active=ConcurrentHashMap.newKeySet();
    interface Observation { void save() throws Exception; }
    private final ExecutorService worker;
    private final Consumer<Exception> failure;
    private final ArrayDeque<Observation> pending=new ArrayDeque<>();
    private boolean scheduled;

    SurveyWrites(ExecutorService worker,Consumer<Exception> failure){
        this.worker=worker;this.failure=failure;
    }
    static List<SurveyWrites> active(ExecutorService worker){
        return active.stream().filter(queue->queue.worker==worker).toList();
    }
    synchronized boolean available(){return !worker.isShutdown() && pending.size()<16;}
    synchronized boolean offer(Observation observation){
        if(!available())return false;
        pending.addLast(observation);
        if(!scheduled){
            scheduled=true;
            active.add(this);
            try{worker.execute(this::drain);}
            catch(RejectedExecutionException rejected){
                scheduled=false;active.remove(this);pending.removeLast();return false;
            }
        }
        return true;
    }
    private void drain(){
        int count=0;
        while(true){
            Observation observation;
            synchronized(this){
                if(pending.isEmpty()){scheduled=false;active.remove(this);return;}
                if(count==4 && !worker.isShutdown()){
                    try{worker.execute(this::drain);return;}
                    catch(RejectedExecutionException rejected){/* Drain accepted observations before shutdown. */}
                }
                observation=pending.removeFirst();
            }
            try{observation.save();}catch(Exception exception){failure.accept(exception);}
            count++;
        }
    }
    // Archive worker only. Preserve observations accepted before a backup or restore.
    void flush(){
        int remaining;
        synchronized(this){remaining=pending.size();}
        while(remaining-->0){
            Observation observation;
            synchronized(this){observation=pending.pollFirst();}
            if(observation==null)return;
            try{observation.save();}catch(Exception exception){failure.accept(exception);}
        }
    }
}
