package net.sprocketgames.mainframe.core;

/** A sealed computer's rechargeable internal buffer accepts FE and powers its program. */
public final class StarterPower {
    public static final int CAPACITY=64000;
    public static final int EVALUATION_COST=32;
    public static final int MANUFACTURING_MIPS=4;
    private int stored=CAPACITY;
    public int stored(){return stored;}
    public int accept(int offered,boolean simulate){
        int accepted=Math.clamp(offered,0,CAPACITY-stored);
        if(!simulate)stored+=accepted;
        return accepted;
    }
    public boolean spend(int cost){
        if(cost<0 || stored<cost)return false;
        stored-=cost;
        return true;
    }
    public void restore(int value){stored=Math.clamp(value,0,CAPACITY);}
}
