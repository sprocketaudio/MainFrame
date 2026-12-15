package net.sprocketgames.mainframe.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;

/** Local structures form independently of motherboard wiring and available FE. */
public record PowerAssembly(Fault fault, Pos controller, int poles, List<Pos> batteries,
                            List<Pos> members, Pos minimum, Pos maximum, Pos problem, List<Pos> inputs) {
    public record Bounds(Pos min, Pos max) {
        boolean crosses(int axis, int plane) {
            return coordinate(min, axis) <= plane && coordinate(max, axis) > plane;
        }
    }

    public enum Fault { NONE, NO_CONTROLLER, SHARED, POLES, TOO_LARGE, UNAVAILABLE, GAP, EXTRA_CONNECTOR, SURVEY_LIMIT, INTERIOR_INPUT, MISSING_INPUT, STANDARD_BATTERY_REQUIRED, ADVANCED_BATTERY_REQUIRED, WRONG_INPUT_TIER }
    public static final int STANDARD_RATE = 2_048;
    public static final int ADVANCED_RATE = 4 * STANDARD_RATE;
    public static final int BATTERY_CAPACITY = 256_000;
    public static final int ADVANCED_BATTERY_CAPACITY = 4 * BATTERY_CAPACITY;
    private static final int MAX_BATTERIES = 256;
    private static final int SURVEY_LIMIT = 16384;
    private static final Comparator<Pos> ORDER = Comparator.comparingInt(Pos::y).thenComparingInt(Pos::z).thenComparingInt(Pos::x);

    public static boolean oppositePair(int mask) { return mask == 12 || mask == 48; }
    public boolean formed() { return fault == Fault.NONE; }

    public static boolean material(Part part) {
        return part.powerController() || part.battery() || part.powerInput() || shared(part);
    }
    public static boolean shared(Part part) {
        return part == Part.HARDWARE_CONNECTOR || part == Part.HARDWARE_CASING || part == Part.HARDWARE_INSPECTION_CASING;
    }
    public static boolean besideController(Pos connector, Function<Pos, Part> read) {
        for (int face = 0; face < 6; face++)
            if (read.apply(connector.relative(face)).powerController()) return true;
        return false;
    }

    public static PowerAssembly inspect(Pos start, Function<Pos, Part> read) {
        return inspect(start, read, ignored -> null);
    }

    public static PowerAssembly inspect(Pos start, Function<Pos, Part> read, Function<Pos,Bounds> previous) {
        return survey(start, read, previous).getOrDefault(start, empty(Fault.NO_CONTROLLER, start));
    }

    private static PowerAssembly empty(Fault fault, Pos at) {
        return new PowerAssembly(fault, null, 0, List.of(), List.of(), at, at, at, List.of());
    }

    /** Partition touching structures once so every entry point sees the same member and storage ownership. */
    public static Map<Pos, PowerAssembly> survey(Pos start, Function<Pos, Part> read, Function<Pos, Bounds> previous) {
        return survey(start,read,previous,new HashMap<>());
    }

    static Map<Pos,PowerAssembly> survey(Pos start, Function<Pos,Part> read, Function<Pos,Bounds> previous,
                                         Map<Pos,Map<Pos,Part>> graphics) {
        var cells = new HashMap<Pos, Part>();
        var seen = new HashSet<Pos>();
        var pending = new ArrayDeque<Pos>();
        pending.add(start);
        Pos unloaded = null;
        while (!pending.isEmpty()) {
            Pos p = pending.removeFirst();
            if (!seen.add(p)) continue;
            Part part = read.apply(p);
            if (part == Part.INACCESSIBLE) { unloaded = p; continue; }
            if (!material(part) && !part.cpu() && !GraphicsCard.electronic(part)) continue;
            cells.put(p, part);
            if (cells.size() > SURVEY_LIMIT) {
                var banks = cells.keySet().stream().filter(k -> cells.get(k).battery()).toList();
                var shape = new PowerAssembly(Fault.SURVEY_LIMIT, null, 0, banks, List.copyOf(cells.keySet()), start, start, p, List.of());
                var limited = new HashMap<Pos,PowerAssembly>();
                for (Pos member : cells.keySet()) limited.put(member,shape);
                return limited;
            }
            for (int face = 0; face < 6; face++) {
                Pos next=p.relative(face);
                pending.add(next);
                // A pipe layer may separate electronic islands in an incomplete card.
                if (GraphicsCard.electronic(part) && read.apply(next)==Part.COOLANT_PIPE
                        && GraphicsCard.electronic(read.apply(next.relative(face)))) pending.add(next.relative(face));
            }
        }
        var result = new HashMap<Pos, PowerAssembly>();
        var established = new HashMap<Pos,Bounds>();
        for (var entry : cells.entrySet()) {
            if (!entry.getValue().powerController()) continue;
            var bounds = previous.apply(entry.getKey());
            if (bounds != null) established.put(entry.getKey(), bounds);
        }
        partition(new ArrayList<>(cells.keySet()), cells, unloaded, established, result, graphics);
        return result;
    }

    public static int exteriorFaces(Pos p, Pos min, Pos max) {
        return (p.y()==min.y()?1:0) | (p.y()==max.y()?2:0) | (p.z()==min.z()?4:0)
                | (p.z()==max.z()?8:0) | (p.x()==min.x()?16:0) | (p.x()==max.x()?32:0);
    }

    private static boolean anchor(Part part) { return part.powerController() || part == Part.CPU_CONTROL || part == Part.GRAPHICS_CONTROLLER; }
    private static int coordinate(Pos p, int axis) { return axis == 0 ? p.x() : axis == 1 ? p.y() : p.z(); }

    private static final class Extent {
        int x0=Integer.MAX_VALUE, y0=x0, z0=x0, x1=Integer.MIN_VALUE, y1=x1, z1=x1;
        int size, cpus, power, gpus, gpuForeign, cpuParts, powerParts;
        void add(Pos p, Part part) {
            x0=Math.min(x0,p.x()); y0=Math.min(y0,p.y()); z0=Math.min(z0,p.z());
            x1=Math.max(x1,p.x()); y1=Math.max(y1,p.y()); z1=Math.max(z1,p.z());
            size++;
            if (part==Part.CPU_CONTROL) cpus++;
            if (part==Part.GRAPHICS_CONTROLLER) gpus++;
            if (!GraphicsCard.material(part)) gpuForeign++;
            if (part.powerController()) power++;
            if (!material(part)) cpuParts++;
            if (!part.cpu()) powerParts++;
        }
        long penalty() {
            int x=x1-x0+1, y=y1-y0+1, z=z1-z0+1;
            long holes=(long)x*y*z-size;
            if (gpus>0 && cpus==0 && power==0) return holes + 16L*gpuForeign + 8L*Math.max(0,Math.min(x,Math.min(y,z))-3);
            if (cpus!=0 && power==0 && gpus==0) return holes + 16L*powerParts + 8L*(Math.max(x,Math.max(y,z))-Math.min(x,Math.min(y,z)));
            return holes + (cpus==0 ? 16L*cpuParts : 0);
        }
    }

    private record Cut(int axis, int plane, int dividedCabinets, long penalty, int distance) {
        boolean betterThan(Cut other) {
            if (other == null) return true;
            if (penalty != other.penalty) return penalty < other.penalty;
            if (dividedCabinets != other.dividedCabinets) return dividedCabinets < other.dividedCabinets;
            return distance < other.distance;
        }
    }
    private static boolean pairAlong(Pos root, int face, Map<Pos,Part> cells) {
        return cells.get(root.relative(face)) == Part.HARDWARE_CONNECTOR
                && cells.get(root.relative(face+1)) == Part.HARDWARE_CONNECTOR;
    }

    private static void partition(List<Pos> points, Map<Pos, Part> cells, Pos unloaded,
                                  Map<Pos, Bounds> established, Map<Pos, PowerAssembly> out, Map<Pos,Map<Pos,Part>> graphics) {
        var roots = points.stream().filter(p -> anchor(cells.get(p))).toList();
        boolean hasCpu = roots.stream().anyMatch(p -> cells.get(p) == Part.CPU_CONTROL);
        boolean hasGraphics=roots.stream().anyMatch(p -> cells.get(p)==Part.GRAPHICS_CONTROLLER);
        if (hasCpu && !hasGraphics && roots.stream().noneMatch(p -> cells.get(p).powerController())) return;
        boolean orphanGraphics = roots.isEmpty() && points.stream().anyMatch(p -> GraphicsCard.electronic(cells.get(p)))
                && points.stream().allMatch(p -> GraphicsCard.material(cells.get(p)));
        if ((hasGraphics && roots.size()==1) || orphanGraphics) {
            var region=new HashMap<Pos,Part>();
            for (Pos p:points) region.put(p,cells.get(p));
            if(unloaded!=null)region.put(unloaded,Part.INACCESSIBLE);
            for (Pos p:points) graphics.put(p,region);
            return;
        }

        // A second controller without its own poles is a construction fault, unless it belongs
        // to an established cabinet being repaired.
        boolean independent = hasCpu || hasGraphics || roots.stream().allMatch(p -> established.containsKey(p)
                || pairAlong(p, 2, cells) || pairAlong(p, 4, cells));
        if (independent && roots.size() > 1 && roots.size() <= 64) {
            Cut best = null;
            for (int axis = 0; axis < 3; axis++)
                best = findBoundary(points, roots, cells, established, axis, best);
            if (best != null) {
                var left = new ArrayList<Pos>();
                var right = new ArrayList<Pos>();
                for (Pos point : points) {
                    if (coordinate(point,best.axis) <= best.plane) left.add(point);
                    else right.add(point);
                }
                partition(left, cells, unloaded, established, out, graphics);
                partition(right, cells, unloaded, established, out, graphics);
                return;
            }
        }
        validate(points, roots, cells, unloaded, out);
    }

    /** Score each possible separating plane in a forward and reverse pass over the occupied layers. */
    private static Cut findBoundary(List<Pos> points, List<Pos> roots, Map<Pos,Part> cells,
                                    Map<Pos,Bounds> established, int axis, Cut best) {
        int[] layers = roots.stream().mapToInt(p -> coordinate(p,axis)).distinct().sorted().toArray();
        if (layers.length < 2) return best;
        var ordered = new ArrayList<>(points);
        ordered.sort(Comparator.comparingInt(p -> coordinate(p,axis)));
        var rightScores = new HashMap<Integer,Long>();
        var right = new Extent();
        for (int i = ordered.size()-1; i >= 0; i--) {
            Pos p = ordered.get(i);
            int layer = coordinate(p,axis);
            if (i+1 < ordered.size() && layer != coordinate(ordered.get(i+1),axis))
                rightScores.put(layer,right.penalty());
            right.add(p,cells.get(p));
        }
        var left = new Extent();
        int band = 0;
        for (int i = 0; i+1 < ordered.size(); i++) {
            Pos p = ordered.get(i);
            left.add(p,cells.get(p));
            int layer = coordinate(p,axis);
            if (layer == coordinate(ordered.get(i+1),axis) || layer < layers[0] || layer >= layers[layers.length-1]) continue;
            while (layers[band+1] <= layer) band++;
            int divided = 0;
            boolean seversPoles = false;
            for (Pos root : roots) {
                Bounds old = established.get(root);
                if (old != null && old.crosses(axis,layer)) divided++;
                if (axis == 1 || !cells.get(root).powerController()) continue;
                int controllerLayer = coordinate(root,axis);
                if ((controllerLayer == layer || controllerLayer == layer+1) && pairAlong(root, axis==0 ? 4 : 2, cells)) {
                    seversPoles = true;
                    break;
                }
            }
            if (seversPoles) continue;
            int distance = Math.abs((layer-layers[band]) - (layers[band+1]-layer-1));
            var cut = new Cut(axis,layer,divided,left.penalty()+rightScores.get(layer),distance);
            if (cut.betterThan(best)) best = cut;
        }
        return best;
    }

    private static void validate(List<Pos> points, List<Pos> roots, Map<Pos,Part> cells, Pos unloaded,
                                 Map<Pos,PowerAssembly> out) {
        points.sort(ORDER);
        var bounds=new Extent();
        var batteries=new ArrayList<Pos>();
        var connectors=new ArrayList<Pos>();
        var inputs=new ArrayList<Pos>();
        for(Pos p:points) {
            Part part=cells.get(p);
            bounds.add(p,part);
            if(part.battery()) batteries.add(p);
            if(part==Part.HARDWARE_CONNECTOR) connectors.add(p);
            if(part.powerInput()) inputs.add(p);
        }
        if(points.isEmpty()) return;
        Pos min=new Pos(bounds.x0,bounds.y0,bounds.z0), max=new Pos(bounds.x1,bounds.y1,bounds.z1);
        Pos core=roots.stream().filter(p->cells.get(p).powerController()).min(ORDER).orElse(null);
        Pos problem=core;
        int poles=0;
        if(core!=null) for(int side=0;side<6;side++) if(connectors.contains(core.relative(side))) poles|=1<<side;
        Fault fault=Fault.NONE;
        if(unloaded!=null) {fault=Fault.UNAVAILABLE;problem=unloaded;}
        else if(core==null) fault=Fault.NO_CONTROLLER;
        else if(roots.size()!=1) { fault=Fault.SHARED; problem=roots.stream().filter(p -> !p.equals(core)).min(ORDER).orElse(core); }
        else if(!oppositePair(poles)) fault=Fault.POLES;
        else if(connectors.size()!=2) {
            fault=Fault.EXTRA_CONNECTOR;
            for(Pos p:connectors) if(!p.equals(core.relative(poles==12?2:4)) && !p.equals(core.relative(poles==12?3:5))) {problem=p; break;}
        } else if(batteries.size()>MAX_BATTERIES) fault=Fault.TOO_LARGE;
        else {
            outer: for(int y=min.y();y<=max.y();y++) for(int z=min.z();z<=max.z();z++) for(int x=min.x();x<=max.x();x++) {
                Pos p=new Pos(x,y,z);
                if(!material(cells.getOrDefault(p,Part.OTHER))) {fault=Fault.GAP;problem=p;break outer;}
            }
        }
        if (fault == Fault.NONE && inputs.isEmpty()) fault=Fault.MISSING_INPUT;
        if (fault == Fault.NONE) for (Pos input : inputs) {
            if (exteriorFaces(input,min,max) == 0) { fault=Fault.INTERIOR_INPUT; problem=input; break; }
        }
        if (fault == Fault.NONE) {
            boolean advanced = cells.get(core) == Part.ADVANCED_POWER_CONTROLLER;
            Part required = advanced ? Part.ADVANCED_BACKUP_BATTERY : Part.BACKUP_BATTERY;
            Part requiredInput = advanced ? Part.ADVANCED_POWER_INPUT : Part.POWER_INPUT;
            for (Pos input : inputs) {
                if (cells.get(input) != requiredInput) { fault = Fault.WRONG_INPUT_TIER; problem = input; break; }
            }
            for (Pos battery : fault == Fault.NONE ? batteries : List.<Pos>of()) {
                if (cells.get(battery) != required) {
                    fault = advanced ? Fault.ADVANCED_BATTERY_REQUIRED : Fault.STANDARD_BATTERY_REQUIRED;
                    problem = battery;
                    break;
                }
            }
        }
        var shape=new PowerAssembly(fault,core,poles,List.copyOf(batteries),List.copyOf(points),min,max,problem==null?min:problem,List.copyOf(inputs));
        for(Pos p:points) out.put(p,shape);
    }
}
