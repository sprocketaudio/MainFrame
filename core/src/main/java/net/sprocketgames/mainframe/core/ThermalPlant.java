package net.sprocketgames.mainframe.core;

/** Balance and energy accounting for industrial contacts on closed coolant loops. */
public final class ThermalPlant {
    public static final int MAX_PARTS=256, OUTPUT_RATE=PowerAssembly.STANDARD_RATE;
    // Conversion precedes export. Reserve one tick for every possible output
    // after accounting for the controller and at least one cell.
    public static final int BUFFER=(MAX_PARTS-2)*OUTPUT_RATE;
    public static final double HU_PER_FE=.01875;
    public static final double CHAMBER_MASS=8, CHAMBER_CONTACT=1.0;
    public static final double COAL_CONTACT=1.25, SALTS_CONTACT=2.2;
    // Driven pipe banks use a wetted exchanger. Dry package fins and starter generators stay passive.
    public static final double CELL_CONTACT=.60;
    public static double bankFilm(ThermalBalance balance){return 12*balance.fluidFilm();}
    public static double bankSurface(ThermalBalance balance,int air,int fins){
        return air*balance.natural()+fins*96*balance.fin();
    }
    public static final double MIN_CHAMBER_FLOW=1, SALTS_STEAM_LIMIT=200;
    public enum Fuel {
        COAL("minecraft:coal",160,136,220),
        CHARCOAL("minecraft:charcoal",160,136,220),
        SALTS("mainframe:cinder_salts",220,288,360),
        COAL_BLOCK("minecraft:coal_block",9*COAL.ticks,COAL.heat,COAL.temperature),
        CHARCOAL_BLOCK("#c:storage_blocks/charcoal",9*CHARCOAL.ticks,CHARCOAL.heat,CHARCOAL.temperature);

        public final String item;
        public final int ticks, heat, temperature;
        Fuel(String item,int ticks,int heat,int temperature){
            this.item=item;this.ticks=ticks;this.heat=heat;this.temperature=temperature;
        }

        public double restoreBurn(double savedHeat,double legacyTicks){
            // Old saves counted full-fire ticks. Convert once at the original firing rate.
            double oldRate=this==SALTS?72:48;
            double oldTicks=this==SALTS?600:400;
            double energy=Double.isNaN(savedHeat)?legacyTicks*oldRate:savedHeat;
            return Double.isFinite(energy)?Math.clamp(energy,0,Math.max(ticks*heat,oldTicks*oldRate))/heat:0;
        }
    }

    public record Conversion(int electricity,double drawn,double rejected){
        public static final Conversion IDLE=new Conversion(0,0,0);
        public void apply(CoolantReservoir hot,CoolantReservoir cold){
            if(electricity>0){hot.adjustHeat(-drawn);cold.adjustHeat(rejected);}
        }
    }
    public record Burn(double temperature,double delivered,double fired){}

    private ThermalPlant(){}

    /** A single passing volume on each side, with full contact and unrestricted electrical uptake. */
    public static int referenceOutput(CoolantReservoir.Fluid source,CoolantReservoir.Fluid sink,
                                      int flow,double contact,double hot,double cold){
        if(flow<=0)return 0;
        var a=new CoolantReservoir(source,flow,flow);
        var b=new CoolantReservoir(sink,flow,flow);
        a.fill(CoolantReservoir.Portion.at(source,flow,hot));
        b.fill(CoolantReservoir.Portion.at(sink,flow,cold));
        return potential(a,b,flow,flow,contact,contact,Integer.MAX_VALUE,hot,cold,Double.POSITIVE_INFINITY).electricity();
    }

    public static double transfer(double difference,double mass,double conductance){
        if(mass<=0 || conductance<=0)return 0;
        return difference*mass*(-Math.expm1(-conductance/mass));
    }

    public static Burn burn(Fuel fuel,double chamber,double inlet,double mass,CoolantReservoir.Fluid fluid){
        return burn(fuel,chamber,inlet,mass,fluid,fuel.heat);
    }

    public static Burn burn(Fuel fuel,double chamber,double inlet,double mass,CoolantReservoir.Fluid fluid,double budget){
        return burn(fuel,chamber,inlet,mass,fluid,budget,0);
    }

    public static Burn burn(Fuel fuel,double chamber,double inlet,double mass,CoolantReservoir.Fluid fluid,double budget,double phaseRoom){
        if(fluid.steam() && fuel!=Fuel.SALTS)return new Burn(chamber,0,0);
        double room=fluid.steam()?Math.max(0,SALTS_STEAM_LIMIT-inlet)*mass:fluid.headroom(inlet,mass);
        if(fuel==Fuel.SALTS)room+=phaseRoom;
        // At the Steam outlet limit only the isolated boiling load can still accept heat.
        if(fluid.steam() && phaseRoom>0 && inlet>=SALTS_STEAM_LIMIT)inlet=fluid.minimum();
        if(mass<MIN_CHAMBER_FLOW*fluid.specificHeat() || room<=0 || inlet>=Math.max(chamber,fuel.temperature))return new Burn(chamber,0,0);
        // A zero budget transfers stored chamber heat after firing has stopped.
        double contact=budget<=0?CHAMBER_CONTACT:fuel==Fuel.SALTS?SALTS_CONTACT:COAL_CONTACT;
        double coupling=transfer(1,1/(1/mass+1/CHAMBER_MASS),contact*fluid.conductivity());
        // Stop firing if stored chamber heat alone can fill the passing volume.
        double useful=Math.max(0,inlet+room/coupling-chamber)*CHAMBER_MASS;
        double fired=Math.min(Math.min(budget,fuel.heat),Math.min(useful,Math.max(0,fuel.temperature-chamber)*CHAMBER_MASS));
        double hot=chamber+fired/CHAMBER_MASS;
        double delivered=Math.min(room,Math.max(0,hot-inlet)*coupling);
        return new Burn(hot-delivered/CHAMBER_MASS,delivered,fired);
    }

    public static Conversion convert(CoolantReservoir hot,CoolantReservoir cold,double hotFlow,double coldFlow,
                                     double hotContact,double coldContact,int room){
        return convert(hot,cold,hotFlow,coldFlow,hotContact,coldContact,room,hot.temperature(),cold.temperature());
    }

    public static Conversion convert(CoolantReservoir hot,CoolantReservoir cold,double hotFlow,double coldFlow,
                                     double hotContact,double coldContact,int room,double hotTemperature,double coldTemperature){
        return convert(hot,cold,hotFlow,coldFlow,hotContact,coldContact,room,hotTemperature,coldTemperature,Double.POSITIVE_INFINITY);
    }

    public static Conversion convert(CoolantReservoir hot,CoolantReservoir cold,double hotFlow,double coldFlow,
                                     double hotContact,double coldContact,int room,double hotTemperature,double coldTemperature,double capacity){
        return convert(hot,cold,hotFlow,coldFlow,hotContact,coldContact,room,hotTemperature,coldTemperature,capacity,Double.POSITIVE_INFINITY);
    }

    public static Conversion convert(CoolantReservoir hot,CoolantReservoir cold,double hotFlow,double coldFlow,
                                     double hotContact,double coldContact,int room,double hotTemperature,double coldTemperature,
                                     double capacity,double supply){
        var result=potential(hot,cold,hotFlow,coldFlow,hotContact,coldContact,room,hotTemperature,coldTemperature,capacity,supply);
        result.apply(hot,cold);
        return result;
    }

    public static Conversion potential(CoolantReservoir hot,CoolantReservoir cold,double hotFlow,double coldFlow,
                                       double hotContact,double coldContact,int room,double hotTemperature,double coldTemperature,double capacity){
        return potential(hot,cold,hotFlow,coldFlow,hotContact,coldContact,room,hotTemperature,coldTemperature,capacity,Double.POSITIVE_INFINITY);
    }

    public static Conversion potential(CoolantReservoir hot,CoolantReservoir cold,double hotFlow,double coldFlow,
                                       double hotContact,double coldContact,int room,double hotTemperature,double coldTemperature,
                                       double capacity,double supply){
        if(hot==cold || hot.volume()==0 || cold.volume()==0 || room<=0)return Conversion.IDLE;
        double difference=hotTemperature-coldTemperature;
        if(!(difference>0) || coldTemperature<=-273.15 || !Double.isFinite(hotTemperature))return Conversion.IDLE;
        double hotMass=hotFlow*hot.fluid().specificHeat(), coldMass=coldFlow*cold.fluid().specificHeat();
        if(hotMass<=0 || coldMass<=0)return Conversion.IDLE;
        double efficiency=.60*difference/(hotTemperature+273.15);
        double transfer=Math.min(
                transfer(difference,hotMass,hotContact*hot.fluid().conductivity()),
                transfer(difference,coldMass,coldContact*cold.fluid().conductivity()));
        // Bound the exchange by equilibrium of the two flowing portions.
        double heat=Math.min(transfer,difference/(1/hotMass+1/coldMass));
        // Routed contacts already account for the phase energy remaining in this branch.
        // A direct takeoff receives its proportional share of the mixed tank.
        if(supply==Double.POSITIVE_INFINITY && hot.fluid().steam() && hot.condensation()>0)
            supply=hot.availableHeat()*hotFlow/hot.volume();
        heat=Math.min(heat,Math.min(supply,hot.fluid().available(hotTemperature,hotMass)));
        heat=Math.min(heat,hot.availableHeat());
        double available=Math.min(capacity,cold.fluid().headroom(coldTemperature,coldMass));
        heat=Math.min(heat,available/(1-efficiency));
        int generated=Math.min(room,(int)(heat*efficiency/HU_PER_FE));
        if(generated<=0)return Conversion.IDLE;
        double drawn=generated*HU_PER_FE/efficiency, rejected=drawn-generated*HU_PER_FE;
        return new Conversion(generated,drawn,rejected);
    }
}
