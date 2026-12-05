package net.sprocketgames.mainframe.terminal;

/** A short visual transition to measured work. Completed cycles and unavailable work snap immediately. */
final class ProductionProgress {
    private static final long TRANSITION_NANOS=110_000_000;
    private long paid, goal, completed, changedAt;
    private double from, to;
    private boolean animate;

    void sample(long paid,long goal,long completed,long now,boolean animate){
        if(this.paid==paid && this.goal==goal && this.completed==completed){
            this.animate=animate;
            return;
        }
        double next=goal<=0?0:Math.clamp((double)paid/goal,0,1);
        from=goal==this.goal && completed==this.completed && paid>this.paid?fraction(now):next;
        to=next;
        changedAt=now;
        this.paid=paid;
        this.goal=goal;
        this.completed=completed;
        this.animate=animate;
    }

    boolean available(){return goal>0;}
    double fraction(long now){
        return animate?from+(to-from)*Math.clamp((now-changedAt)/(double)TRANSITION_NANOS,0,1):to;
    }
}
