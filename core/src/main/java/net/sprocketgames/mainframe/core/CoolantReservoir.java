package net.sprocketgames.mainframe.core;

import java.util.List;
import java.util.OptionalDouble;

/** A well-mixed, insulated inventory. Only filling, draining or a driven pass changes its energy. */
public final class CoolantReservoir {
    public record Fluid(String id,double specificHeat,double freshTemperature,double conductivity) {
        public Fluid {
            if (id==null || id.isBlank() || !Double.isFinite(specificHeat) || specificHeat<=0
                    || !Double.isFinite(freshTemperature) || !Double.isFinite(conductivity) || conductivity<=0)
                throw new IllegalArgumentException("Invalid coolant properties");
        }
    }
    public static final Fluid WATER = new Fluid("minecraft:water",1,20,1);

    /** An actual extracted volume. Its thermal energy travels with it. */
    public record Portion(Fluid fluid,int volume,double energy) {
        public Portion {
            if (fluid==null || volume<0 || !Double.isFinite(energy) || volume==0 && energy!=0)
                throw new IllegalArgumentException("Invalid coolant portion");
        }
        public static Portion at(Fluid fluid,int volume,double temperature) {
            return new Portion(fluid,volume,volume*fluid.specificHeat()*temperature);
        }
        public double temperature() { return volume==0 ? fluid.freshTemperature() : energy/(volume*fluid.specificHeat()); }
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
        public double temperature(){ return energy/thermalMass(); }
        public double conductivity(){ return fluid.conductivity(); }
        public void absorb(double heat){
            if(volume==0 || !Double.isFinite(heat))throw new IllegalStateException("Invalid coolant exchange");
            energy+=heat;
        }
    }
    private final int capacity,rate;
    private final Fluid fluid;
    private final Pass pass=new Pass();
    private int volume, circulated;
    private long tick=Long.MIN_VALUE;
    private double energy;
    public CoolantReservoir(Fluid fluid,int capacity,int rate){
        if(fluid==null || capacity<1 || rate<0)throw new IllegalArgumentException("Invalid reservoir");
        this.fluid=fluid;this.capacity=capacity;this.rate=rate;
    }
    public Fluid fluid(){return fluid;}
    public int capacity(){return capacity;}
    public int volume(){return volume;}
    public double energy(){return energy;}
    public int rate(){return rate;}
    public double temperature(){return volume==0 ? fluid.freshTemperature() : energy/(volume*fluid.specificHeat());}
    public int fill(Portion offered) {
        if(pass.volume!=0 || !fluid.equals(offered.fluid()))return 0;
        int accepted=Math.min(capacity-volume,offered.volume());
        if(accepted>0){energy+=offered.energy()*((double)accepted/offered.volume());volume+=accepted;}
        return accepted;
    }
    /** Standardised exports carry the nominal heat. The remaining removed energy is conversion loss. */
    public record Export(Portion delivered,double conversionLoss){}
    public int exportable(long reserve,double nominalTemperature){
        if(volume==0 || temperature()<nominalTemperature)return 0;
        return (int)Math.max(0,volume-Math.max(0,reserve));
    }
    public Export exportHot(int request,long reserve,double nominalTemperature){
        var removed=extract(Math.min(request,exportable(reserve,nominalTemperature)));
        var delivered=Portion.at(fluid,removed.volume(),nominalTemperature);
        return new Export(delivered,Math.max(0,removed.energy()-delivered.energy()));
    }
    public Portion extract(int requested) {
        int taken=pass.volume==0 ? Math.clamp(requested,0,volume) : 0;
        double removed=taken==0 ? 0 : energy*((double)taken/volume);
        volume-=taken;energy-=removed;
        return new Portion(fluid,taken,removed);
    }
    /** Trusted save/load and transactional rollback of this tank's exact inventory. */
    public void restore(Portion stored) {
        if(pass.volume!=0 || !fluid.equals(stored.fluid()) || stored.volume()>capacity)
            throw new IllegalArgumentException("Incompatible inventory");
        volume=stored.volume();energy=stored.energy();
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
