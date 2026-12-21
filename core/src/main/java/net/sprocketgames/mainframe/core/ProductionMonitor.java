package net.sprocketgames.mainframe.core;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import static net.sprocketgames.mainframe.core.StarterRule.Input.*;

/** Transient observations and supervised permission. No job or inventory state is stored here. */
public final class ProductionMonitor {
    private static final Set<Input> ORDINARY=channels(false), SYNTHESIS=channels(true);
    private static Set<Input> channels(boolean synthesis){
        var inputs=EnumSet.of(CPU_WORK);
        for(var input:Input.values())if(input.production())inputs.add(input);
        if(synthesis){inputs.add(GPU_WORK);inputs.remove(SUPPLY_ITEM_COUNT);}
        return java.util.Collections.unmodifiableSet(inputs);
    }
    public static Set<Input> inputs(boolean synthesis){return synthesis?SYNTHESIS:ORDINARY;}

    // Each scoped hold has its own lease. A permit only lifts its own hold.
    private final java.util.Map<String,UUID> holds=new java.util.HashMap<>();
    public void commandRecipe(UUID host,String key,boolean permit){
        if(permit)releaseRecipe(host,key);else holds.put(key,host);
    }
    public boolean hasRecipeHolds(){return !holds.isEmpty();}
    public boolean recipePaused(String key){return holds.containsKey(key);}
    public void releaseRecipe(UUID host,String key){holds.remove(key,host);}
    private UUID supervisor;
    private boolean manual;
    public void command(UUID host,boolean enabled,boolean manual){
        supervisor=enabled?null:host;
        this.manual=!enabled && manual;
    }
    public void reset(){
        supervisor=null;
        holds.clear();
        output.clear();
        tick=Long.MIN_VALUE;
    }
    public void release(UUID host){if(host.equals(supervisor))supervisor=null;}
    public boolean paused(){return supervisor!=null;}
    public boolean manualPause(){return paused() && manual;}

    // Read the last completed tick so a poll never observes half a scheduling pass.
    private long tick=Long.MIN_VALUE;
    private int cpu,gpu,jobs,previousCpu,previousGpu,previousJobs;
    public void paid(long now,int cpuWork,int gpuWork,boolean newJob){
        if(cpuWork<=0 && gpuWork<=0)return;
        if(tick!=now){
            boolean consecutive=tick==now-1;
            previousCpu=consecutive?cpu:0;
            previousGpu=consecutive?gpu:0;
            previousJobs=consecutive?jobs:0;
            tick=now;
            cpu=gpu=jobs=0;
        }
        cpu+=cpuWork;
        gpu+=gpuWork;
        if(newJob)jobs++;
    }
    public long work(long now,Input input){
        if(paused() || tick<now-1 || tick>now)return 0;
        return switch(input){
            case CPU_WORK -> tick==now?previousCpu:cpu;
            case GPU_WORK -> tick==now?previousGpu:gpu;
            case MANUFACTURING_WORKING -> tick==now?previousJobs:jobs;
            default -> throw new IllegalArgumentException();
        };
    }

    private final MinuteOutput output=new MinuteOutput();
    public void completed(long now,int count){output.completed(now,count);}
    public long rate(long now){return output.rate(now);}

    /** Counts finished items in the last minute, combining completions in the same tick. */
    public static final class MinuteOutput {
        private record Completion(long tick,long items){}
        private final ArrayDeque<Completion> recent=new ArrayDeque<>();
        private long total;
        public void completed(long now,int count){
            rate(now);
            long together=count;
            if(!recent.isEmpty() && recent.getLast().tick()==now)together+=recent.removeLast().items();
            recent.addLast(new Completion(now,together));
            total+=count;
        }
        public long rate(long now){
            while(!recent.isEmpty() && now-recent.getFirst().tick()>=1200)total-=recent.removeFirst().items();
            return total;
        }
        private void clear(){
            recent.clear();
            total=0;
        }
    }

    public static boolean canBufferBatch(int buffered, int yield, int stackLimit) {
        return (long) buffered + yield <= Math.ceilDiv((long) yield, stackLimit) * stackLimit;
    }

    public static boolean waiting(Input input,String state){
        if(state==null)return false;
        Input reason=switch(state){
            case "Missing input","Waiting for reagent","reagent","no_data" -> MANUFACTURING_MISSING;
            case "Output full","output_full" -> MANUFACTURING_FULL;
            case "Waiting for CPU","Waiting for RAM","cpu","ram","gpu_turn" -> MANUFACTURING_LIMITED;
            case "Working","working","Paused","paused","Recipe paused","recipe_paused","batch_complete","Batch complete","waiting","Disconnected" -> null;
            default -> state.startsWith("Requires ") || state.startsWith("gpu_")?MANUFACTURING_LIMITED:MANUFACTURING_BLOCKED;
        };
        return input==reason;
    }
}
