package net.sprocketgames.mainframe.core;

import java.util.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;

/** A CPU's cached thermal contacts and its transient operating temperatures. */
public final class CpuThermals {
    private static final int[] PROCESSING={8,12,15,17,18,19,20};
    private record Edge(int a,int b,boolean conductive) {}

    public static final class Layout {
        private final Map<Pos,Integer> index=new HashMap<>(), ports=new HashMap<>();
        private final List<Pos> indicators=new ArrayList<>();
        private final Part[] parts;
        private final int[] power, fins, exposed;
        private final double[] heatShare;
        private double totalShare;
        private int ordinaryGraphics,matrixGraphics;
        private final int[][] pipes;
        private final Edge[] edges;
        private int capacity;

        public Layout(Map<Pos,Part> blocks,Map<Pos,Integer> finFaces,Map<Pos,Integer> portFaces){
            this(blocks,finFaces,portFaces,p -> !blocks.containsKey(p) && !finFaces.containsKey(p));
        }

        public Layout(Map<Pos,Part> blocks,Map<Pos,Integer> finFaces,Map<Pos,Integer> portFaces,
                      java.util.function.Predicate<Pos> openAir){
            List<Pos> nodes=new ArrayList<>(blocks.keySet());
            for(int i=0;i<nodes.size();i++)index.put(nodes.get(i),i);
            int size=nodes.size();
            parts=new Part[size];power=new int[size];heatShare=new double[size];fins=new int[size];exposed=new int[size];pipes=new int[size][];
            List<Edge> contacts=new ArrayList<>();
            for(int i=0;i<size;i++){
                Pos p=nodes.get(i);
                parts[i]=blocks.get(p);
                int ppu=0,neighbors=0;
                int[] links=new int[6];
                for(int face=0;face<6;face++){
                    Pos q=p.relative(face);
                    if(blocks.get(q)==Part.PARALLEL_UNIT)ppu++;
                    if(Objects.equals(finFaces.get(q),face))fins[i]++;
                    Integer j=index.get(q);
                    if(j==null){
                        if(openAir.test(q))exposed[i]++;
                        continue;
                    }
                    if(parts[i]==Part.COOLANT_PIPE && blocks.get(q)==Part.COOLANT_PIPE)links[neighbors++]=j;
                    if(j>i)contacts.add(new Edge(i,j,thermal(parts[i]) || thermal(blocks.get(q))));
                }
                pipes[i]=Arrays.copyOf(links,neighbors);
                if(parts[i]==Part.PROCESSOR){power[i]=PROCESSING[ppu];capacity+=power[i];}
                if(parts[i]==Part.GRAPHICS_PROCESSOR){ordinaryGraphics++;power[i]=GraphicsCard.Processor.STANDARD.capacity();capacity+=power[i];}
                if(parts[i]==Part.MATRIX_PROCESSOR){matrixGraphics++;power[i]=GraphicsCard.Processor.MATRIX.capacity();capacity+=power[i];}
                if(power[i]>0 || parts[i]==Part.PARALLEL_UNIT && adjacentProcessor(blocks,p)){
                    indicators.add(p);
                    heatShare[i]=power[i]>0 ? power[i] : 1;
                    totalShare+=heatShare[i];
                }
            }
            portFaces.forEach((p,face)->{
                Integer i=index.get(p.relative(face^1));
                if(i!=null && parts[i]==Part.COOLANT_PIPE)ports.put(p,i);
            });
            edges=contacts.toArray(Edge[]::new);
        }
        private static boolean thermal(Part p){return p==Part.THERMAL_CONDUCTOR || p==Part.COOLANT_PIPE;}
        private static boolean adjacentProcessor(Map<Pos,Part> blocks,Pos p){
            for(int face=0;face<6;face++)if(blocks.get(p.relative(face))==Part.PROCESSOR)return true;
            return false;
        }
        public int capacity(){return capacity;}
        public List<Pos> indicators(){return Collections.unmodifiableList(indicators);}
    }

    private final Layout layout;
    private final ThermalBalance balance;
    private final double[] temperature, delta, mass, ambientContact, contactScale;
    private final double[] conductance, transferLimit;
    private double hottest, passiveHeat, generatedHeat;
    public record Reading(double average, double hottest, double passiveHeat, double generatedHeat) {}
    public Reading reading() { return new Reading(averageTemperature(),hottestComponent(),passiveHeat,generatedHeat); }
    public double passiveHeat() { return passiveHeat; }
    public double averageTemperature() { return Arrays.stream(temperature).average().orElse(Double.NaN); }
    public double hottestComponent() { return Arrays.stream(temperature).max().orElse(Double.NaN); }
    public static int baseCapacity(int processors) { return PROCESSING[0] * processors; }
    public CpuThermals(Layout layout,double initial){this(layout,initial,ThermalBalance.DEFAULT);}
    public CpuThermals(Layout layout,double initial,ThermalBalance balance){
        this.layout=layout;this.balance=balance;
        int size=layout.parts.length;
        temperature=new double[size];delta=new double[size];mass=new double[size];
        ambientContact=new double[size];contactScale=new double[size];
        conductance=new double[layout.edges.length];
        transferLimit=new double[layout.edges.length];
        double[] contacts=new double[size];
        for(int i=0;i<layout.edges.length;i++){
            var edge=layout.edges[i];
            double k=edge.conductive ? balance.contact() : balance.ordinaryContact();
            conductance[i]=k;
            transferLimit[i]=edge.conductive ? balance.contactLimit() : balance.ordinaryLimit();
            contacts[edge.a]+=k;
            contacts[edge.b]+=k;
        }
        for(int i=0;i<size;i++){
            mass[i]=switch(layout.parts[i]){
                case PROCESSOR, GRAPHICS_PROCESSOR, MATRIX_PROCESSOR -> balance.processorMass();
                case PARALLEL_UNIT -> balance.parallelMass();
                case THERMAL_CONDUCTOR -> balance.conductorMass();
                case COOLANT_PIPE -> balance.pipeMass();
                default -> balance.structureMass();
            };
            ambientContact[i]=layout.exposed[i]*balance.natural()+layout.fins[i]*balance.fin();
            double total=ambientContact[i]+contacts[i];
            // Limit the sum of simultaneous exchanges so even the lightest node cannot overshoot.
            contactScale[i]=total==0?1:Math.min(1,0.5*mass[i]/total);
        }
        for(int i=0;i<layout.edges.length;i++){
            var edge=layout.edges[i];
            conductance[i]*=Math.min(contactScale[edge.a],contactScale[edge.b]);
        }
        hottest=initial;
        Arrays.fill(temperature,initial);
    }
    public double storedEnergy(){
        double energy=0;
        for(int i=0;i<mass.length;i++)energy+=temperature[i]*mass[i];
        return energy;
    }
    /** Store sparse heat relative to the control. A formed cube fits inside the bounded survey. */
    public int[] snapshot(Pos control) {
        int[] saved = new int[3*temperature.length];
        int n = 0;
        for (var entry : layout.index.entrySet()) {
            int i = entry.getValue();
            if (temperature[i]==balance.ambient()) continue;
            Pos p = entry.getKey();
            saved[n++] = (p.x()-control.x() & 255) | ((p.y()-control.y() & 255)<<8)
                    | ((p.z()-control.z() & 255)<<16) | (layout.parts[i].ordinal()<<24);
            long bits=Double.doubleToRawLongBits(temperature[i]*mass[i]);
            saved[n++]=(int)(bits>>>32);
            saved[n++]=(int)bits;
        }
        return Arrays.copyOf(saved,n);
    }

    public void restore(Pos control,int[] saved) {
        Arrays.fill(temperature,balance.ambient());
        hottest=Double.NEGATIVE_INFINITY;
        for (int n=0;n+2<saved.length;n+=3) {
            int key=saved[n];
            Pos p=new Pos(control.x()+(byte)key,control.y()+(byte)(key>>8),control.z()+(byte)(key>>16));
            Integer i=layout.index.get(p);
            if(i==null || layout.parts[i].ordinal()!=(key>>>24))continue;
            double energy=Double.longBitsToDouble(((long)saved[n+1]<<32) | Integer.toUnsignedLong(saved[n+2]));
            if(!Double.isFinite(energy))continue;
            temperature[i]=energy/mass[i];
            if(layout.heatShare[i]>0)hottest=Math.max(hottest,temperature[i]);
        }
        for(int i=0;i<mass.length;i++)if(layout.heatShare[i]>0)hottest=Math.max(hottest,temperature[i]);
    }

    /** Flat cards can be longer than a signed byte on either horizontal axis. */
    public int[] cardHeat(Pos root) {
        int[] values=new int[temperature.length*6];int n=0;
        for(var entry:layout.index.entrySet()){
            int i=entry.getValue();
            if(temperature[i]==balance.ambient())continue;
            Pos p=entry.getKey();long bits=Double.doubleToRawLongBits(temperature[i]*mass[i]);
            values[n++]=p.x()-root.x();values[n++]=p.y()-root.y();values[n++]=p.z()-root.z();
            values[n++]=layout.parts[i].ordinal();values[n++]=(int)(bits>>>32);values[n++]=(int)bits;
        }
        return Arrays.copyOf(values,n);
    }
    public void restoreCard(Pos root,int[] values){
        for(int n=0;n+5<values.length;n+=6){
            Integer i=layout.index.get(new Pos(root.x()+values[n],root.y()+values[n+1],root.z()+values[n+2]));
            if(i==null || layout.parts[i].ordinal()!=values[n+3])continue;
            double energy=Double.longBitsToDouble(((long)values[n+4]<<32)|Integer.toUnsignedLong(values[n+5]));
            if(Double.isFinite(energy))temperature[i]=energy/mass[i];
        }
        for(int i=0;i<temperature.length;i++)if(layout.heatShare[i]>0)hottest=Math.max(hottest,temperature[i]);
    }

    public double hottest(){return hottest;}
    public boolean warmAt(Pos p, double minimum) {
        Integer index = layout.index.get(p);
        return index != null && temperature[index] >= minimum;
    }

    public double temperature(Pos p){return temperature[layout.index.get(p)];}

    public void tick(int idlePower,int paidWork){
        generatedHeat=idlePower*balance.idleHeat() + paidWork*balance.workHeat();
        step(generatedHeat/Math.max(1,layout.totalShare),0,0);
    }

    public void tickGraphics(int ordinary,int matrix){
        double ordinaryHeat=ordinary*balance.workHeat()*GraphicsCard.Processor.STANDARD.heatMultiplier();
        double matrixHeat=matrix*balance.workHeat()*GraphicsCard.Processor.MATRIX.heatMultiplier();
        generatedHeat=ordinaryHeat+matrixHeat;
        step(0,ordinaryHeat/Math.max(1,layout.ordinaryGraphics),matrixHeat/Math.max(1,layout.matrixGraphics));
    }

    private void step(double heat,double ordinaryHeat,double matrixHeat){
        passiveHeat = 0;
        for (int i=0;i<temperature.length;i++) {
            double toAmbient = (temperature[i]-balance.ambient())*ambientContact[i]*contactScale[i];
            passiveHeat += toAmbient;
            delta[i] = switch(layout.parts[i]){
                case GRAPHICS_PROCESSOR -> ordinaryHeat+heat*layout.heatShare[i];
                case MATRIX_PROCESSOR -> matrixHeat+heat*layout.heatShare[i];
                default -> heat*layout.heatShare[i];
            } - toAmbient;
        }
        for(int i=0;i<layout.edges.length;i++){
            Edge edge=layout.edges[i];
            double transfer=Math.clamp((temperature[edge.a]-temperature[edge.b])*conductance[i],-transferLimit[i],transferLimit[i]);
            delta[edge.a]-=transfer;
            delta[edge.b]+=transfer;
        }
        hottest=Double.NEGATIVE_INFINITY;
        for(int i=0;i<temperature.length;i++){
            temperature[i]+=delta[i]/mass[i];
            if(layout.heatShare[i]>0)hottest=Math.max(hottest,temperature[i]);
        }
    }

    public void visitCoolantPipes(java.util.function.BiConsumer<Pos,Integer> visitor) {
        layout.index.forEach((pos,index) -> {
            if (layout.parts[index] == Part.COOLANT_PIPE) visitor.accept(pos,index);
        });
    }

    public void visitConductors(java.util.function.Consumer<Pos> visitor){
        layout.index.forEach((pos,index)->{
            if(layout.parts[index]==Part.THERMAL_CONDUCTOR)visitor.accept(pos);
        });
    }

    public boolean hasCoolantPort(Pos pos) { return layout.ports.containsKey(pos); }

    public double exchangeAtPipe(int index,double incoming,double fluidMass,CoolantReservoir.Fluid fluid) {
        if(fluid.steam())return 0;
        double equilibriumCapacity=mass[index]/(1+mass[index]/fluidMass);
        double heat=(temperature[index]-incoming)*Math.min(balance.fluidFilm()*fluid.conductivity(),equilibriumCapacity);
        heat=Math.min(heat,fluid.headroom(incoming,fluidMass));
        temperature[index]-=heat/mass[index];
        return heat;
    }

    /** One unit-resistance network solve per topology and driven port pair. */
    public final class Circuit implements CoolantReservoir.Exchanger {
        private final int[] order;
        private final double[][] shares;
        private final double[] fraction, energy;
        private final int start,end;
        private Circuit(int start,int end,int[] component){
            this.start=start;this.end=end;
            int size=temperature.length;
            var flow=new PipeFlow(layout.pipes,start,end,component);
            order=flow.order;fraction=flow.fraction;shares=flow.shares;
            energy=new double[size];

        }
        public void visitPipes(java.util.function.BiConsumer<Pos,Integer> visitor){
            layout.index.forEach((p,i)->{if(layout.parts[i]==Part.COOLANT_PIPE && shares[i]!=null)visitor.accept(p,i);});
        }
        public double fraction(int index){return fraction[index];}
        public double fluidTemperature(int index){return energy[index]/(lastCapacity*fraction[index]);}
        private double lastCapacity;
        @Override public void exchange(CoolantReservoir.Pass flow){
            double capacity=flow.thermalMass();lastCapacity=capacity;
            if(capacity<=0 || fraction[end]<.999999)return;
            for(int i:order)energy[i]=0;
            energy[start]=capacity*flow.temperature();
            double transferred=0;
            for(int i:order){
                if(fraction[i]<=0)continue;
                double fluidMass=capacity*fraction[i];
                double incoming=energy[i]/fluidMass;
                double heat=exchangeAtPipe(i,incoming,fluidMass,flow.fluid());
                energy[i]+=heat;transferred+=heat;
                for(int n=0;n<shares[i].length;n++)
                    if(shares[i][n]>0)energy[layout.pipes[i][n]]+=energy[i]*shares[i][n];
            }
            flow.absorb(transferred);
        }
    }
    public Optional<Circuit> connect(Pos inlet,Pos outlet){
        if(inlet.equals(outlet))return Optional.empty();
        Integer a=layout.ports.get(inlet),b=layout.ports.get(outlet);
        if(a==null || b==null)return Optional.empty();
        Set<Integer> seen=new LinkedHashSet<>();ArrayDeque<Integer> queue=new ArrayDeque<>();
        seen.add(a);queue.add(a);
        while(!queue.isEmpty())for(int j:layout.pipes[queue.remove()])if(seen.add(j))queue.add(j);
        if(!seen.contains(b))return Optional.empty();
        Circuit circuit=new Circuit(a,b,seen.stream().mapToInt(Integer::intValue).toArray());
        return circuit.fraction[b]>.999999 ? Optional.of(circuit) : Optional.empty();
    }
}
