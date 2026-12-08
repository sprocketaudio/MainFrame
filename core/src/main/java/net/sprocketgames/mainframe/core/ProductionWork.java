package net.sprocketgames.mainframe.core;

/** Distribute paid work across the runnable production rows in this tick. */
public final class ProductionWork {
    private ProductionWork() {}
    public static int share(int remaining,int lanes,long needed){
        return (int)Math.min(Math.max(0,needed),Math.ceilDiv(Math.max(0,remaining),lanes));
    }
}
