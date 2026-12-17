package net.sprocketgames.mainframe.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.function.ToIntBiFunction;

/** Pass one source budget down four demand-driven outlets without storing energy. */
public final class PowerFanout {
    public record Link<T>(T destination,boolean distributor) {}
    @FunctionalInterface public interface Outlets<T>{ Link<T> at(T source,int slot); }
    private PowerFanout() {}

    public static <T> int send(T root,int offer,long tick,Outlets<T> outlets,ToIntBiFunction<T,Integer> sink){
        if(offer<=0)return 0;
        var live=new ArrayList<T>();
        collect(root,outlets,new HashSet<>(),0,live);
        return sendTo(live,offer,tick,sink);
    }

    public static <T> int sendTo(java.util.List<T> destinations,int offer,long tick,ToIntBiFunction<T,Integer> sink){
        if(offer<=0)return 0;
        var live=new ArrayList<>(destinations);
        // Rotate over connected outlets, including those behind another distributor.
        // Only the indivisible remainder depends on outlet order.
        int count=live.size(), left=offer;
        if(count>1)Collections.rotate(live,-Math.floorMod(tick,count));
        while(count>0 && left>0){
            int share=Math.max(1,left/count), pending=0;
            for(int i=0;i<count && left>0;i++){
                T end=live.get(i);
                int accepted=Math.clamp(sink.applyAsInt(end,share),0,share);
                left-=accepted;
                // A full or low-demand recipient leaves its unused share to the rest.
                if(accepted==share)live.set(pending++,end);
            }
            count=pending;
        }
        return offer-left;
    }

    // Legacy FE simulations leave the recipient unchanged. Count only the additional
    // capacity it can accept when a second share is offered in the same simulation.
    public static <T> ToIntBiFunction<T,Integer> simulated(ToIntBiFunction<T,Integer> probe){
        var totals=new HashMap<T,Integer>();
        return (end,share)->{
            int previous=totals.getOrDefault(end,0);
            int accepted=Math.clamp(probe.applyAsInt(end,previous+share),previous,previous+share);
            totals.put(end,accepted);
            return accepted-previous;
        };
    }

    private static <T> void collect(T root,Outlets<T> outlets,HashSet<T> visited,int depth,ArrayList<T> live){
        if(depth>=32 || visited.size()>=256 || !visited.add(root))return;
        for(int i=0;i<4;i++){
            var edge=outlets.at(root,i);
            if(edge==null)continue;
            if(edge.distributor)collect(edge.destination,outlets,visited,depth+1,live);
            else live.add(edge.destination);
        }
    }
}
