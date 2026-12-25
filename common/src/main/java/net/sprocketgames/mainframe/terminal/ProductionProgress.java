package net.sprocketgames.mainframe.terminal;

/** Smooths measured work. Only reported completions allow a machine to wrap. */
final class ProductionProgress {
    private static final long TRANSITION_NANOS=110_000_000;
    // Production reports normally arrive every three ticks. Leave room for one late report.
    private static final long POLL_NANOS=150_000_000, BUFFER_NANOS=2*POLL_NANOS;
    private static final long STALL_NANOS=850_000_000, FINISH_NANOS=40_000_000;
    private long paid, goal, completed, changedAt;
    private long duration=TRANSITION_NANOS;
    private double from, to, reported;
    private boolean animate, sampled, stalled, ending;

    void sample(long paid,long goal,long completed,long now,boolean animate){
        update(paid,goal,completed,now,animate,false,false);
    }

    private long fullUntil;
    private int lastOutput=-1;
    private boolean paced;
    private long completionUntil;

    void sampleProduction(long paid,long goal,long completed,long now,boolean animate,String status){
        boolean sameBatch=sampled && completed==this.completed && goal==this.goal;
        boolean finished=sampled && completed>this.completed;
        long previousPaid=this.paid;
        long interval=now-changedAt;
        double visible=position(now);
        update(paid,goal,completed,now,animate,false,false);
        paced=true;
        if(!animate || goal<=0 && !finished){
            completionUntil=0;
            return;
        }
        if(finished){
            completionUntil=now+FINISH_NANOS;
            from=0;
            to=reported;
            changedAt=completionUntil;
            duration=POLL_NANOS;
        }else if(sameBatch && paid>previousPaid && interval>0){
            from=Math.min(Math.nextDown(1.0),visible);
            to=Math.max(from,Math.min(Math.nextDown(1.0),reported+(double)(paid-previousPaid)/goal));
            duration=Math.clamp(interval,50_000_000,BUFFER_NANOS);
        }else if(!sameBatch){
            from=0;
            to=Math.min(Math.nextDown(1.0),reported);
            duration=50_000_000;
        }else if(sameBatch && paid==previousPaid && !"working".equalsIgnoreCase(status)){
            from=to=Math.max(reported,visible);
            stalled=paid>0 && paid<goal && interval>=STALL_NANOS;
        }
    }

    void sampleLane(long paid,long goal,long completed,long now,boolean animate,String status){
        boolean finished=sampled && completed>this.completed;
        sampleMachine(paid,goal,completed,now,animate,status);
        if(finished && animate){
            // The output is already visible. Start the next sweep without replaying the previous one.
            fullUntil=now+FINISH_NANOS;
            from=0;
            to=reported;
            ending=false;
            duration=POLL_NANOS;
        }
    }

    double laneFraction(long now,int output){
        // Slot synchronisation can precede the work report.
        if(animate && lastOutput>=0 && output>lastOutput)fullUntil=now+FINISH_NANOS;
        lastOutput=output;
        return animate && now<fullUntil?1:fraction(now);
    }

    void sampleMachine(long paid,long goal,long completed,long now,boolean animate,String status){
        update(paid,goal,completed,now,animate,true,"working".equalsIgnoreCase(status));
    }

    private void update(long paid,long goal,long completed,long now,boolean animate,boolean machine,boolean working){
        boolean sameCycle=sampled && goal==this.goal && completed==this.completed;
        if(sameCycle && paid==this.paid){
            // Only a fresh server report can confirm a stall.
            if(machine && !working && paid>0 && paid<goal && now-changedAt>=STALL_NANOS)stalled=true;
            this.animate=animate;
            return;
        }
        stalled=false;
        double next=goal<=0?0:Math.clamp((double)paid/goal,0,1);
        boolean finished=machine && sampled && completed>this.completed;
        boolean starting=machine && (!sampled || this.goal==0 && completed==this.completed);
        boolean advancing=sameCycle && paid>this.paid;
        double current=position(now);
        ending=false;
        if(!machine){
            from=advancing?current:next;
            to=next;
            duration=TRANSITION_NANOS;
        }else if(finished || advancing || starting && working){
            // Count whole sweeps separately from the fraction. 75% followed by
            // 75% and another output still represents a full batch of work.
            int shown=(int)current;
            int pending=(int)Math.round(to-reported)-shown;
            from=current-shown;
            // Coalesce excess completions rather than replaying old batches.
            // A reported 100% is still the current batch until output commits.
            to=Math.clamp(pending+(finished?1:0),0,2)+next;
            // When every report contains a whole batch with no partial work,
            // pace each sweep to the observed interval between reports.
            boolean whole=finished && paid==0 && this.paid==0;
            duration=whole?Math.clamp(now-changedAt,POLL_NANOS,BUFFER_NANOS):BUFFER_NANOS;
            ending=finished && !working && paid==0;
            if(ending){
                to=1;
                duration=POLL_NANOS;
            }
        }else{
            from=to=next;
        }
        reported=next;
        changedAt=now;
        this.paid=paid;
        this.goal=goal;
        this.completed=completed;
        this.animate=animate;
        sampled=true;
    }

    boolean stalled(){return stalled;}
    boolean available(){return goal>0;}
    private double position(long now){
        if(!animate || now-changedAt>=duration)return to;
        return from+(to-from)*Math.clamp((now-changedAt)/(double)duration,0,1);
    }
    double fraction(long now){
        double position=position(now);
        if(paced)return animate && now<completionUntil?1:position;
        if(position==to){
            if(ending && animate && now-changedAt<duration+FINISH_NANOS)return 1;
            return reported;
        }
        return position-Math.floor(position);
    }
}
