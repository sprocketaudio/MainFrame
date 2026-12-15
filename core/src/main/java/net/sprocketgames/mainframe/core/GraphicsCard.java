package net.sprocketgames.mainframe.core;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import net.sprocketgames.mainframe.core.HardwareSurvey.*;

/** Physical graphics resources, independent of the display connections a card serves. */
public record GraphicsCard(Pos controller, Pos min, Pos max, Map<Pos,Part> parts, int processors, int matrixProcessors, int memory,
                           Fault fault, CpuThermals.Layout layout, java.util.List<Pos> ports, Map<Pos,Integer> displayOutputs, java.util.Set<Pos> fins) {
    public enum Processor {
        STANDARD(Part.GRAPHICS_PROCESSOR,16,WorkEnergy.GRAPHICS_COST,1),
        MATRIX(Part.MATRIX_PROCESSOR,64,WorkEnergy.MATRIX_COST,2);

        private final Part part;
        private final String itemId;
        private final int capacity,energyQuarters,heatMultiplier;

        Processor(Part part,int capacity,int energyQuarters,int heatMultiplier){
            this.part=part;
            this.itemId=part.name().toLowerCase(Locale.ROOT);
            this.capacity=capacity;
            this.energyQuarters=energyQuarters;
            this.heatMultiplier=heatMultiplier;
        }
        public Part part(){return part;}
        public String itemId(){return itemId;}
        public int capacity(){return capacity;}
        public int energyQuarters(){return energyQuarters;}
        public double fullLoad(){return capacity()*fePerWork();}
        public double fePerWork(){return energyQuarters/(double)WorkEnergy.QUARTERS_PER_FE;}
        public int heatMultiplier(){return heatMultiplier;}
    }
    public static final int MEMORY_CAPACITY=ComputingResources.GRAPHICS_MEMORY_MB;
    public static final int DISPLAY_SLOTS_PER_MEMORY=2;
    public int ratedOrdinary(){return processors*Processor.STANDARD.capacity();}
    public int ratedMatrix(){return matrixProcessors*Processor.MATRIX.capacity();}
    public int rated(){return ratedOrdinary()+ratedMatrix();}
    public int vram(){return memory*MEMORY_CAPACITY;}
    public int displaySlots(){return memory*DISPLAY_SLOTS_PER_MEMORY;}
    public boolean valid(){return fault==null;}
    public static boolean electronic(Part kind){
        return kind==Part.GRAPHICS_OUTPUT || kind==Part.GRAPHICS_CONTROLLER || kind==Part.GRAPHICS_CAPACITY
                || kind==Processor.STANDARD.part() || kind==Processor.MATRIX.part();
    }
    static boolean material(Part kind){
        return electronic(kind) || PowerAssembly.shared(kind) || kind==Part.COOLANT_PIPE
                || kind==Part.THERMAL_CONDUCTOR || kind==Part.COOLANT_PORT;
    }

    public static GraphicsCard survey(Pos root,Reader reader,java.util.function.Function<Pos,PowerAssembly.Bounds> previous){
        var regions=new HashMap<Pos,Map<Pos,Part>>();
        var surveyed=PowerAssembly.survey(root,p->reader.read(p).part(),previous,regions);
        var region=regions.get(root);
        if(region==null) return new GraphicsCard(root,root,root,Map.of(),0,0,0,
                new Fault(surveyed.containsKey(root) && surveyed.get(root).fault()==PowerAssembly.Fault.SURVEY_LIMIT
                        ? Status.SAFETY_LIMIT : Status.GRAPHICS_SHAPE,root),null,java.util.List.of(),Map.of(),java.util.Set.of());
        return inspect(root,region,reader);
    }

    public static GraphicsCard inspect(Pos root, Map<Pos,Part> region, Reader reader){
        var parts=new HashMap<>(region);
        int x0=root.x(),y0=root.y(),z0=root.z(),x1=x0,y1=y0,z1=z0,processors=0,matrix=0,memory=0,controllers=0;
        for(var e:parts.entrySet()){
            Pos p=e.getKey();
            x0=Math.min(x0,p.x());y0=Math.min(y0,p.y());z0=Math.min(z0,p.z());
            x1=Math.max(x1,p.x());y1=Math.max(y1,p.y());z1=Math.max(z1,p.z());
            if(e.getValue()==Processor.STANDARD.part())processors++;
            if(e.getValue()==Processor.MATRIX.part())matrix++;
            if(e.getValue()==Part.GRAPHICS_CAPACITY)memory++;
            if(e.getValue()==Part.GRAPHICS_CONTROLLER)controllers++;
        }
        Pos min=new Pos(x0,y0,z0),max=new Pos(x1,y1,z1);
        Fault fault=null;
        if(parts.containsValue(Part.INACCESSIBLE))fault=new Fault(Status.INACCESSIBLE,root);
        else if(controllers!=1)fault=new Fault(Status.GRAPHICS_SHAPE,root);
        else if(Math.min(x1-x0,Math.min(y1-y0,z1-z0))>=3)fault=new Fault(Status.GRAPHICS_THICKNESS,root);
        else if(Math.max(x1-x0,Math.max(y1-y0,z1-z0))>=12)fault=new Fault(Status.GRAPHICS_SIZE,root);
        else if(PowerAssembly.exteriorFaces(root,min,max)==0)fault=new Fault(Status.GRAPHICS_CONTROLLER_INSIDE,root);
        else if(memory==0 && processors+matrix==0)fault=new Fault(Status.GRAPHICS_MEMORY_MISSING,root);
        else if((long)(1+x1-x0)*(1+y1-y0)*(1+z1-z0)>16384)fault=new Fault(Status.SAFETY_LIMIT,root);
        var outputs=new HashMap<Pos,Integer>();
        var fins=new HashMap<Pos,Integer>();
        var ports=new HashMap<Pos,Integer>();
        var mountedFins=new HashSet<Pos>();
        if(fault==null){
            scan:for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++){
                Pos p=new Pos(x,y,z);
                Part kind=parts.get(p);
                if(kind==null && reader.read(p).part()==Part.COOLANT_PIPE){kind=Part.COOLANT_PIPE;parts.put(p,kind);}
                if(kind==null || !material(kind)){fault=new Fault(Status.GRAPHICS_GAP,p);break scan;}
                int mask=PowerAssembly.exteriorFaces(p,min,max);
                if(kind==Part.GRAPHICS_OUTPUT){
                    if(mask==0){fault=new Fault(Status.GRAPHICS_OUTPUT_INSIDE,p);break scan;}
                    outputs.put(p,mask);
                }
                if(kind==Part.HARDWARE_CONNECTOR && mask==0){fault=new Fault(Status.GRAPHICS_CONNECTOR,p);break scan;}
                if(kind==Part.COOLANT_PORT){
                    int side=reader.read(p).facing();
                    if(side<0 || (mask&(1<<side))==0){fault=new Fault(Status.PORT_ORIENTATION,p);break scan;}
                    ports.put(p,side);
                }
                for(int face=0;face<6;face++){
                    if((mask&(1<<face))==0)continue;
                    Pos q=p.relative(face);
                    Cell outside=reader.read(q);
                    if(outside.part()==Part.COOLING_FIN && outside.facing()==face){
                        mountedFins.add(q);
                        Cell air=reader.read(q.relative(face));
                        if(air.part()==Part.OTHER && air.usable())fins.put(q,face);
                    }
                }
            }
        }
        if(fault==null && processors+matrix>0 && !parts.containsValue(Part.HARDWARE_CONNECTOR))fault=new Fault(Status.GRAPHICS_CONNECTOR,root);
        if(fault==null){
            var reached=new HashSet<Pos>();
            var queue=new ArrayDeque<Pos>();reached.add(root);queue.add(root);
            while(!queue.isEmpty()){
                Pos p=queue.removeFirst();
                for(int f=0;f<6;f++){Pos q=p.relative(f);if(electronic(parts.get(q)) && reached.add(q))queue.add(q);}
            }
            for(var e:parts.entrySet())if(electronic(e.getValue()) && !reached.contains(e.getKey())){
                fault=new Fault(Status.GRAPHICS_ELECTRONICS,e.getKey());break;
            }
        }
        CpuThermals.Layout layout=fault==null && processors+matrix>0 ? new CpuThermals.Layout(parts,fins,ports,p->{
            Cell cell=reader.read(p);return cell.part()==Part.OTHER && cell.usable();
        }):null;
        return new GraphicsCard(root,min,max,Map.copyOf(parts),processors,matrix,memory,fault,layout,java.util.List.copyOf(ports.keySet()),Map.copyOf(outputs),java.util.Set.copyOf(mountedFins));
    }
}
