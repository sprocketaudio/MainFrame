package net.sprocketgames.mainframe.core;

/** Exponentially weighted output count. It requires no per-tick sampling or history. */
public final class OutputThroughput {
    private static final int DECAY_TICKS=600;
    private static final int MAX_IDLE_TICKS=4*DECAY_TICKS;
    private static final double ITEM_WEIGHT=1-Math.exp(-1.0/DECAY_TICKS);
    private long last=Long.MIN_VALUE;
    private double rate;

    public void record(long tick,int count){
        rate=itemsPerTick(tick)+count*ITEM_WEIGHT;
        last=tick;
    }
    public double itemsPerTick(long tick){
        if(last==Long.MIN_VALUE || tick<last || tick-last>=MAX_IDLE_TICKS)return 0;
        return rate*Math.exp((last-tick)/(double)DECAY_TICKS);
    }
}
