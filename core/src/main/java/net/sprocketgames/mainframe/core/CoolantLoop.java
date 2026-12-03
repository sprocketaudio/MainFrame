package net.sprocketgames.mainframe.core;

import java.util.Arrays;
import java.util.stream.IntStream;

/** Cached pressure and heat transport for one connected supply-to-return pipe network. */
public final class CoolantLoop implements CoolantReservoir.Exchanger {
    @FunctionalInterface
    public interface Contact {
        double exchange(double temperature, double thermalMass, double conductivity);
    }

    private final int[][] adjacent;
    private final PipeFlow flow;
    private final int supply, outlet;
    private final Contact[] contacts;
    private final double[] energy, temperature, transferred;

    public CoolantLoop(int[][] adjacent, int supply, int outlet, Contact[] contacts) {
        this.adjacent = adjacent;
        this.supply = supply;
        this.outlet = outlet;
        this.contacts = contacts;
        flow = new PipeFlow(adjacent, supply, outlet, IntStream.range(0, adjacent.length).toArray());
        energy = new double[adjacent.length];
        temperature = new double[adjacent.length];
        transferred = new double[adjacent.length];
    }

    public boolean complete() { return Math.abs(fraction(outlet) - 1) < 1e-6; }
    public double fraction(int pipe) { return flow.fraction[pipe]; }
    public double temperature(int pipe) { return temperature[pipe]; }
    public double transferred(int pipe) { return transferred[pipe]; }

    public boolean flowsTo(int from, int to) {
        if (fraction(from) <= 0) return false;
        for (int i = 0; i < adjacent[from].length; i++) {
            if (adjacent[from][i] == to) return flow.shares[from][i] > 0;
        }
        return false;
    }

    @Override public void exchange(CoolantReservoir.Pass pass) {
        Arrays.fill(energy, 0);
        double mass = pass.thermalMass();
        energy[supply] = mass * pass.temperature();
        double total = 0;
        for (int pipe : flow.order) {
            double localMass = mass * fraction(pipe);
            if (localMass <= 0) continue;
            double heat = contacts[pipe] == null ? 0 :
                    contacts[pipe].exchange(energy[pipe] / localMass, localMass, pass.conductivity());
            transferred[pipe] = heat;
            total += heat;
            energy[pipe] += heat;
            temperature[pipe] = energy[pipe] / localMass;
            for (int i = 0; i < adjacent[pipe].length; i++) {
                energy[adjacent[pipe][i]] += energy[pipe] * flow.shares[pipe][i];
            }
        }
        pass.absorb(total);
    }
}
