package net.sprocketgames.mainframe.hardware.power;

import net.sprocketgames.mainframe.core.WorkEnergy;

/** Rolling forty-tick FE measurements from the physical power path. */
final class PowerMeter {
    private static final int WINDOW=40;
    record Tick(long incoming,int idle,int cpu,int gpu,long demandQuarters,long charge,int discharge,boolean deficit){}
    private final Tick[] ticks=new Tick[WINDOW];
    private int next,count;

    void sample(Tick tick){
        ticks[next]=tick;
        next=(next+1)%WINDOW;
        count=Math.min(count+1,WINDOW);
    }
    void clear(){
        next=count=0;
    }
    PowerSystem.Meter reading(){
        if(count==0)return new PowerSystem.Meter(0,0,0,0,0,0,0,false,false);
        long input=0,idle=0,cpu=0,gpu=0,demand=0,charge=0,discharge=0,olderNet=0,newerNet=0;
        int deficits=0;
        for(int age=0;age<count;age++){
            var tick=ticks[Math.floorMod(next-1-age,WINDOW)];
            input+=tick.incoming;idle+=tick.idle;cpu+=tick.cpu;gpu+=tick.gpu;
            demand+=tick.demandQuarters;charge+=tick.charge;discharge+=tick.discharge;
            if(tick.deficit)deficits++;
            if(age<WINDOW/2)newerNet+=tick.discharge-tick.charge;else olderNet+=tick.discharge-tick.charge;
        }
        double size=count;
        return new PowerSystem.Meter(input/size,idle/size,cpu/size,gpu/size,demand/(size*WorkEnergy.QUARTERS_PER_FE),
                charge/size,discharge/size,count==WINDOW && deficits>=30,count==WINDOW && olderNet>0 && newerNet>0);
    }
}
