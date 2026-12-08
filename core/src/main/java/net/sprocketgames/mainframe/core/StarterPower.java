package net.sprocketgames.mainframe.core;

/** A sealed computer's rechargeable internal buffer accepts FE and powers its program. */
public final class StarterPower {
    public static final int CAPACITY=64000;
    public static final int MANUFACTURING_MIPS=4;
    private static final int SAMPLE_TICKS=20;
    public record Usage(int received,int consumed,int smelting,int automation,boolean powered){
        public boolean working(){return smelting>0 || automation>0;}
    }
    private final long[] sampleTicks=new long[SAMPLE_TICKS];
    private final int[] received=new int[SAMPLE_TICKS],consumed=new int[SAMPLE_TICKS],
            smelting=new int[SAMPLE_TICKS],automation=new int[SAMPLE_TICKS];
    private int stored=CAPACITY;
    private final WorkEnergy workEnergy=new WorkEnergy();
    public static final String WORK_CREDIT_KEY="mainframe_starter_work_credit";

    private int sample(long tick){
        int i=Math.floorMod(tick,SAMPLE_TICKS);
        if(sampleTicks[i]!=tick){
            sampleTicks[i]=tick;
            received[i]=consumed[i]=smelting[i]=automation[i]=0;
        }
        return i;
    }
    public void received(long tick,int amount){received[sample(tick)]+=amount;}
    public void consumed(long tick,int amount){consumed[sample(tick)]+=amount;}
    public int availableWork(long tick){
        int i=sample(tick);
        return MANUFACTURING_MIPS-smelting[i]-automation[i];
    }
    public void worked(long tick,int steps,boolean rule){
        (rule?automation:smelting)[sample(tick)]+=steps;
    }
    // Totals over the twenty-tick window. One paid step per tick equals one MIPS.
    public Usage usage(long tick){
        int in=0,draw=0,smelt=0,rules=0;
        for(int i=0;i<SAMPLE_TICKS;i++)if(sampleTicks[i]>tick-SAMPLE_TICKS && sampleTicks[i]<=tick){
            in+=received[i];draw+=consumed[i];smelt+=smelting[i];rules+=automation[i];
        }
        return new Usage(in,draw,smelt,rules,stored>0);
    }
    public int stored(){return stored;}
    public int workCredit(){return workEnergy.credit();}
    public int affordableWork(){return workEnergy.affordable(stored,WorkEnergy.STARTER_COST);}
    public int spendWork(int requested){
        return workEnergy.pay(Math.min(requested,affordableWork()),WorkEnergy.STARTER_COST,fe->spend(fe)?fe:0);
    }
    public int accept(int offered,boolean simulate){
        int accepted=Math.clamp(offered,0,CAPACITY-stored-(workEnergy.credit()>0?1:0));
        if(!simulate)stored+=accepted;
        return accepted;
    }
    public boolean spend(int cost){
        if(cost<0 || stored<cost)return false;
        stored-=cost;
        return true;
    }
    public void restore(int value){restore(value,0);}
    public void restore(int value,int credit){
        stored=Math.clamp(value,0,CAPACITY);
        workEnergy.restore(stored==CAPACITY?0:Math.clamp(credit,0,2));
    }
}
