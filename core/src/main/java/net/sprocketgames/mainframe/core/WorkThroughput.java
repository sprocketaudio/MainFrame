package net.sprocketgames.mainframe.core;

/** Estimates output from paid work over a bounded ten-second history. */
public final class WorkThroughput {
    private static final int WINDOW=20, HISTORY=10;
    private final long[] completed=new long[HISTORY];
    private long window=Long.MIN_VALUE, paid;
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
        if(window==Long.MIN_VALUE || current<window || current>window+1 || batchWork<=0)return 0;
        double work;
        if(current>window)work=paid/(double)WINDOW;
        else if(count==0)work=paid/(double)Math.max(1,Math.floorMod(tick,WINDOW)+1);
        else{
            long total=0;
            for(int i=0;i<count;i++)total+=completed[i];
            work=total/(double)(count*WINDOW);
        }
        return work*20*outputs/batchWork;
    }
}


