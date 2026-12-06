package net.sprocketgames.mainframe.core;

import java.util.HashSet;
import java.util.function.ToIntBiFunction;

/** Pass one source budget down four demand-driven outlets without storing energy. */
public final class PowerFanout {
    public record Link<T>(T destination,boolean distributor) {}
    @FunctionalInterface public interface Outlets<T>{ Link<T> at(T source,int slot); }
    private PowerFanout() {}

    public static <T> int send(T root,int offer,long tick,Outlets<T> outlets,ToIntBiFunction<T,Integer> sink){
        return send(root,offer,tick,outlets,sink,new HashSet<>(),0);
    }

    private static <T> int send(T root,int offer,long tick,Outlets<T> outlets,
                                ToIntBiFunction<T,Integer> sink,HashSet<T> visited,int depth){
        if(offer<=0 || depth>=32 || visited.size()>=256 || !visited.add(root))return 0;
        int used=0;
        for(int i=0;i<4 && used<offer;i++){
            var edge=outlets.at(root,Math.floorMod(tick+depth+i,4));
            if(edge==null)continue;
            int remaining=offer-used;
            int accepted=edge.distributor?send(edge.destination,remaining,tick,outlets,sink,visited,depth+1)
                    :sink.applyAsInt(edge.destination,remaining);
            used+=Math.clamp(accepted,0,remaining);
        }
        return used;
    }
}
