package net.sprocketgames.mainframe.core;

/** Estimates output from paid work over a bounded ten-second history. */
public final class WorkThroughput {
    private static final int WINDOW=20, HISTORY=10;
    private final long[] completed=new long[HISTORY];
    private long window=Long.MIN_VALUE, paid, lastPaid;
    private int count, next, outputs;
    private long batchWork;
    private boolean windowEligible;

    public void record(long tick,int work,int outputs,long batchWork){
        long current=Math.floorDiv(tick,WINDOW);
        if(window!=current){
            boolean started=window!=Long.MIN_VALUE;
            if(window!=Long.MIN_VALUE && current>window){
                long elapsed=current-window;
                if(elapsed>HISTORY){count=0;next=0;}
                else {
                    if(windowEligible)add(paid);
                    for(long i=1;i<elapsed;i++)add(0);
                }
            }else{count=0;next=0;}
            paid=0;
            window=current;
            windowEligible=started || Math.floorMod(tick,WINDOW)==0;
        }
        lastPaid=tick;
        paid+=work;
        this.outputs=outputs;
        this.batchWork=batchWork;
    }
    private void add(long work){
        completed[next]=work;
        next=(next+1)%HISTORY;
        if(count<HISTORY)count++;
    }
    public double itemsPerSecond(long tick){
        long current=Math.floorDiv(tick,WINDOW);
        if(window==Long.MIN_VALUE || tick<lastPaid || tick-lastPaid>=2*WINDOW || batchWork<=0)return 0;
        // A poll can precede this job's first allocation in the new second.
        // Include the finished bucket and any gap without advancing the writer.
        int elapsed=(int)(current-window);
        if(count==0 && elapsed==0)
            return paid*(double)WINDOW*outputs/(Math.floorMod(tick,WINDOW)+1)/batchWork;
        int previous=Math.min(count,HISTORY-elapsed);
        long total=elapsed==0?0:paid;
        for(int i=1;i<=previous;i++)total+=completed[(next+HISTORY-i)%HISTORY];
        return total*(double)outputs/(previous+elapsed)/batchWork;
    }
}


