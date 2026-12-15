package net.sprocketgames.mainframe.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** A connected visual program. Physical device identities are separate from movable node identities. */
public final class LogicProgram {
    public enum Kind { SENSOR, THRESHOLD, AND, OR, NOT, DELAY, CLOCK, ACTION, TREND, NOTIFICATION }
    public enum Severity { INFORMATION, WARNING, CRITICAL }
    public record Notification(UUID id,String title,String message,Severity severity) {
        public Notification {
            Objects.requireNonNull(id);
            Objects.requireNonNull(severity);
            title=label(title,true);
            if(message.length()>160 || message.chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("Invalid notification message");
        }
        public Notification edit(String title,String message,Severity severity){
            return new Notification(id,title,message,severity);
        }
    }
    public enum Type { NUMBER, BOOLEAN, OUTPUT }
    public enum Signal { ON, OFF, UNKNOWN }
    public static final int MAX_NODES = 128;
    public record Node(int id, Kind kind, int x, int y, List<Integer> sources, UUID device,
                       StarterRule.Input input, StarterRule.Comparison comparison, long value, long band,String bindingName,
                       String resource, boolean delayOff, TransferProfile onProfile, TransferProfile offProfile,Notification notification) {
        public Node(int id,Kind kind,int x,int y,List<Integer> sources,UUID device,StarterRule.Input input,
                    StarterRule.Comparison comparison,long value,long band,String bindingName,
                    String resource,boolean delayOff,TransferProfile onProfile,TransferProfile offProfile){
            this(id,kind,x,y,sources,device,input,comparison,value,band,bindingName,resource,delayOff,onProfile,offProfile,
                    kind==Kind.NOTIFICATION?new Notification(UUID.randomUUID(),"","",Severity.WARNING):null);
        }
        public Node notifyWith(Notification settings){
            return new Node(id,kind,x,y,sources,device,input,comparison,value,band,bindingName,resource,delayOff,onProfile,offProfile,settings);
        }
        public Node(int id,Kind kind,int x,int y,List<Integer> sources,UUID device,StarterRule.Input input,
                    StarterRule.Comparison comparison,long value,long band,String bindingName) {
            this(id,kind,x,y,sources,device,input,comparison,value,band,bindingName,"",false,null,null);
        }
        /** ACTION reuses the saved resource field. Empty is the legacy whole device. */
        public Output target(){return new Output(device,resource);}
        public boolean profiles() { return onProfile != null; }
        public Node options(String resource,boolean delayOff,TransferProfile on,TransferProfile off) {
            return new Node(id,kind,x,y,sources,device,input,comparison,value,band,bindingName,resource,delayOff,on,off,notification);
        }
        public Node settings(StarterRule.Input measurement,StarterRule.Comparison op,long amount,long margin) {
            return new Node(id,kind,x,y,sources,device,measurement,op,amount,margin,bindingName,
                    kind==Kind.ACTION || measurement==input?resource:"",delayOff,onProfile,offProfile,notification);
        }
        public Node(int id,Kind kind,int x,int y,List<Integer> sources,UUID device,StarterRule.Input input,
                    StarterRule.Comparison comparison,int value,int band) {
            this(id,kind,x,y,sources,device,input,comparison,value,band,"");
        }
        public Node {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(input);
            Objects.requireNonNull(comparison);
            bindingName=label(bindingName,true);
            sources = List.copyOf(sources);
            if ((kind==Kind.NOTIFICATION)!=(notification!=null) || notification!=null && device!=null
                    || id < 0 || sources.size() > 2 || x < -4096 || x > 4096 || y < -4096 || y > 4096
                    || kind != Kind.THRESHOLD && (value < 0 || value > Integer.MAX_VALUE || band > Integer.MAX_VALUE)
                    || kind == Kind.TREND && value < 1 || band < 0
                    || !resource.isEmpty() && (!TransferProfile.validId(resource) || (kind==Kind.ACTION ? onProfile!=null : (kind!=Kind.SENSOR && kind!=Kind.TREND) || !input.selectable()))
                    || delayOff && kind != Kind.DELAY || (onProfile == null) != (offProfile == null)
                    || onProfile != null && kind != Kind.ACTION || new HashSet<>(sources).size() != sources.size()) {
                throw new IllegalArgumentException("Invalid node");
            }
        }
        public Type type() {
            return switch (kind) {
                case SENSOR, TREND -> Type.NUMBER;
                case ACTION, NOTIFICATION -> Type.OUTPUT;
                default -> Type.BOOLEAN;
            };
        }
        public int sockets() {
            return switch (kind) {
                case SENSOR, TREND, CLOCK -> 0;
                case AND, OR -> 2;
                default -> 1;
            };
        }
        public boolean accepts(Node source) {
            if(sockets()==0)return false;
            if(kind==Kind.THRESHOLD)return source.type()==Type.NUMBER;
            return source.type()==Type.BOOLEAN || source.kind==Kind.SENSOR && source.input.binary();
        }
        public Node withSources(List<Integer> edges) {
            return new Node(id,kind,x,y,edges,device,input,comparison,value,band,bindingName,resource,delayOff,onProfile,offProfile,notification);
        }
        public Node bind(UUID target) { return new Node(id,kind,x,y,sources,target,input,comparison,value,band,
                target==null || target.equals(device)?bindingName:"",resource,delayOff,onProfile,offProfile,notification); }
        public Node move(int left, int top) { return new Node(id,kind,left,top,sources,device,input,comparison,value,band,bindingName,resource,delayOff,onProfile,offProfile,notification); }
    }
    public record Output(UUID device,String recipe) {}
    public enum Fault { NONE, EMPTY, UNBOUND, MISSING_INPUT, WRONG_TYPE, CYCLE, NO_ACTION, DUPLICATE_ACTION, INVALID_TIMER, INVALID_THRESHOLD }
    public record Validation(Fault fault, int node) {}
    public interface Inputs {
        StarterRule.Reading sample(UUID device, StarterRule.Input input);
        default StarterRule.Reading sample(UUID device,StarterRule.Input input,String resource) {
            return resource.isEmpty()?sample(device,input):StarterRule.Reading.missing();
        }
        default StarterRule.Reading trend(UUID device,StarterRule.Input input,int ticks,String resource) {
            return resource.isEmpty()?trend(device,input,ticks):StarterRule.Reading.missing();
        }
        default StarterRule.Reading trend(UUID device, StarterRule.Input input,int ticks) { return StarterRule.Reading.missing(); }
    }
    public record Evaluation(Map<Integer, Signal> signals, Map<UUID, Signal> outputs,
                             Map<Integer,Long> intervals, Map<Integer,Long> readings) {}
    public static final class Memory {
        private Map<Integer, Signal> previous = Map.of();
        private final Map<Integer, Long> delaySince = new HashMap<>();
        public void clear() { previous = Map.of(); delaySince.clear(); }

        /** Ticks to the next timed transition as of the last evaluation, without advancing the timer. */
        public long remaining(Node node, long evaluatedAt) {
            if (node.kind == Kind.CLOCK && node.value > node.band && node.band > 0) {
                long phase = Math.floorMod(evaluatedAt, node.value);
                return (phase < node.band ? node.band : node.value) - phase;
            }
            if (node.kind == Kind.DELAY) {
                Long start = delaySince.get(node.id);
                if (start != null && evaluatedAt >= start) return Math.max(0, node.value - (evaluatedAt - start));
            }
            return 0;
        }
    }

    private final UUID id;
    private final String name, folder;
    private final List<Node> nodes;
    private final int priority;
    private final boolean enabled;
    private final List<Node> order = new ArrayList<>();
    private final Map<Integer,Node> ids = new HashMap<>();
    private final Validation validation;

    public LogicProgram(UUID id, String name, String folder, int priority, boolean enabled, List<Node> nodes) {
        this.id = Objects.requireNonNull(id);
        this.name = label(name, false);
        this.folder = label(folder, true);
        if (priority < 0 || priority > 15 || nodes.size() > MAX_NODES) throw new IllegalArgumentException("Invalid program");
        this.priority = priority;
        this.nodes = List.copyOf(nodes);
        this.validation = validate();
        this.enabled = enabled && validation.fault() == Fault.NONE;
    }
    private static String label(String value, boolean emptyAllowed) {
        if (value.length() > 48 || (!emptyAllowed && value.isBlank()) || value.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid label");
        }
        return value;
    }
    public UUID id() { return id; }
    public String name() { return name; }
    public String folder() { return folder; }
    public int priority() { return priority; }
    public boolean enabled() { return enabled; }
    public List<Node> nodes() { return nodes; }
    public Validation validation() { return validation; }
    public LogicProgram enabled(boolean on) { return new LogicProgram(id,name,folder,priority,on,nodes); }
    public LogicProgram withNodes(List<Node> graph) { return new LogicProgram(id,name,folder,priority,false,graph); }
    public LogicProgram describe(String label, String group, int rank) { return new LogicProgram(id,label,group,rank,enabled,nodes); }

    private Validation validate() {
        if (nodes.isEmpty()) return new Validation(Fault.EMPTY, -1);
        Map<Integer,List<Node>> downstream = new HashMap<>();
        Map<Integer,Integer> remaining = new HashMap<>();
        Set<Output> targets = new HashSet<>();
        Set<UUID> notifications=new HashSet<>();
        for (Node node : nodes) {
            if (ids.put(node.id, node) != null) throw new IllegalArgumentException("Duplicate node");
        }
        var ready = new ArrayDeque<Node>();
        for (Node n : nodes) {
            if ((n.kind == Kind.SENSOR || n.kind == Kind.TREND || n.kind == Kind.ACTION) && n.device == null) return new Validation(Fault.UNBOUND,n.id);
            if (n.kind==Kind.NOTIFICATION && !notifications.add(n.notification.id()))return new Validation(Fault.DUPLICATE_ACTION,n.id);
            if (n.kind == Kind.ACTION && !targets.add(n.target())) return new Validation(Fault.DUPLICATE_ACTION,n.id);
            if (n.kind == Kind.CLOCK && (n.value < 1 || n.band < 1 || n.band > n.value)) return new Validation(Fault.INVALID_TIMER,n.id);
            if (n.sources.size() != n.sockets()) return new Validation(Fault.MISSING_INPUT,n.id);
            remaining.put(n.id,n.sources.size());
            for (int source : n.sources) {
                Node from = ids.get(source);
                if (from == null) return new Validation(Fault.MISSING_INPUT,n.id);
                if (n.kind == Kind.THRESHOLD && (from.kind!=Kind.TREND && n.value<0
                        || from.input.percentage() && (n.value>10000 || n.value < -10000 || n.band>10000)))
                    return new Validation(Fault.INVALID_THRESHOLD,n.id);
                if (!n.accepts(from)) return new Validation(Fault.WRONG_TYPE,n.id);
                downstream.computeIfAbsent(source,k -> new ArrayList<>()).add(n);
            }
            if (n.sources.isEmpty()) ready.add(n);
        }
        while (!ready.isEmpty()) {
            Node n = ready.remove();
            order.add(n);
            for (Node next : downstream.getOrDefault(n.id,List.of())) {
                if (remaining.merge(next.id,-1,Integer::sum) == 0) ready.add(next);
            }
        }
        if (order.size() != nodes.size()) return new Validation(Fault.CYCLE,-1);
        if (targets.isEmpty() && notifications.isEmpty()) return new Validation(Fault.NO_ACTION,-1);
        return new Validation(Fault.NONE,-1);
    }

    boolean pendingDelay(Node output,Evaluation result){
        var todo=new ArrayDeque<>(output.sources());
        var visited=new HashSet<Integer>();
        while(!todo.isEmpty()){
            int id=todo.pop();
            if(!visited.add(id))continue;
            var node=ids.get(id);
            if(node.kind()==Kind.DELAY && !node.delayOff() && result.signals().get(id)==Signal.OFF
                    && result.signals().get(node.sources().getFirst())==Signal.ON)return true;
            todo.addAll(node.sources());
        }
        return false;
    }

    public Evaluation evaluate(Inputs inputs, long now, int maxAge, Memory memory) {
        if (!enabled) { memory.clear(); return new Evaluation(Map.of(),Map.of(),Map.of(),Map.of()); }
        Map<Integer,Long> numbers = new HashMap<>();
        Map<Integer,Signal> signals = HashMap.newHashMap(order.size());
        Map<UUID,Signal> outputs = new HashMap<>();
        Map<Integer,Long> intervals=new HashMap<>();
        for (Node n : order) {
            Signal first = n.sources.isEmpty() ? Signal.UNKNOWN : signals.getOrDefault(n.sources.get(0),Signal.UNKNOWN);
            Signal signal = switch (n.kind) {
                case SENSOR, TREND -> {
                    var reading = n.kind == Kind.TREND ? inputs.trend(n.device,n.input,(int)n.value,n.resource) : inputs.sample(n.device,n.input,n.resource);
                    if(reading.interval()>0) intervals.put(n.id,reading.interval());
                    if(!reading.available() || reading.sampledAt()<0 || now<reading.sampledAt()
                            || n.kind==Kind.SENSOR && now-reading.sampledAt()>maxAge)yield Signal.UNKNOWN;
                    // Compare still receives the original number, including aggregated sensor values.
                    numbers.put(n.id,reading.value());
                    yield n.kind==Kind.SENSOR && n.input.binary()?bool(reading.value()>0):Signal.ON;
                }
                case THRESHOLD -> {
                    var reading = numbers.get(n.sources.get(0));
                    if (first == Signal.UNKNOWN) yield Signal.UNKNOWN;
                    var input=ids.get(n.sources.get(0)).input;
                    yield bool(StarterRule.matches(input,reading,n.comparison,n.value,n.band,memory.previous.get(n.id)==Signal.ON));
                }
                case NOT -> first == Signal.UNKNOWN ? first : bool(first == Signal.OFF);
                case AND, OR -> {
                    var second = signals.get(n.sources.get(1));
                    if (first == Signal.UNKNOWN || second == Signal.UNKNOWN) yield Signal.UNKNOWN;
                    yield bool(n.kind == Kind.AND ? first == Signal.ON && second == Signal.ON : first == Signal.ON || second == Signal.ON);
                }
                case DELAY -> {
                    if (first == Signal.UNKNOWN || n.value == 0) {
                        memory.delaySince.remove(n.id);
                        yield first;
                    }
                    if (n.delayOff) {
                        if (first == Signal.ON || memory.previous.get(n.id) != Signal.ON) {
                            memory.delaySince.remove(n.id);
                            yield first;
                        }
                        long start = memory.delaySince.computeIfAbsent(n.id,k -> now);
                        yield bool(now >= start && now-start < n.value);
                    }
                    if (first == Signal.OFF) { memory.delaySince.remove(n.id); yield first; }
                    long start = memory.delaySince.computeIfAbsent(n.id,k -> now);
                    yield bool(now >= start && now - start >= n.value);
                }
                case CLOCK -> bool(Math.floorMod(now,n.value) < n.band);
                case NOTIFICATION -> first;
                case ACTION -> { if(n.resource.isEmpty())outputs.put(n.device, first); yield first; }
            };
            signals.put(n.id,signal);
        }
        // Hysteresis and delays read the last completed evaluation. Share its immutable snapshot.
        memory.previous = Map.copyOf(signals);
        return new Evaluation(memory.previous, Map.copyOf(outputs),Map.copyOf(intervals),Map.copyOf(numbers));
    }
    private static Signal bool(boolean on) { return on ? Signal.ON : Signal.OFF; }
}
