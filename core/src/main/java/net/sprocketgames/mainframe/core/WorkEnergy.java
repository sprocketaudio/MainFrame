package net.sprocketgames.mainframe.core;

/** Prepaid energy in quarter FE, including partial payments for the next work unit. Energy is drawn before any work is granted. */
public final class WorkEnergy {
    public static final int QUARTERS_PER_FE=4;
    public static final int STARTER_COST=6;
    public static final int MODULAR_COST=QUARTERS_PER_FE;
    public static final int GRAPHICS_COST=3*QUARTERS_PER_FE;
    public static final int MATRIX_COST=4*QUARTERS_PER_FE;

    public static int idleDemand(int ratedMips,int ramBanks){
        return 1+Math.ceilDiv(ratedMips,8)+ramBanks;
    }

    public static double ratedCpu(int ratedMips,int ramBanks){
        return idleDemand(ratedMips,ramBanks)+Math.max(0,ratedMips-1)*(double)MODULAR_COST/QUARTERS_PER_FE;
    }

    private int credit;

    public int credit(){return credit;}
    public void restore(int value){credit=Math.clamp(value,0,Math.max(GRAPHICS_COST,MATRIX_COST)-1);}

    public int affordable(int fe,int cost){
        return (int)Math.min(Integer.MAX_VALUE,((long)fe*QUARTERS_PER_FE+credit)/cost);
    }

    public int pay(int requested,int cost,java.util.function.IntUnaryOperator draw){
        if(requested<=0)return 0;
        long required=(long)requested*cost-credit;
        int whole=(int)Math.min(Integer.MAX_VALUE,Math.max(0,(required+QUARTERS_PER_FE-1)/QUARTERS_PER_FE));
        long available=credit+(whole==0?0L:(long)draw.applyAsInt(whole)*QUARTERS_PER_FE);
        int paid=(int)Math.min(requested,available/cost);
        credit=(int)(available-(long)paid*cost);
        return paid;
    }
}
