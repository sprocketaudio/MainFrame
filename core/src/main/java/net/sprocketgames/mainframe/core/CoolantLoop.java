package net.sprocketgames.mainframe.core;

import java.util.Arrays;
import java.util.function.BiPredicate;
import java.util.stream.IntStream;

/** Cached pressure and heat transport for one connected supply-to-return pipe network. */
public final class CoolantLoop implements CoolantReservoir.Exchanger {
    @FunctionalInterface
    public interface Contact {
        double exchange(double temperature, double thermalMass, CoolantReservoir.Fluid fluid);
    }

    private final int[][] adjacent;
    private final PipeFlow flow;
    private final int supply, outlet;
    private final Contact[] contacts;
    private final double[] energy, temperature, transferred;
    private final double[] additions, downstreamPeak, downstreamLow;
    private boolean peakDirty;
    private double passMass;
    private double minimum=Double.NEGATIVE_INFINITY;

    public CoolantLoop(int[][] adjacent, int supply, int outlet, Contact[] contacts) {
        this(adjacent,supply,outlet,contacts,(from,to)->true);
    }

    public CoolantLoop(int[][] adjacent, int supply, int outlet, Contact[] contacts,
                      BiPredicate<Integer,Integer> allows) {
        this.adjacent = adjacent;
        this.supply = supply;
        this.outlet = outlet;
        this.contacts = contacts;
        flow = new PipeFlow(adjacent, supply, outlet, IntStream.range(0, adjacent.length).toArray(),allows);
        energy = new double[adjacent.length];
        temperature = new double[adjacent.length];
        transferred = new double[adjacent.length];
        additions = new double[adjacent.length];
        downstreamPeak = new double[adjacent.length];
        downstreamLow = new double[adjacent.length];
    }

    public boolean complete() { return Math.abs(fraction(outlet) - 1) < 1e-6; }
    public double fraction(int pipe) { return flow.fraction[pipe]; }
    public double temperature(int pipe) { return Math.max(minimum,temperature[pipe]); }
    /** Phase energy still missing from the fluid entering this contact during exchange. */
    public double phaseRoom(int pipe){
        return Math.max(0,minimum*passMass*fraction(pipe)-energy[pipe]);
    }
    public double transferred(int pipe) { return transferred[pipe]; }
    public double returnTemperature() { return temperature(outlet); }

    public boolean flowsTo(int from, int to) {
        if (fraction(from) <= 0) return false;
        for (int i = 0; i < adjacent[from].length; i++) {
            if (adjacent[from][i] == to) return flow.shares[from][i] > 0;
        }
        return false;
    }

    @Override public void exchange(CoolantReservoir.Pass pass) {
        Arrays.fill(energy, 0);
        double mass = passMass = pass.thermalMass();
        // Transport heat relative to the fluid reference. During condensation this
        // coordinate drops below the physical temperature, which remains at the minimum.
        minimum=pass.fluid().minimum();
        energy[supply] = mass * pass.transportTemperature();
        double total = 0;
        for (int pipe : flow.order) {
            double localMass = mass * fraction(pipe);
            if (localMass <= 0) continue;
            double heat = contacts[pipe] == null ? 0 :
                    contacts[pipe].exchange(Math.max(minimum,energy[pipe] / localMass), localMass, pass.fluid());
            transferred[pipe] = heat;
            total += heat;
            energy[pipe] += heat;
            temperature[pipe] = energy[pipe] / localMass;
            for (int i = 0; i < adjacent[pipe].length; i++) {
                energy[adjacent[pipe][i]] += energy[pipe] * flow.shares[pipe][i];
            }
        }
        pass.absorb(total);
        peakDirty=true;
    }

    // Later exchanges propagate downstream. Even a branch receiving the full
    // temperature rise must leave room for heat already added along its path.
    private void bounds(){
        if(peakDirty){
            for(int j=flow.order.length-1;j>=0;j--){
                int i=flow.order[j];
                double peak=temperature[i],low=peak;
                for(int n=0;n<adjacent[i].length;n++)
                    if(flow.shares[i][n]>0){
                        peak=Math.max(peak,downstreamPeak[adjacent[i][n]]);
                        low=Math.min(low,downstreamLow[adjacent[i][n]]);
                    }
                downstreamLow[i]=low;
                downstreamPeak[i]=peak;
            }
            peakDirty=false;
        }
    }

    public double availableHeat(int pipe,CoolantReservoir.Fluid fluid){
        if(!Double.isFinite(fluid.minimum()))return Double.POSITIVE_INFINITY;
        bounds();
        return fluid.available(downstreamLow[pipe],passMass*fraction(pipe));
    }

    public double receivingCapacity(int pipe,CoolantReservoir.Fluid fluid){
        bounds();
        return fluid.headroom(downstreamPeak[pipe],passMass*fraction(pipe));
    }

    /** Propagate quantified cross-circuit heat to the downstream portion of a completed pass. */
    public void applyContactHeat(int pipe,double heat){
        queueContactHeat(pipe,heat);
        flushContactHeat();
    }

    public void queueContactHeat(int pipe,double heat){
        if(passMass>0 && fraction(pipe)>0)additions[pipe]+=heat;
    }

    /** Transport the combined results of contacts sampled at the same point in the tick. */
    public void flushContactHeat(){
        peakDirty=true;
        for(int i:flow.order){
            double heat=additions[i];
            if(heat==0)continue;
            additions[i]=0;
            temperature[i]+=heat/(passMass*fraction(i));
            for(int n=0;n<adjacent[i].length;n++)additions[adjacent[i][n]]+=heat*flow.shares[i][n];
        }
    }
}
