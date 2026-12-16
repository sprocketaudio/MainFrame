package net.sprocketgames.mainframe.manufacturing;

/** CPU and GPU callbacks can both pay for work in the same server tick. */
final class FieldEnergy {
    static final int COST=32, CAPACITY=4096;
    private int stored;
    private long lastPaid=-1_000_000L;

    int stored(){return stored;}
    void restore(int value){stored=Math.clamp(value,0,CAPACITY);}
    int receive(int amount,boolean simulate){
        int accepted=Math.clamp(amount,0,CAPACITY-stored);
        if(!simulate)stored+=accepted;
        return accepted;
    }
    long lastPaid(){return lastPaid;}
    boolean ready(long tick){return stored>=COST || lastPaid==tick;}
    boolean spend(long tick){
        if(lastPaid==tick)return false;
        if(stored<COST)throw new IllegalStateException("Unfunded field work");
        stored-=COST;
        lastPaid=tick;
        return true;
    }
}
