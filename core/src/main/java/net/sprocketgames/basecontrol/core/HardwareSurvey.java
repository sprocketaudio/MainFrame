package net.sprocketgames.basecontrol.core;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Incremental inspection of one CPU, its terminal circuits and attached memory. */
public final class HardwareSurvey {
    public static final int MAX_POWER_CONTROLLERS = 16;
    public static final int MAX_WATER_COOLERS = 16;
    public static final int MAX_COOLING_FINS = 128;
    public static final int MAX_ANTENNAS_PER_ARRAY = 256;
    public static final int BLOCKS_PER_ANTENNA = 64;
    public static final int ADDRESSES_PER_CONTROLLER = 64;

    public static int networkControllerSlots(int addressLimit) {
        return Math.ceilDiv(addressLimit, ADDRESSES_PER_CONTROLLER);
    }

    public enum Part {
        OTHER, INACCESSIBLE, MOTHERBOARD_TILE, MOTHERBOARD_CONTROLLER, CPU_CONTROL, PROCESSOR, PARALLEL_UNIT, CPU_FILLER, CPU_TERMINAL, DESK_TERMINAL,
        CIRCUIT_TRACE, CONTACT_BRIDGE, RAM, DENSE_RAM,
        POWER_CONTACT, POWER_CONTROLLER, BACKUP_BATTERY, COOLING_FIN, WATER_COOLER, NETWORK_CONTROLLER,
        GRAPHICS_CONTROLLER, GRAPHICS_CAPACITY, DRIVE_CONTROLLER, DRIVE_PLATTER, COMMUNICATIONS_ARRAY, ANTENNA_ELEMENT, QUANTUM_ANTENNA;

        boolean cpu() {
            return switch (this) {
                case CPU_CONTROL, PROCESSOR, PARALLEL_UNIT, CPU_FILLER, CPU_TERMINAL -> true;
                default -> false;
            };
        }

        boolean memory() { return this == RAM || this == DENSE_RAM; }
        Part expansionBlock() {
            return switch (this) {
                case GRAPHICS_CONTROLLER -> GRAPHICS_CAPACITY;
                case DRIVE_CONTROLLER -> DRIVE_PLATTER;
                case COMMUNICATIONS_ARRAY -> ANTENNA_ELEMENT;
                default -> null;
            };
        }
    }

    // Opposite faces are adjacent pairs. The axis number is face / 2.
    public record Pos(int x, int y, int z) {
        public Pos relative(int face) {
            return switch (face) {
                case 0 -> new Pos(x, y - 1, z);
                case 1 -> new Pos(x, y + 1, z);
                case 2 -> new Pos(x, y, z - 1);
                case 3 -> new Pos(x, y, z + 1);
                case 4 -> new Pos(x - 1, y, z);
                case 5 -> new Pos(x + 1, y, z);
                default -> throw new IllegalArgumentException("Face out of range");
            };
        }
    }
    public Pos cpuMinimum() { return new Pos(cpu.minX,cpu.minY,cpu.minZ); }

    /** A trace's normal axis is perpendicular to its mounting surface. */
    public record Cell(Part part, int normalAxis, int facing, int isolatedFaces, boolean usable) {
        public Cell(Part part, int normalAxis, int facing, int isolatedFaces) { this(part, normalAxis, facing, isolatedFaces, true); }
        public Cell(Part part, int normalAxis, int facing) { this(part, normalAxis, facing, 0); }
        public Cell(Part part, int normalAxis) { this(part, normalAxis, -1); }
        public Cell(Part part) { this(part, 0, -1); }
        boolean wire() { return part == Part.CIRCUIT_TRACE || part == Part.CONTACT_BRIDGE; }
        boolean accepts(int face) { return wire() && normalAxis != face / 2 && (isolatedFaces & (1 << face)) == 0; }
    }

    public interface Reader { Cell read(Pos position); }

    public enum Status {
        INSPECTING, FORMED, BOARD_SUPPORT, BOARD_CONTROLLER, BOARD_CONFLICT, INACCESSIBLE, SAFETY_LIMIT, NOT_CUBE, MISSING_BLOCK, DESK_TERMINAL_IN_CUBE, CONTROL_COUNT,
        MISSING_PROCESSOR, MISSING_TERMINAL, INTERNAL_TERMINAL, JOINED_TERMINALS,
        MULTIPLE_BANKS, SHARED_BANK, MIXED_RAM, BANK_SHAPE, BANK_LENGTH,
        RAM_CAPACITY, POWER_CONTROLLER_LIMIT, WATER_COOLER_LIMIT, FIN_LIMIT, ANTENNA_LIMIT, DRIVE_UNAVAILABLE, EXPANSION_CONNECTION, MODULE_CONFLICT, POWER_CONTACT, POWER_PAIR, GRAPHICS_SHAPE, DRIVE_SHAPE, ARRAY_SHAPE, NETWORK_CONTROLLER_LIMIT
    }

    public record Result(Status status, Pos location, int width, int cpuBlocks, int processing,
                         int terminals, int connectedBanks, int ruleSlots, int freeTerminalFaces,
                         List<Pos> powerControllers, List<Pos> coolingFins, List<Pos> waterCoolers,
                         List<Pos> networkControllers, Map<Pos,Integer> graphicsControllers,
                         Map<Pos,Integer> drives, Map<Pos,Integer> communications, boolean quantumCommunications,
                         int processors, int parallelUnits, boolean denseRam, Map<Pos,Integer> bankSlots,List<Pos> platters) {}

    private interface Step { void run(); }
    private record WirePath(Pos pos, int channel) {}
    private record TerminalFace(Pos block, int face) {}

    private static final class Solid {
        final Map<Pos, Part> blocks = new HashMap<>();
        final Map<Part, Integer> counts = new EnumMap<>(Part.class);
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

        void add(Pos p, Part part) {
            blocks.put(p, part);
            counts.merge(part, 1, Integer::sum);
            minX = Math.min(minX, p.x); minY = Math.min(minY, p.y); minZ = Math.min(minZ, p.z);
            maxX = Math.max(maxX, p.x); maxY = Math.max(maxY, p.y); maxZ = Math.max(maxZ, p.z);
        }

        int count(Part part) { return counts.getOrDefault(part, 0); }
        int width() { return blocks.isEmpty() ? 0 : maxX - minX + 1; }
        int height() { return maxY - minY + 1; }
        int depth() { return maxZ - minZ + 1; }
        boolean full() { return (long) width() * height() * depth() == blocks.size(); }
        boolean exterior(Pos p) {
            return p.x == minX || p.x == maxX || p.y == minY || p.y == maxY || p.z == minZ || p.z == maxZ;
        }
    }

    private final Set<Pos> footprint = new HashSet<>();
    private final Set<Pos> board = new HashSet<>();
    private Pos anchor;
    private final Pos control;
    private final Reader reader;
    private final int cellLimit;
    private final int networkSlots;
    private final Solid cpu = new Solid();
    private final Map<Pos, Cell> observed = new HashMap<>();
    private final ArrayDeque<Step> work = new ArrayDeque<>();
    private final ArrayDeque<Pos> terminals = new ArrayDeque<>();
    private final Set<Pos> claimedRam = new HashSet<>();
    private final Map<WirePath, TerminalFace> wireOwners = new HashMap<>();
    private final Set<Pos> contacts = new HashSet<>();
    private final Set<Pos> powerContactsOnWire = new HashSet<>();
    private final Set<Pos> networkOnWire = new HashSet<>();
    private final Set<Pos> networkControllers = new LinkedHashSet<>();
    private final Map<Pos,Part> expansionsOnWire = new HashMap<>();
    private final Map<Pos,Integer> graphicsControllers = new HashMap<>();
    private final Map<Pos,Integer> drives = new HashMap<>();
    private final List<Pos> platters=new ArrayList<>();
    private final Map<Pos,Integer> communications = new HashMap<>();
    private Solid expansion;
    private Pos expansionRoot;
    private Part expansionType;
    private boolean quantum;
    private final Set<Pos> powerConnections = new LinkedHashSet<>();
    private final Set<Pos> supplies = new LinkedHashSet<>();
    private final Map<Pos, Integer> supplyAxes = new HashMap<>();
    private final Set<Pos> fins = new LinkedHashSet<>();
    private final Set<Pos> water = new LinkedHashSet<>();
    private Status status = Status.INSPECTING;
    private Pos diagnostic;
    private Part tier;
    private Pos terminal;
    private Pos expansionPartOnWire;
    private int nextFace;
    private TerminalFace port;
    private Solid bank;
    private int banks, slots, empty;
    private final Map<Pos,Integer> bankSlots = new HashMap<>();

    public HardwareSurvey(Pos control, Reader reader, int cellLimit, int addressLimit) {
        this.networkSlots = networkControllerSlots(addressLimit);
        if (cellLimit < 1) throw new IllegalArgumentException("Empty scan allowance");
        this.control = control;
        this.reader = reader;
        this.cellLimit = cellLimit;
        diagnostic = control;
        work.add(() -> collect(control, cpu, true));
    }

    /** Returns work consumed, including cached-edge and phase-transition work. */
    public int advance(int budget) {
        int used = 0;
        while (used < budget && status == Status.INSPECTING) {
            used++;
            if (!work.isEmpty()) work.removeFirst().run();
            else if (port == null) finishCpu();
            else if (expansion != null) finishExpansion();
            else if (bank != null) finishBank();
            else finishWire();
        }
        return used;
    }

    public Result result() {
        return new Result(status, diagnostic, cpu.width(), cpu.blocks.size(),
                cpu.count(Part.PROCESSOR) * 8 + cpu.count(Part.PARALLEL_UNIT) * 4,
                cpu.count(Part.CPU_TERMINAL), banks, slots, empty, List.copyOf(supplies), List.copyOf(fins),
                List.copyOf(water), List.copyOf(networkControllers), Map.copyOf(graphicsControllers),
                Map.copyOf(drives), Map.copyOf(communications),quantum, cpu.count(Part.PROCESSOR),
                cpu.count(Part.PARALLEL_UNIT), tier == Part.DENSE_RAM, Map.copyOf(bankSlots),List.copyOf(platters));
    }

    public Status status() { return status; }

    private Cell at(Pos pos) {
        Cell cell = observed.get(pos);
        if (cell == null) {
            if (observed.size() >= cellLimit) {
                stop(Status.SAFETY_LIMIT, pos);
                return new Cell(Part.INACCESSIBLE);
            }
            cell = reader.read(pos);
            observed.put(pos, cell);
        }
        if (cell.part == Part.INACCESSIBLE) stop(Status.INACCESSIBLE, pos);
        return cell;
    }

    private void collect(Pos pos, Solid solid, boolean isCpu) {
        Cell candidate = at(pos);
        Part part = candidate.part;
        if (solid == expansion) {
            if (part != expansionType && part != expansionType.expansionBlock()
                    && !(expansionType == Part.COMMUNICATIONS_ARRAY && part == Part.QUANTUM_ANTENNA)) return;
        } else if (isCpu ? !part.cpu() : !part.memory()) return;
        if (!candidate.usable) { stop(Status.DRIVE_UNAVAILABLE, pos); return; }
        if (solid.blocks.containsKey(pos)) return;
        solid.add(pos, part);
        footprint.add(pos);
        if (part == Part.CPU_TERMINAL) terminals.add(pos);
        if (part.memory()) {
            if (!claimedRam.add(pos)) { stop(Status.SHARED_BANK, pos); return; }
            if (tier != null && tier != part) { stop(Status.MIXED_RAM, pos); return; }
            tier = part;
            contacts.remove(pos);
        }
        for (int face = 0; face < 6; face++) {
            Pos next = pos.relative(face);
            if (!solid.blocks.containsKey(next)) {
                int outward = face;
                work.add(() -> {
                    if (isCpu) {
                        Cell cell = at(next);
                        if (cell.facing == outward) {
                            if (cell.part == Part.COOLING_FIN && fins.add(next) && fins.size() > MAX_COOLING_FINS)
                                stop(Status.FIN_LIMIT, next);
                            if (cell.part == Part.WATER_COOLER && water.add(next) && water.size() > MAX_WATER_COOLERS)
                                stop(Status.WATER_COOLER_LIMIT, next);
                        }
                    }
                    collect(next, solid, isCpu);
                });
            }
        }
    }

    private void finishCpu() {
        if (!cpu.blocks.containsKey(control)) stop(Status.CONTROL_COUNT, control);
        else if (cpu.width() != cpu.height() || cpu.width() != cpu.depth()) stop(Status.NOT_CUBE, control);
        else if (!cpu.full()) locateGap(new Pos(cpu.minX, cpu.minY, cpu.minZ));
        else if (cpu.count(Part.CPU_CONTROL) != 1) stop(Status.CONTROL_COUNT, control);
        else if (cpu.count(Part.PROCESSOR) == 0) stop(Status.MISSING_PROCESSOR, control);
        else if (terminals.isEmpty()) stop(Status.MISSING_TERMINAL, control);
        else nextPort();
    }

    private void locateGap(Pos pos) {
        if (!cpu.blocks.containsKey(pos)) {
            Part found = at(pos).part;
            if (status == Status.INSPECTING)
                stop(found == Part.DESK_TERMINAL ? Status.DESK_TERMINAL_IN_CUBE : Status.MISSING_BLOCK, pos);
            return;
        }
        Pos next;
        if (pos.x < cpu.maxX) next = new Pos(pos.x + 1, pos.y, pos.z);
        else if (pos.z < cpu.maxZ) next = new Pos(cpu.minX, pos.y, pos.z + 1);
        else next = new Pos(cpu.minX, pos.y + 1, cpu.minZ);
        work.add(() -> locateGap(next));
    }

    private void nextPort() {
        bank = null;
        expansion = null;
        contacts.clear();
        expansionPartOnWire = null;
        powerContactsOnWire.clear();
        networkOnWire.clear();
        expansionsOnWire.clear();
        while (true) {
            if (terminal == null || nextFace == 6) {
                terminal = terminals.poll();
                nextFace = 0;
                if (terminal == null) {
                    for (Pos contact : powerConnections) work.add(() -> checkPowerContact(contact));
                    work.add(this::checkFoundation);
                    return;
                }
                if (!cpu.exterior(terminal)) { stop(Status.INTERNAL_TERMINAL, terminal); return; }
            }
            int face = nextFace++;
            Pos adjacent = terminal.relative(face);
            if (cpu.blocks.containsKey(adjacent)) continue;
            port = new TerminalFace(terminal, face);
            work.add(() -> {
                Cell cell = at(adjacent);
                if (cell.accepts(face ^ 1)) follow(adjacent, face / 2);
                else if (cell.part == Part.POWER_CONTACT) powerContactsOnWire.add(adjacent);
            });
            return;
        }
    }

    private void follow(Pos pos, int entryAxis) {
        footprint.add(pos);
        Cell cell = at(pos);
        int channel = cell.part == Part.CONTACT_BRIDGE ? entryAxis : -1;
        TerminalFace owner = wireOwners.putIfAbsent(new WirePath(pos, channel), port);
        if (owner != null) {
            if (!owner.equals(port)) stop(Status.JOINED_TERMINALS, pos);
            return;
        }
        for (int face = 0; face < 6; face++) {
            int axis = face / 2;
            if (!cell.accepts(face) || (channel >= 0 && axis != channel)) continue;
            Pos next = pos.relative(face);
            int returnFace = face ^ 1;
            work.add(() -> {
                Cell adjacent = at(next);
                if (adjacent.accepts(returnFace)) follow(next, axis);
                else if (adjacent.part.memory()) contacts.add(next);
                else if (adjacent.part == Part.POWER_CONTACT) powerContactsOnWire.add(next);
                else if (adjacent.part == Part.NETWORK_CONTROLLER) networkOnWire.add(next);
                else if (adjacent.part.expansionBlock() != null) expansionsOnWire.put(next,adjacent.part);
                else if (adjacent.part == Part.DRIVE_PLATTER || adjacent.part == Part.GRAPHICS_CAPACITY ||
                        adjacent.part == Part.ANTENNA_ELEMENT || adjacent.part == Part.QUANTUM_ANTENNA) expansionPartOnWire = next;
                else if (adjacent.part == Part.CPU_TERMINAL && (!next.equals(port.block()) || returnFace != port.face())) {
                    stop(Status.JOINED_TERMINALS, next);
                }
            });
        }
    }

    private void finishWire() {
        if (!expansionsOnWire.isEmpty()) {
            if (expansionsOnWire.size() != 1 || !networkOnWire.isEmpty() || !powerContactsOnWire.isEmpty()
                    || !contacts.isEmpty()) { stop(Status.MODULE_CONFLICT, terminal); return; }
            var entry = expansionsOnWire.entrySet().iterator().next();
            expansionRoot = entry.getKey(); expansionType = entry.getValue();
            if (expansionMap().containsKey(expansionRoot)) { stop(Status.JOINED_TERMINALS, expansionRoot); return; }
            expansion = new Solid();
            work.add(() -> collect(expansionRoot,expansion,false));
            return;
        }
        if (!networkOnWire.isEmpty()) {
            if (networkOnWire.size() != 1 || !powerContactsOnWire.isEmpty() || !contacts.isEmpty()) {
                stop(Status.MODULE_CONFLICT, terminal); return;
            }
            Pos controller = networkOnWire.iterator().next();
            if (!networkControllers.add(controller)) { stop(Status.JOINED_TERMINALS, controller); return; }
            if (networkControllers.size() > networkSlots) { stop(Status.NETWORK_CONTROLLER_LIMIT, controller); return; }
            nextPort();
            return;
        }
        if (!powerContactsOnWire.isEmpty()) {
            if (powerContactsOnWire.size() != 1 || !contacts.isEmpty()) { stop(Status.MODULE_CONFLICT, terminal); return; }
            Pos contact = powerContactsOnWire.iterator().next();
            if (!powerConnections.add(contact)) { stop(Status.JOINED_TERMINALS, contact); return; }
            nextPort();
            return;
        }
        if (contacts.isEmpty()) {
            if (expansionPartOnWire != null) { stop(Status.EXPANSION_CONNECTION, expansionPartOnWire); return; }
            empty++; nextPort(); return;
        }
        Pos contact = contacts.iterator().next();
        bank = new Solid();
        work.add(() -> collect(contact, bank, false));
    }

    private void finishBank() {
        if (!contacts.isEmpty()) { stop(Status.MULTIPLE_BANKS, terminal); return; }
        int longest = Math.max(bank.width(), Math.max(bank.height(), bank.depth()));
        int wideAxes = (bank.width() > 2 ? 1 : 0) + (bank.height() > 2 ? 1 : 0) + (bank.depth() > 2 ? 1 : 0);
        if (longest > 8) { stop(Status.BANK_LENGTH, terminal); return; }
        if (wideAxes > 1 || !bank.full()) { stop(Status.BANK_SHAPE, terminal); return; }
        banks++;
        int contribution = bank.blocks.size() * (tier == Part.DENSE_RAM ? 4 : 1);
        if (slots + contribution > ProgramBook.MAX_PROGRAMS) { stop(Status.RAM_CAPACITY, terminal); return; }
        slots += contribution;
        bankSlots.put(new Pos(bank.minX,bank.minY,bank.minZ),contribution);
        nextPort();
    }

    private Map<Pos,Integer> expansionMap() {
        return switch (expansionType) {
            case GRAPHICS_CONTROLLER -> graphicsControllers;
            case DRIVE_CONTROLLER -> drives;
            case COMMUNICATIONS_ARRAY -> communications;
            default -> throw new IllegalStateException();
        };
    }

    private void finishExpansion() {
        int blocks = expansion.count(expansionType.expansionBlock());
        if(expansionType==Part.COMMUNICATIONS_ARRAY) blocks+=expansion.count(Part.QUANTUM_ANTENNA);
        if (expansion.count(expansionType) != 1 || blocks == 0 || !expansion.full()) {
            stop(switch(expansionType) {
                case DRIVE_CONTROLLER -> Status.DRIVE_SHAPE;
                case COMMUNICATIONS_ARRAY -> Status.ARRAY_SHAPE;
                default -> Status.GRAPHICS_SHAPE;
            }, expansionRoot);
            return;
        }
        if (expansionType == Part.COMMUNICATIONS_ARRAY && blocks > MAX_ANTENNAS_PER_ARRAY) {
            stop(Status.ANTENNA_LIMIT, expansionRoot); return;
        }
        expansionMap().put(expansionRoot, expansionType == Part.GRAPHICS_CONTROLLER ? 2 * blocks : blocks);
        if(expansionType==Part.DRIVE_CONTROLLER)expansion.blocks.forEach((pos,part)->{if(part==Part.DRIVE_PLATTER)platters.add(pos);});
        if(expansionType==Part.COMMUNICATIONS_ARRAY && expansion.count(Part.QUANTUM_ANTENNA)>0) quantum=true;
        nextPort();
    }

    private void checkFoundation() {
        footprint.addAll(powerConnections);
        footprint.addAll(supplies);
        footprint.addAll(networkControllers);
        int plane = cpu.minY - 1;
        Pos start = new Pos(control.x, plane, control.z);
        if (at(start).part != Part.MOTHERBOARD_TILE && at(start).part != Part.MOTHERBOARD_CONTROLLER) {
            stop(Status.BOARD_SUPPORT,start); return;
        }
        work.add(() -> visitBoard(start));
        work.add(() -> {
            if (anchor == null) { stop(Status.BOARD_CONTROLLER, start); return; }
            var columns=footprint.iterator();
            work.add(new Step() { public void run() {
                if(!columns.hasNext()){stop(Status.FORMED,control);return;}
                Pos part=columns.next();
                Pos tile = new Pos(part.x, plane, part.z);
                if (part.y <= plane || !board.contains(tile)) { stop(Status.BOARD_SUPPORT, tile); return; }
                work.add(this);
            }});
        });
    }

    private void visitBoard(Pos pos) {
        Part part = at(pos).part;
        if (part != Part.MOTHERBOARD_TILE && part != Part.MOTHERBOARD_CONTROLLER) return;
        if (!board.add(pos)) return;
        Pos above=pos.relative(1);
        if(at(above).part.cpu() && !cpu.blocks.containsKey(above)){stop(Status.BOARD_CONFLICT,above);return;}
        if (part == Part.MOTHERBOARD_CONTROLLER) {
            if (anchor != null) { stop(Status.BOARD_CONFLICT, pos); return; }
            anchor = pos;
        }
        for (int face = 2; face < 6; face++) {
            Pos next = pos.relative(face);
            if (!board.contains(next)) work.addFirst(() -> visitBoard(next));
        }
    }

    private void stop(Status reason, Pos pos) {
        if (status == Status.INSPECTING) { status = reason; diagnostic = pos; }
    }

    private void checkPowerContact(Pos contact) {
        // Both contacts must flank the same central controller along a horizontal axis.
        var owner = new ArrayList<Pos>(1);
        work.addFirst(() -> {
            if (owner.isEmpty()) stop(Status.POWER_CONTACT, contact);
        });
        for (int face = 2; face < 6; face++) {
            int direction = face;
            Pos center = contact.relative(face);
            work.addFirst(() -> {
                if (at(center).part != Part.POWER_CONTROLLER) return;
                Pos opposite = center.relative(direction);
                work.addFirst(() -> {
                    if (at(opposite).part != Part.POWER_CONTACT) { stop(Status.POWER_CONTACT, center); return; }
                    if (!powerConnections.contains(opposite)) { stop(Status.POWER_PAIR, opposite); return; }
                    if (!owner.isEmpty()) { stop(Status.POWER_CONTACT, contact); return; }
                    Integer axis = supplyAxes.putIfAbsent(center, direction / 2);
                    if (axis != null && axis != direction / 2) { stop(Status.POWER_CONTACT, center); return; }
                    owner.add(center);
                    if (supplies.add(center) && supplies.size() > MAX_POWER_CONTROLLERS)
                        stop(Status.POWER_CONTROLLER_LIMIT, center);
                });
            });
        }
    }
}
