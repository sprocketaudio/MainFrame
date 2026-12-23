package net.sprocketgames.mainframe.terminal;

/** Replay server reports with a deterministic render clock. */
public final class ProductionProgressCheck {
    private static final long MS=1_000_000L;
    public static void main(String[] args) {
        var fast=new ProductionProgress();
        fast.sampleMachine(75,100,0,0,true,"Working");
        assert fast.fraction(0)==0 : "first report jumped";
        int wraps=0;
        double prev=0;
        for(int tick=0;tick<1800;tick+=5){
            if(tick>0 && tick%150==0){
                double before=fast.fraction(tick*MS);
                fast.sampleMachine(75,100,tick/150,tick*MS,true,"Working");
                assert Math.abs(before-fast.fraction(tick*MS))<1e-8 : "report reset the bar";
            }
            double f=fast.fraction(tick*MS);
            if(f<prev)wraps++;
            double step=f-prev+(f<prev?1:0);
            assert tick==0 || step>0 && step<.04 : "jump or freeze";
            prev=f;
        }
        assert wraps>=9 && wraps<=11;
        var lane=new ProductionProgress();
        lane.sampleLane(75,100,0,0,true,"Working");
        assert lane.laneFraction(100*MS,0)<1;
        assert lane.laneFraction(125*MS,1)==1 : "slot advanced before bar";
        lane.sampleLane(25,100,1,150*MS,true,"Working");
        assert lane.laneFraction(150*MS,1)==1 : "completion skipped last segment";
        assert lane.laneFraction(225*MS,1)<=.25 : "replayed previous batch";
        lane.sampleLane(0,100,2,300*MS,true,"Waiting");
        assert lane.laneFraction(300*MS,2)==1;
        assert lane.laneFraction(450*MS,2)==0;
        var scan=new ProductionProgress();
        for(int t=0;t<=1500;t+=150)scan.sampleMachine(t,2000,0,t*MS,true,"working");
        double first=scan.fraction(1500*MS);
        double second=scan.fraction(1625*MS);
        double third=scan.fraction(1750*MS);
        assert first<second && second<third && third<=.75;
        assert Math.abs((second-first)-(third-second))<1e-8 : "uneven scan";
        scan.sampleMachine(1500,2000,0,1800*MS,true,"cpu");
        assert !scan.stalled() && scan.fraction(2450*MS)==.75;
        scan.sampleMachine(1500,2000,0,2450*MS,true,"cpu");
        assert scan.stalled();
        scan.sampleMachine(1600,2000,0,2600*MS,true,"working");
        assert !scan.stalled();
        scan.sampleMachine(0,2000,1,2750*MS,false,"working");
        assert scan.fraction(2750*MS)==0;
        System.out.println("PASS machine sweeps, late reports, stall and reduced motion");
    }
}
