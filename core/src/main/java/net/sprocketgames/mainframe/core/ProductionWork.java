package net.sprocketgames.mainframe.core;

/** Distribute paid work across the runnable production rows in this tick. */
public final class ProductionWork {
    private ProductionWork() {}
    /** Fixed output targets always include the whole last batch. */
    public static long batchTarget(long requested,int yield){
        if(requested<0 || yield<1)throw new IllegalArgumentException("Invalid batch");
        return Math.multiplyExact(Math.ceilDiv(requested,yield),yield);
    }
    public static int share(int remaining,int lanes,long needed){
        return (int)Math.min(Math.max(0,needed),Math.ceilDiv(Math.max(0,remaining),lanes));
    }
}
