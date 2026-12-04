package net.sprocketgames.mainframe.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Walks point-to-point runs between bidirectional switch ports and endpoints. */
public final class WiredNetwork {
    public enum Node { EMPTY, UNLOADED, DENIED, CABLE, SWITCH, COMPUTER, SENSOR, ACTUATOR, TERMINAL, HUB, ROUTER, WAP, BRIDGE, MACHINE }
    public enum Status { READY, CONFLICT, BRANCHED, WRONG_PORT, INCOMPLETE, LIMIT, OUT_OF_RANGE }
    /** A physical port points to a position and the port on which the run arrives. */
    public record Hop(long destination, int arrivalFace, int copperUnits, Status status) {
        public Hop(long destination,int arrivalFace) { this(destination,arrivalFace,0,Status.READY); }
    }
    public interface Access {
        Node node(long position);
        long neighbor(long position, int face);
        default Hop hop(long position, int face) { return new Hop(neighbor(position,face),face^1); }
        default int portCount(long position,Node node) { return 6; }
        default boolean hubInput(long position,int port) { return false; }
        default int cableUnits(long position) { return 8; }
    }
    public record Result(Status status, List<Long> sensors, List<Long> actuators, List<Long> terminals,
                         Map<Long,Node> infrastructure, int inspected) {}
    private record Port(long block, int face) {}
    private final Access access;
    private final int limit;
    private final long computer;
    private final Map<Long, Node> observed = new HashMap<>();
    private final Set<Long> endpoints = new HashSet<>();
    private final Set<Long> junctions = new HashSet<>();
    private final Set<Port> connected = new HashSet<>();
    private final ArrayDeque<Long> pending = new ArrayDeque<>();
    private final List<Long> sensors = new ArrayList<>();
    private final List<Long> actuators = new ArrayList<>();
    private final List<Long> terminals = new ArrayList<>();
    private final Map<Long,Node> infrastructure = new HashMap<>();
    private Status status = Status.READY;

    private WiredNetwork(long computer, Access access, int limit) {
        this.computer = computer;
        this.access = access;
        this.limit = limit;
    }

    public static Result discover(long computer, Access access, int workLimit) {
        return new WiredNetwork(computer, access, workLimit).discover();
    }

    private Result discover() {
        if (read(computer) == Node.COMPUTER) {
            junctions.add(computer);
            pending.add(computer);
        } else if (status == Status.READY) status = Status.INCOMPLETE;
        while (!pending.isEmpty() && status == Status.READY) {
            long from = pending.remove();
            for (int face = 0; face < access.portCount(from, observed.get(from)) && status == Status.READY; face++) {
                if (connected.add(new Port(from, face))) walk(from, face);
            }
        }
        if (status != Status.READY) return new Result(status, List.of(), List.of(), List.of(), Map.of(),observed.size());
        sensors.sort(Long::compare);
        actuators.sort(Long::compare);
        terminals.sort(Long::compare);
        return new Result(status, List.copyOf(sensors), List.copyOf(actuators), List.copyOf(terminals), Map.copyOf(infrastructure),observed.size());
    }

    private Node read(long pos) {
        Node known = observed.get(pos);
        if (known != null) return known;
        if (observed.size() >= limit) {
            status = Status.LIMIT;
            return Node.UNLOADED;
        }
        Node node = access.node(pos);
        observed.put(pos, node);
        if (node == Node.UNLOADED || node == Node.DENIED) status = Status.INCOMPLETE;
        return node;
    }

    private void walk(long source, int sourceFace) {
        Hop step = access.hop(source,sourceFace);
        int distance = 0;
        Set<Long> visited = new HashSet<>();
        while (status == Status.READY && step != null) {
            if (step.status != Status.READY) { status=step.status; return; }
            long current = step.destination;
            distance += step.copperUnits;
            if (distance>1024) { status=Status.OUT_OF_RANGE; return; }
            Node node = read(current);
            if (status != Status.READY || node == Node.EMPTY) return;
            if (node != Node.CABLE) {
                connect(source,sourceFace,current,step.arrivalFace,node);
                return;
            }
            if (!visited.add(current)) { status = Status.BRANCHED; return; }
            distance += access.cableUnits(current);
            Hop outgoing = null;
            for (int face = 0; face < 6; face++) {
                if (face == step.arrivalFace) continue;
                Hop candidate = access.hop(current,face);
                if (candidate == null) continue;
                if (candidate.status != Status.READY) { status=candidate.status; return; }
                Node adjacent = read(candidate.destination);
                if (status != Status.READY) return;
                if (adjacent == Node.EMPTY) continue;
                if (outgoing != null) { status = Status.BRANCHED; return; }
                outgoing = candidate;
            }
            step = outgoing;
        }
    }

    private void connect(long source, int face, long end, int endFace, Node target) {
        if (target == Node.COMPUTER && end != computer) { status = Status.CONFLICT; return; }
        if (end == source) { status = Status.BRANCHED; return; }
        boolean toSwitch = target == Node.SWITCH;
        connected.add(new Port(end, endFace));
        if (target == Node.MACHINE || target == Node.HUB || target == Node.ROUTER || target == Node.WAP || target == Node.BRIDGE) {
            if (target == Node.HUB && !access.hubInput(end,endFace)) { status=Status.WRONG_PORT; return; }
            if (infrastructure.putIfAbsent(end,target)!=null) status=Status.BRANCHED;
            return;
        }
        if (target == Node.SENSOR || target == Node.ACTUATOR || target == Node.TERMINAL) {
            if (!endpoints.add(end)) {
                if(target==Node.TERMINAL)status=Status.BRANCHED;
                return;
            }
            switch (target) {
                case SENSOR -> sensors.add(end);
                case ACTUATOR -> actuators.add(end);
                case TERMINAL -> terminals.add(end);
                default -> throw new IllegalStateException();
            }
        } else if (toSwitch && junctions.add(end)) pending.add(end);
    }
}
