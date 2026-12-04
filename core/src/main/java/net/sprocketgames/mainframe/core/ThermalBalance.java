package net.sprocketgames.mainframe.core;

/** Provisional gameplay units. Conductance is per contact face per server tick. */
public record ThermalBalance(double ambient, double idleHeat, double workHeat, double natural,
        double fin, double contact, double contactLimit, double fluidFilm, double processorMass,
        double parallelMass, double conductorMass, double pipeMass, double ordinaryContact, double ordinaryLimit, double structureMass) {
    public static final ThermalBalance DEFAULT = new ThermalBalance(20,.008,.035,.0014,.00875,.085,1.5,.20,2,1,1.5,1,.006,.15,1.5);
    public ThermalBalance {
        if (!Double.isFinite(ambient)) throw new IllegalArgumentException("Invalid ambient temperature");
        for (double value : new double[]{idleHeat,workHeat,natural,fin,contact,contactLimit,fluidFilm,ordinaryContact,ordinaryLimit})
            if (!Double.isFinite(value) || value<0) throw new IllegalArgumentException("Invalid thermal rate");
        for (double value : new double[]{processorMass,parallelMass,conductorMass,pipeMass,structureMass})
            if (!Double.isFinite(value) || value<=0) throw new IllegalArgumentException("Invalid thermal mass");
    }
}
