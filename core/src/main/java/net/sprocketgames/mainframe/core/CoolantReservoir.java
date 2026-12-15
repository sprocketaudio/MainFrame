package net.sprocketgames.mainframe.core;

import java.util.List;
import java.util.OptionalDouble;

/** Well-mixed inventory. Steam stores total enthalpy, including its remaining phase energy. */
public final class CoolantReservoir {
    public record Fluid(String id,double specificHeat,double freshTemperature,double conductivity,double limit,
                        double minimum,double reference,double phaseHeat) {
        public Fluid(String id,double specificHeat,double freshTemperature,double conductivity,double limit){
            this(id,specificHeat,freshTemperature,conductivity,limit,Double.NEGATIVE_INFINITY,0,0);
        }
        public boolean steam(){return id.equals("mainframe:steam");}
        public double energyAt(double degrees){return reference+specificHeat*degrees;}
        double temperature(double energy,int volume){return Math.max(minimum,(energy/volume-reference)/specificHeat);}
        public double minimumEnergy(){return energyAt(minimum)-phaseHeat;}
        public double available(double temperature,double thermalMass){
            return Math.max(0,temperature-minimum+phaseHeat/specificHeat)*thermalMass;
        }
        public Fluid {
            if (id==null || id.isBlank() || !Double.isFinite(specificHeat) || specificHeat<=0
                    || !Double.isFinite(freshTemperature) || !Double.isFinite(limit) || freshTemperature>limit || freshTemperature<minimum || Double.isNaN(minimum) || !Double.isFinite(reference) || !Double.isFinite(phaseHeat) || phaseHeat<0
                    || !Double.isFinite(conductivity) || conductivity<=0)
                throw new IllegalArgumentException("Invalid coolant properties");
        }
        public double headroom(double temperature,double thermalMass){
            return Math.max(0,limit-temperature)*thermalMass;
        }
    }
    public static final Fluid WATER = new Fluid("minecraft:water",1,20,1,95);

    public static final double LATENT_HEAT=20;
    public static final Fluid STEAM=steamFor(WATER);
    public static Fluid steamFor(Fluid water){
        // At the floor the medium carries the sensible energy of boiling Water plus latent heat.
        double cp=.60;
        return new Fluid("mainframe:steam",cp,100,.80,Double.MAX_VALUE,100,
                water.energyAt(100)+LATENT_HEAT-cp*100,
                LATENT_HEAT+water.specificHeat()*Math.max(0,100-water.limit()));
    }

    /** An actual extracted volume. Its thermal energy travels with it. */
    public record Portion(Fluid fluid,int volume,double energy,double charge) {
        public Portion(Fluid fluid,int volume,double energy){this(fluid,volume,energy,0);}
        public Portion {
            if (fluid==null || volume<0 || !Double.isFinite(energy) || !Double.isFinite(charge) || charge<0 || volume==0 && (energy!=0 || charge!=0) || fluid.steam() && (charge!=0 || energy<volume*fluid.minimumEnergy()-1e-6))
                throw new IllegalArgumentException("Invalid coolant portion");
        }
        public static Portion at(Fluid fluid,int volume,double temperature) {
            if(temperature<fluid.minimum())throw new IllegalArgumentException("Below minimum fluid temperature");
            return new Portion(fluid,volume,volume*fluid.energyAt(temperature));
        }
        public double temperature() { return volume==0 ? fluid.freshTemperature() : fluid.temperature(energy,volume); }
    }

    public interface Exchanger {
        /** Add the heat received from this exchanger to the finite flow. */
        void exchange(Pass flow);
    }
    /** Issued only during circulation, and shared along a series of exchangers. */
    public static final class Pass {
        private Fluid fluid;
        private int volume;
        private double energy;
        private Pass() {}
        public int volume(){ return volume; }
        public double thermalMass(){ return volume*fluid.specificHeat(); }
        public double temperature(){ return fluid.temperature(energy,volume); }
        public Fluid fluid(){ return fluid; }
        // Keep the enthalpy deficit through splits and merges, even when every branch reads 100 C.
        double transportTemperature(){return (energy/volume-fluid.reference())/fluid.specificHeat();}
        public void absorb(double heat){
            if(volume==0 || !Double.isFinite(heat) || energy+heat<volume*fluid.minimumEnergy()-1e-6)throw new IllegalStateException("Invalid coolant exchange");
            energy+=heat;
        }
    }
    private final int capacity,rate;
    private Fluid fluid;
    private final Fluid water,steam;
    private double charge;
    private final Pass pass=new Pass();
    private int volume, circulated;
    private long tick=Long.MIN_VALUE;
    private double energy;
    public CoolantReservoir(Fluid fluid,int capacity,int rate){
        if(fluid==null || capacity<1 || rate<0)throw new IllegalArgumentException("Invalid reservoir");
        water=fluid.steam()?WATER:fluid;
        steam=fluid.steam()?fluid:steamFor(fluid);
        this.fluid=fluid;this.capacity=capacity;this.rate=rate;
    }
    public Fluid fluid(){return fluid;}
    public int capacity(){return capacity;}
    public int volume(){return volume;}
    public double energy(){return energy;}
    public int rate(){return rate;}
    public double temperature(){return volume==0 ? fluid.freshTemperature() : fluid.temperature(energy,volume);}

    public double charge(){return charge;}
    public double totalHeat(){return energy+charge;}
    public Portion snapshot(){return new Portion(fluid,volume,energy,charge);}
    public boolean accepts(Fluid type){
        return (type.equals(water) || type.equals(steam)) && (volume==0 || fluid.equals(type));
    }
    public Fluid medium(boolean vapour){return vapour?steam:water;}
    public double requiredHeat(){return volume*steam.energyAt(steam.minimum());}
    public double feedCost(){return steam.energyAt(steam.minimum())-water.energyAt(water.freshTemperature());}
    public double availableHeat(){
        return volume==0?0:Math.max(0,energy-volume*fluid.minimumEnergy());
    }
    public double condensation(){
        if(!fluid.steam() || volume==0)return 0;
        return Math.clamp((requiredHeat()-energy)/(volume*fluid.phaseHeat()),0,1);
    }
    // Change medium only between passes, after all branches have returned their energy.
    public boolean condense(){
        if(pass.volume!=0 || !fluid.steam() || volume==0 || availableHeat()>1e-6)return false;
        fluid=water;
        return true;
    }
    public double progress(){
        if(fluid.steam() && volume>0)return 1;
        double start=volume*water.energyAt(water.freshTemperature());
        return volume==0?0:Math.clamp((totalHeat()-start)/(requiredHeat()-start),0,1);
    }
    // Only the combustion pass can deposit phase energy. End the pass before changing medium.
    public void deposit(double heat){
        if(fluid.steam() || volume==0 || !Double.isFinite(heat) || heat<0)throw new IllegalStateException("Invalid phase heat");
        charge+=heat;
    }
    public boolean commission(){
        if(pass.volume!=0 || fluid.steam() || charge<=0 || totalHeat()<requiredHeat())return false;
        energy+=charge;charge=0;fluid=steam;
        return true;
    }

    /** Heat exchanged through a driven external contact, without moving fluid between inventories. */
    public void adjustHeat(double heat){
        if(volume==0 || pass.volume!=0 || !Double.isFinite(heat) || energy+heat<volume*fluid.minimumEnergy()-1e-6)throw new IllegalStateException("Unavailable coolant inventory");
        energy+=heat;
    }
    public int fill(Portion offered) {
        if(pass.volume!=0 || !accepts(offered.fluid()))return 0;
        int accepted=Math.min(capacity-volume,offered.volume());
        if(accepted>0){
            fluid=offered.fluid();
            double fraction=(double)accepted/offered.volume();
            energy+=offered.energy()*fraction;charge+=offered.charge()*fraction;volume+=accepted;
        }
        return accepted;
    }
    public int drainable(long reserve){
        int amount=(int)Math.max(0,volume-Math.max(0,reserve));
        if(!fluid.steam() || energy>=requiredHeat())return amount;
        return Math.min(amount,(int)Math.floor(availableHeat()/fluid.phaseHeat()));
    }
    // External fluid handlers carry ordinary Steam at 100 C. Keep any deficit in the
    // remaining inventory rather than exporting and refilling it as fully paid Steam.
    public void drainExternal(int requested){
        int amount=Math.clamp(requested,0,drainable(0));
        if(amount==0 || pass.volume!=0)return;
        if(!fluid.steam() || energy>=requiredHeat()){
            extract(amount);
            return;
        }
        energy-=amount*fluid.energyAt(fluid.minimum());
        volume-=amount;
        condense();
    }
    public int fillWater(int requested){
        return fill(Portion.at(water,Math.clamp(requested,0,capacity-volume),water.freshTemperature()));
    }
    public Portion extract(int requested) {
        int taken=pass.volume==0 ? Math.clamp(requested,0,volume) : 0;
        double removed=taken==0 ? 0 : energy*((double)taken/volume);
        double extracted=taken==0?0:charge*((double)taken/volume);
        volume-=taken;energy-=removed;charge-=extracted;
        return new Portion(fluid,taken,removed,extracted);
    }
    /** Trusted save/load and transactional rollback of this tank's exact inventory. */
    public void restore(Portion stored) {
        if(pass.volume!=0 || (!water.equals(stored.fluid()) && !steam.equals(stored.fluid())) || stored.volume()>capacity)
            throw new IllegalArgumentException("Incompatible inventory");
        fluid=stored.fluid();volume=stored.volume();energy=stored.energy();charge=stored.charge();
    }
    public OptionalDouble circulate(long now,int requested,Exchanger route) {
        if(route==null)return OptionalDouble.empty();
        int flow=grant(now,requested);
        return flow==0 ? OptionalDouble.empty() : OptionalDouble.of(exchange(flow,energy/volume,route));
    }

    /** Independent takeoffs draw from the same mixture before any branch returns its heat. */
    public int circulateParallel(long now, int requested, List<? extends Exchanger> branches, int first) {
        if(branches.isEmpty())return 0;
        int total=grant(now,requested);
        if(total==0)return 0;
        double inletEnergyPerUnit=energy/volume;
        int remaining=total, count=branches.size();
        for(int i=0;i<count && remaining>0;i++){
            int portion=Math.ceilDiv(remaining,count-i);
            exchange(portion,inletEnergyPerUnit,branches.get((first+i)%count));
            remaining-=portion;
        }
        return total;
    }

    private int grant(long now,int requested) {
        if(pass.volume!=0 || now<tick || requested<=0)return 0;
        if(now!=tick){tick=now;circulated=0;}
        int flow=Math.min(requested,Math.max(0,Math.min(volume,rate)-circulated));
        circulated+=flow;
        return flow;
    }

    private double exchange(int flow,double inletEnergyPerUnit,Exchanger route) {
        pass.fluid=fluid;pass.volume=flow;
        double offered=inletEnergyPerUnit*flow;
        pass.energy=offered;
        try {
            route.exchange(pass);
            return pass.temperature();
        } finally {
            energy+=pass.energy-offered;
            pass.volume=0;
        }
    }
}
