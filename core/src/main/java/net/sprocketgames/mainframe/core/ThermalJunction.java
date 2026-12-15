package net.sprocketgames.mainframe.core;

/** A passive conductor bank with no separate energy inventory. All contacts share one junction. */
public final class ThermalJunction {
    private double solvedTemperature;
    public double temperature(){return solvedTemperature;}

    private final double[] temperature, coupling, heat, surface, capacity, available;

    public ThermalJunction(int contacts){
        temperature=new double[contacts];
        coupling=new double[contacts];
        heat=new double[contacts];
        surface=new double[contacts];
        capacity=new double[contacts];
        available=new double[contacts];
    }

    public void sample(int i,double degrees,double thermalMass,double conductance){
        sample(i,degrees,thermalMass,conductance,Double.POSITIVE_INFINITY);
    }

    public void sample(int i,double degrees,double thermalMass,double conductance,double room){
        sample(i,degrees,thermalMass,conductance,room,Double.POSITIVE_INFINITY);
    }

    public void sample(int i,double degrees,double thermalMass,double conductance,double room,double supply){
        available[i]=supply;
        capacity[i]=room;
        temperature[i]=degrees;
        coupling[i]=ThermalPlant.transfer(1,thermalMass,conductance);
    }

    public void solve(double ambient,double surfaceConductance){
        double total=surfaceConductance;
        double weighted=0;
        for(int i=0;i<coupling.length;i++){
            total+=coupling[i];
            weighted+=coupling[i]*(temperature[i]-ambient);
        }
        double offset=total==0?0:weighted/total;
        // A saturated receiver changes the junction temperature for all other
        // contacts. Solve the limited balance only when the linear solution fails.
        double upper=0,lower=0;
        boolean limited=false;
        for(int i=0;i<coupling.length;i++){
            double delta=temperature[i]-ambient;
            upper=Math.max(upper,delta);
            lower=Math.min(lower,delta);
            double transfer=coupling[i]*(offset-delta);
            limited|=transfer>capacity[i] || -transfer>available[i];
        }
        if(limited){
            for(int step=0;step<48;step++){
                double mid=(lower+upper)*.5;
                double balance=mid*surfaceConductance;
                for(int i=0;i<coupling.length;i++)
                    balance+=Math.clamp(coupling[i]*(mid-(temperature[i]-ambient)),-available[i],capacity[i]);
                if(balance>0)upper=mid;
                else lower=mid;
            }
            offset=(lower+upper)*.5;
            total=surfaceConductance;
            for(int i=0;i<coupling.length;i++)total+=effective(i,offset-(temperature[i]-ambient));
        }
        solvedTemperature=ambient+offset;
        for(int i=0;i<coupling.length;i++){
            double delta=temperature[i]-ambient;
            double k=limited?effective(i,offset-delta):coupling[i];
            heat[i]=k*(offset-delta);
            surface[i]=total==0?0:k/total*surfaceConductance*delta;
        }
    }

    private double effective(int i,double rise){
        return rise==0?coupling[i]:Math.min(coupling[i],rise<0?available[i]/-rise:capacity[i]/rise);
    }

    public double heat(int i){return heat[i];}
    public double rejected(int i){return surface[i];}
}
