package net.sprocketgames.mainframe.core;

/** Converts processing work per tick to work per second at the nominal tick rate. */
public final class ProcessingCapacity {
    public static long workPerSecond(int mips){return Math.max(0,(long)mips)*20;}
    public static double workPerSecond(double mips){return Math.max(0,mips)*20;}
    private ProcessingCapacity(){}
}
