package net.sprocketgames.mainframe.core;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Incremental inspection of one CPU, its terminal circuits and attached memory. */
public final class HardwareSurvey {
    public static final int MAX_POWER_CONTROLLERS = 16;
    public static final int MAX_COOLING_FINS = 128;
    public static final int MAX_ANTENNAS_PER_ARRAY = 256;
    public static final int BLOCKS_PER_ANTENNA = 64;
    public static final int ADDRESSES_PER_CONTROLLER = 64;

    public static int networkControllerSlots(int addressLimit) {
        return Math.ceilDiv(addressLimit, ADDRESSES_PER_CONTROLLER);
    }

    public enum Part {
        OTHER, INACCESSIBLE, MOTHERBOARD_TILE, CPU_CONTROL, PROCESSOR, PARALLEL_UNIT, HARDWARE_CASING, HARDWARE_CONNECTOR, DESK_TERMINAL,
        CIRCUIT_TRACE, CONTACT_BRIDGE, RAM, DENSE_RAM,
        POWER_CONTROLLER, BACKUP_BATTERY, COOLING_FIN, NETWORK_CONTROLLER,
        GRAPHICS_CONTROLLER, GRAPHICS_CAPACITY, DRIVE_CONTROLLER, DRIVE_PLATTER, COMMUNICATIONS_ARRAY, ANTENNA_ELEMENT, QUANTUM_ANTENNA, HARDWARE_INSPECTION_CASING, THERMAL_CONDUCTOR, COOLANT_PORT, COOLANT_PIPE, ADVANCED_POWER_CONTROLLER, POWER_INPUT, GRAPHICS_PROCESSOR, ADVANCED_BACKUP_BATTERY, GRAPHICS_OUTPUT, ADVANCED_POWER_INPUT, MATRIX_PROCESSOR;
        public boolean powerInput() { return this == POWER_INPUT || this == ADVANCED_POWER_INPUT; }

        public boolean cpu() {
            return switch (this) {
                case CPU_CONTROL, PROCESSOR, PARALLEL_UNIT, HARDWARE_CASING, HARDWARE_CONNECTOR, HARDWARE_INSPECTION_CASING, THERMAL_CONDUCTOR, COOLANT_PORT -> true;
                default -> false;
            };
        }

        public boolean powerController() { return this == POWER_CONTROLLER || this == ADVANCED_POWER_CONTROLLER; }
        public boolean battery() { return this == BACKUP_BATTERY || this == ADVANCED_BACKUP_BATTERY; }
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
        public Cell(Part part) { this(part, part.memory() ? 2 : 0, -1); }
        boolean wire() { return part == Part.CIRCUIT_TRACE || part == Part.CONTACT_BRIDGE; }
        boolean accepts(int face) { return wire() && normalAxis != face / 2 && (isolatedFaces & (1 << face)) == 0; }
    }

    public interface Reader { Cell read(Pos position); }

    public enum Status {
        INSPECTING, FORMED, BOARD_SUPPORT, SHARED_CPU_BOARD,
        STRAY_CPU_BLOCK, STRAY_CPU_CONNECTOR,
        INACCESSIBLE, SAFETY_LIMIT, NOT_CUBE, MISSING_BLOCK, DESK_TERMINAL_IN_CUBE, CONTROL_COUNT,
        MISSING_PROCESSOR, MISSING_TERMINAL, INTERNAL_TERMINAL, CONTROL_EXTERIOR, PORT_ORIENTATION, JOINED_TERMINALS,
        MULTIPLE_BANKS, SHARED_BANK, MIXED_RAM, BANK_SHAPE, BANK_LENGTH,
        RAM_CAPACITY, POWER_CONTROLLER_LIMIT, FIN_LIMIT, ANTENNA_LIMIT, DRIVE_UNAVAILABLE, EXPANSION_CONNECTION, MODULE_CONFLICT, POWER_CONTACT, POWER_PAIR, GRAPHICS_SHAPE, DRIVE_SHAPE, ARRAY_SHAPE, NETWORK_CONTROLLER_LIMIT, FIN_BLOCKED, SHARED_POWER_ASSEMBLY, POWER_BANK_LIMIT, POWER_GAP, POWER_EXTRA_CONNECTOR, POWER_INPUT_INTERIOR, POWER_INPUT_MISSING,
        GRAPHICS_THICKNESS, GRAPHICS_GAP, GRAPHICS_MEMORY_CONTACT, GRAPHICS_ELECTRONICS, GRAPHICS_CONNECTOR, GRAPHICS_CONTROLLER_INSIDE, GRAPHICS_MEMORY_MISSING, GRAPHICS_CONTROLLER_MISSING, POWER_STANDARD_BATTERY_REQUIRED, POWER_ADVANCED_BATTERY_REQUIRED, CPU_SIZE, GRAPHICS_SIZE, GRAPHICS_LIMIT, RAM_REQUIRED, NETWORK_CONNECTOR, DRIVE_CONNECTOR, COMMUNICATIONS_CONNECTOR, GRAPHICS_OUTPUT_INSIDE, RAM_CONNECTOR;

        /** The survey supplies a concrete fault site for these diagnostics. */
        public boolean hasFaultSite() {
            return switch(this) {
                case BOARD_SUPPORT, SHARED_CPU_BOARD, STRAY_CPU_BLOCK, STRAY_CPU_CONNECTOR, MISSING_BLOCK,
                        DESK_TERMINAL_IN_CUBE, INTERNAL_TERMINAL, CONTROL_EXTERIOR, PORT_ORIENTATION,
                        JOINED_TERMINALS, SHARED_BANK, MULTIPLE_BANKS, BANK_SHAPE, BANK_LENGTH, FIN_BLOCKED,
                        MODULE_CONFLICT, POWER_CONTACT, POWER_PAIR, SHARED_POWER_ASSEMBLY, POWER_BANK_LIMIT,
                        POWER_GAP, POWER_EXTRA_CONNECTOR, POWER_INPUT_INTERIOR, POWER_INPUT_MISSING,
                        POWER_STANDARD_BATTERY_REQUIRED, POWER_ADVANCED_BATTERY_REQUIRED, GRAPHICS_GAP,
                        GRAPHICS_MEMORY_CONTACT, GRAPHICS_ELECTRONICS, GRAPHICS_CONTROLLER_INSIDE,
                        GRAPHICS_CONTROLLER_MISSING, GRAPHICS_OUTPUT_INSIDE, NETWORK_CONNECTOR, DRIVE_CONNECTOR,
                        COMMUNICATIONS_CONNECTOR, RAM_CONNECTOR, SAFETY_LIMIT -> true;
                default -> false;
            };
        }
        public boolean motherboardConflict() {
            return switch (this) {
                case SHARED_CPU_BOARD, STRAY_CPU_BLOCK, STRAY_CPU_CONNECTOR -> true;
                default -> false;
            };
        }
        public boolean operationalLimitation(){
            return switch(this){
                case RAM_CAPACITY, POWER_CONTROLLER_LIMIT, FIN_LIMIT, FIN_BLOCKED, ANTENNA_LIMIT,
                        DRIVE_UNAVAILABLE, NETWORK_CONTROLLER_LIMIT, GRAPHICS_LIMIT -> true;
                default -> false;
            };
        }
    }

    public static final int MAX_CPU_WIDTH = 15;

    public enum Category { CPU, RAM, POWER, STORAGE, GRAPHICS, NETWORKING, COMMUNICATIONS, COOLING }
    public record Fault(Status reason, Pos position) {}
    public record AssemblyKey(Category category, Pos anchor) {}
    public record Inspection(int height, int depth, int conductors, int pipes, int coolantCasings, Pos motherboard,
                             Fault cpuFault, boolean modulesInspected, Map<Category, Fault> warnings, Map<Category, Fault> diagnostics,
                             Map<AssemblyKey,Fault> assemblyFaults,
                             Map<Pos,GraphicsCard> cards, Map<Pos,List<Pos>> driveBanks, Map<Pos,Integer> bankModules, Map<Pos,List<PowerAssembly.Bounds>> assemblyBounds) {}
    private final Map<Category, Fault> warnings = new EnumMap<>(Category.class);
    private final Map<Category, Fault> diagnostics = new EnumMap<>(Category.class);
    private final Map<AssemblyKey,Fault> assemblyFaults = new HashMap<>();
    private boolean boardChecked, modulesInspected;
    private Pos unavailableExpansion;
    private final Set<Pos> formedModules = new HashSet<>();
    private final Set<Pos> moduleConnections = new HashSet<>();
    private Fault cpuFault;

    public record Result(Status status, Pos location, int width, int cpuBlocks, int processing,
                         int terminals, int connectedBanks, int memoryMb, int freeTerminalFaces,
                         List<Pos> powerControllers, List<Pos> coolingFins, List<Pos> coolantPorts,
                         List<Pos> networkControllers, Map<Pos,Integer> graphicsControllers,
                         Map<Pos,Integer> drives, Map<Pos,Integer> communications, Set<Pos> quantumAntennas,
                         int processors, int parallelUnits, boolean denseRam, Map<Pos,Integer> bankMemoryMb,List<Pos> platters, CpuThermals.Layout thermal, Inspection inspection, List<Pos> hardwarePositions) {
        public boolean quantumCommunications() { return !quantumAntennas.isEmpty(); }
    }

    private interface Step { void run(); }
    private record WirePath(Pos pos, int channel) {}
    private record TerminalFace(Pos block, int face) {}

    private static final class Solid {
        Pos unsupportedTile;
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
    private Pos boardContact;
    private Pos otherCpuControl, strayCpuBlock, strayCpuConnector;
    private final ArrayDeque<Pos> outsideCpu = new ArrayDeque<>();
    private final Set<Pos> outsideCpuVisited = new HashSet<>();
    private final Pos control;
    private final Reader reader;
    private final int cellLimit;
    private final int networkSlots;
    private Solid cpu = new Solid();
    private final Map<Pos,PowerAssembly> powerMembers = new HashMap<>();
    private final Map<Pos,Map<Pos,Part>> graphicsMembers = new HashMap<>();
    private final Map<Pos,GraphicsCard> cards = new HashMap<>();
    private final Set<Pos> checkedMounts = new HashSet<>();
    private boolean retryCpuBoundary;
    public Map<Pos,Part> localBlocks() { return cpu.blocks; }

    private void discoverPower(Pos pos) {
        if (graphicsMembers.containsKey(pos) || powerMembers.containsKey(pos) || !checkedMounts.add(pos)) return;
        var found = PowerAssembly.survey(pos, p -> at(p).part, previousCabinet, graphicsMembers);
        if (!java.util.Collections.disjoint(cpu.blocks.keySet(),graphicsMembers.keySet())) retryCpuBoundary = true;
        for (var entry : found.entrySet()) {
            if (entry.getValue().controller() == null) continue;
            powerMembers.put(entry.getKey(), entry.getValue());
            if (cpu.blocks.containsKey(entry.getKey())) retryCpuBoundary = true;
        }
    }
    private final Map<Pos, Cell> observed = new HashMap<>();
    private final ArrayDeque<Step> work = new ArrayDeque<>();
    private final ArrayDeque<Pos> terminals = new ArrayDeque<>();
    private final Set<Pos> claimedRam = new HashSet<>();
    private final Map<WirePath, TerminalFace> wireOwners = new HashMap<>();
    private final Set<Pos> directRamContacts = new LinkedHashSet<>();
    private final Map<Pos,Integer> ramSockets = new LinkedHashMap<>();
    private final Set<Pos> powerContactsOnWire = new HashSet<>();
    private final Set<Pos> assemblyContacts = new LinkedHashSet<>();
    private final Map<Pos,Category> directControllerContacts = new HashMap<>();
    private final Set<Pos> wiredAssemblyParts = new HashSet<>();
    private final Set<Pos> networkOnWire = new HashSet<>();
    private final Set<Pos> networkControllers = new LinkedHashSet<>();
    private final Map<Pos,Part> expansionsOnWire = new HashMap<>();
    private final Map<Pos,Integer> graphicsControllers = new HashMap<>();
    private final Map<Pos,Integer> drives = new HashMap<>();
    private final Map<Pos,List<PowerAssembly.Bounds>> assemblyBounds=new HashMap<>();
    private final Set<Pos> peripheralSockets=new HashSet<>();
    private void rememberBounds(Pos anchor, Solid solid, boolean includeSockets) {
        var bounds=new ArrayList<PowerAssembly.Bounds>();
        bounds.add(new PowerAssembly.Bounds(new Pos(solid.minX,solid.minY,solid.minZ),new Pos(solid.maxX,solid.maxY,solid.maxZ)));
        if(includeSockets)for(var socket:peripheralSockets)bounds.add(new PowerAssembly.Bounds(socket,socket));
        assemblyBounds.put(anchor,List.copyOf(bounds));
    }
    private final Map<Pos,Integer> bankModules=new HashMap<>();
    private final Map<Pos,List<Pos>> driveBanks=new HashMap<>();
    private final List<Pos> platters=new ArrayList<>();
    private final Map<Pos,Integer> communications = new HashMap<>();
    private Solid expansion;
    private Pos expansionRoot;
    private Part expansionType;
    private final Set<Pos> quantumAntennas = new HashSet<>();
    private final Set<Pos> powerConnections = new LinkedHashSet<>();
    private final Set<Pos> supplies = new LinkedHashSet<>();
    private final Set<Pos> fins = new LinkedHashSet<>();
    private Status status = Status.INSPECTING;
    private Pos diagnostic;
    private CpuThermals.Layout layout;
    private final Map<Pos,Integer> ports = new HashMap<>();
    private final Set<Pos> mountedFins = new HashSet<>();
    private final Map<Pos,Integer> finFaces = new HashMap<>();
    private Part tier;
    private Pos terminal;
    private Pos expansionPartOnWire;
    private final Set<Pos> graphicsContacts = new HashSet<>();
    private int nextFace;
    private TerminalFace port;
    private int banks, slots, empty;
    private final Map<Pos,Integer> bankMemoryMb = new HashMap<>();

    private final java.util.function.Function<Pos,PowerAssembly.Bounds> previousCabinet;
    public HardwareSurvey(Pos control, Reader reader, int cellLimit, int addressLimit) {
        this(control, reader, cellLimit, addressLimit, p -> null);
    }
    public HardwareSurvey(Pos control, Reader reader, int cellLimit, int addressLimit,
                          java.util.function.Function<Pos,PowerAssembly.Bounds> previousCabinet) {
        this.previousCabinet = previousCabinet;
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
            else if (!boardChecked && retryCpuBoundary) {
                retryCpuBoundary = false;
                footprint.removeAll(cpu.blocks.keySet());
                cpu = new Solid();
                terminals.clear(); fins.clear(); finFaces.clear(); mountedFins.clear();
                work.add(() -> collect(control, cpu, true));
            } else if (!boardChecked) {
                boardChecked = true;
                findBoard(terminals.iterator());
            } else if (otherCpuControl == null && !outsideCpu.isEmpty()) {
                inspectOutsideCpu(outsideCpu.removeFirst());
            } else if (port == null) finishCpu();
            else if (expansion != null) finishExpansion();
            else finishWire();
        }
        return used;
    }

    private List<Pos> hardwarePositions() {
        if (status != Status.FORMED) return List.of();
        var members = new HashSet<>(board);
        members.addAll(footprint);
        members.removeAll(wireOwners.keySet().stream().map(WirePath::pos).toList());
        members.addAll(claimedRam);
        members.addAll(mountedFins);
        members.addAll(formedModules);
        for (var controller : graphicsControllers.keySet()) {
            var card = cards.get(controller);
            members.addAll(card.parts().keySet());
            members.addAll(card.fins());
        }
        return SnowSweep.ordered(members);
    }

    public Result result() {
        if(cpu.full() && !cpu.blocks.isEmpty())rememberBounds(control,cpu,false);
        return new Result(status, diagnostic, cpu.width(), cpu.blocks.size(),
                layout == null ? 0 : layout.capacity(),
                cpu.count(Part.HARDWARE_CONNECTOR), banks, slots, empty, List.copyOf(supplies), List.copyOf(fins),
                List.copyOf(ports.keySet()), List.copyOf(networkControllers), Map.copyOf(graphicsControllers),
                Map.copyOf(drives), Map.copyOf(communications),Set.copyOf(quantumAntennas), cpu.count(Part.PROCESSOR),
                cpu.count(Part.PARALLEL_UNIT), tier == Part.DENSE_RAM, Map.copyOf(bankMemoryMb),List.copyOf(platters),layout,
                new Inspection(cpu.blocks.isEmpty() ? 0 : cpu.height(), cpu.blocks.isEmpty() ? 0 : cpu.depth(),
                        cpu.count(Part.THERMAL_CONDUCTOR), cpu.count(Part.COOLANT_PIPE), cpu.count(Part.COOLANT_PORT), boardContact,
                        cpuFault, modulesInspected, Map.copyOf(warnings), Map.copyOf(diagnostics), Map.copyOf(assemblyFaults), Map.copyOf(cards),
                        Map.copyOf(driveBanks), Map.copyOf(bankModules), Map.copyOf(assemblyBounds)), hardwarePositions());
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
        if (isCpu && (GraphicsCard.electronic(part) || part.powerController() || part.battery() || part.powerInput())) discoverPower(pos);
        if (isCpu && (graphicsMembers.containsKey(pos) || powerMembers.containsKey(pos))) return;
        if (solid == expansion) {
            if (part != expansionType && part != expansionType.expansionBlock()
                    && !(expansionType == Part.COMMUNICATIONS_ARRAY && part == Part.QUANTUM_ANTENNA)) return;
        } else if (!part.cpu()) return;
        if (isCpu && powerPole(pos, part)) return;
        if (!candidate.usable && solid == expansion) {
            if (unavailableExpansion == null) unavailableExpansion = pos;
            warn(Category.STORAGE, Status.DRIVE_UNAVAILABLE, pos);
        }
        if (solid.blocks.containsKey(pos)) return;
        solid.add(pos, part);
        if (isCpu) footprint.add(pos);
        else if (solid.unsupportedTile == null && !supported(pos))
            solid.unsupportedTile = new Pos(pos.x, cpu.minY - 1, pos.z);
        if (part == Part.HARDWARE_CONNECTOR) terminals.add(pos);
        for (int face = 0; face < 6; face++) {
            Pos next = pos.relative(face);
            if (!solid.blocks.containsKey(next)) {
                int outward = face;
                work.add(() -> {
                    if (isCpu) {
                        Cell cell = at(next);
                        if (cell.facing == outward) {
                            if (cell.part == Part.COOLING_FIN) mountedFins.add(next);
                            if(cell.part == Part.COOLING_FIN && at(next.relative(outward)).usable && at(next.relative(outward)).part==Part.OTHER) finFaces.put(next,outward);
                            if (finFaces.containsKey(next) && fins.add(next) && fins.size() > MAX_COOLING_FINS) {
                                fins.remove(next);
                                finFaces.remove(next);
                                warn(Category.COOLING, Status.FIN_LIMIT, next);
                            } else if (cell.part == Part.COOLING_FIN && !finFaces.containsKey(next)) {
                                warn(Category.COOLING, Status.FIN_BLOCKED, next);
                            }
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
        else if (cpu.width()>MAX_CPU_WIDTH) stop(Status.CPU_SIZE,control);
        else if (cpu.width()<2) stop(Status.NOT_CUBE,control);
        else if (!cpu.exterior(control)) stop(Status.CONTROL_EXTERIOR,control);
        else if (!cpu.full()) locateGap(new Pos(cpu.minX, cpu.minY, cpu.minZ));
        else if (cpu.count(Part.CPU_CONTROL) != 1) stop(Status.CONTROL_COUNT, control);
        else if (cpu.count(Part.PROCESSOR) == 0) stop(Status.MISSING_PROCESSOR, control);
        else if (terminals.isEmpty()) stop(Status.MISSING_TERMINAL, control);
        else {
            for (Pos connector : terminals) {
                if (!cpu.exterior(connector)) {
                    cpuFault = new Fault(Status.INTERNAL_TERMINAL, connector);
                    break;
                }
            }
            for(var entry:cpu.blocks.entrySet()) if(entry.getValue()==Part.COOLANT_PORT){
                Pos p=entry.getKey();
                int face=at(p).facing;
                if(face<0 || !cpu.exterior(p) || cpu.blocks.containsKey(p.relative(face))){
                    warn(Category.COOLING, Status.PORT_ORIENTATION, p);
                    continue;
                }
                if(at(p.relative(face)).part==Part.COOLANT_PIPE)ports.put(p,face);
            }
            layout=new CpuThermals.Layout(cpu.blocks,finFaces,ports,p -> {
                Cell exterior=at(p);
                return exterior.part==Part.OTHER && exterior.usable;
            });
            startPorts();
        }
    }

    private void startPorts() {
        // Report motherboard conflicts after checking the local CPU, before tracing its circuits.
        if (otherCpuControl != null) stop(Status.SHARED_CPU_BOARD, otherCpuControl);
        else if (strayCpuConnector != null) stop(Status.STRAY_CPU_CONNECTOR, strayCpuConnector);
        else if (strayCpuBlock != null) stop(Status.STRAY_CPU_BLOCK, strayCpuBlock);
        else nextPort();
    }

    private void locateGap(Pos pos) {
        if (!cpu.blocks.containsKey(pos)) {
            Part found = at(pos).part;
            if (!cpu.exterior(pos) && (found==Part.COOLANT_PIPE || found.cpu())) {
                cpu.add(pos,found);
                footprint.add(pos);
                if(found==Part.HARDWARE_CONNECTOR)terminals.add(pos);
            } else {
                stop(found == Part.DESK_TERMINAL ? Status.DESK_TERMINAL_IN_CUBE : Status.MISSING_BLOCK, pos);
                return;
            }
        }
        if(pos.x==cpu.maxX && pos.y==cpu.maxY && pos.z==cpu.maxZ){finishCpu();return;}
        Pos next;
        if (pos.x < cpu.maxX) next = new Pos(pos.x + 1, pos.y, pos.z);
        else if (pos.z < cpu.maxZ) next = new Pos(cpu.minX, pos.y, pos.z + 1);
        else next = new Pos(cpu.minX, pos.y + 1, cpu.minZ);
        work.add(() -> locateGap(next));
    }

    private void nextPort() {
        unavailableExpansion = null;
        expansion = null;
        ramSockets.clear();
        graphicsContacts.clear();
        expansionPartOnWire = null;
        powerContactsOnWire.clear();
        networkOnWire.clear();
        assemblyContacts.clear();
        peripheralSockets.clear();
        expansionsOnWire.clear();
        while (true) {
            if (terminal == null || nextFace == 6) {
                terminal = terminals.poll();
                nextFace = 0;
                if (terminal == null) {
                    modulesInspected = true;
                    for(Pos memory:directRamContacts)if(!claimedRam.contains(memory))
                        warn(Category.RAM,Status.RAM_CONNECTOR,memory);
                    for (Pos contact : powerConnections) work.add(() -> checkPowerContact(contact));
                    for (var contact : directControllerContacts.entrySet()) {
                        Pos pos = contact.getKey();
                        if (contact.getValue() == Category.NETWORKING && !networkControllers.contains(pos))
                            warnAssembly(Category.NETWORKING,pos,Status.NETWORK_CONNECTOR,pos);
                        if (contact.getValue() == Category.STORAGE && !wiredAssemblyParts.contains(pos))
                            warnPeripheral(Category.STORAGE,pos,observed.get(pos).part,Status.DRIVE_CONNECTOR,pos);
                        if (contact.getValue() == Category.COMMUNICATIONS && !wiredAssemblyParts.contains(pos))
                            warnPeripheral(Category.COMMUNICATIONS,pos,observed.get(pos).part,Status.COMMUNICATIONS_CONNECTOR,pos);
                        if (contact.getValue() == Category.GRAPHICS && !graphicsControllers.containsKey(pos))
                            warnAssembly(Category.GRAPHICS,pos,Status.GRAPHICS_CONNECTOR,pos);
                    }
                    work.add(this::checkFoundation);
                    return;
                }
                if (!cpu.exterior(terminal)) {
                    terminal = null;
                    continue;
                }
            }
            int face = nextFace++;
            Pos adjacent = terminal.relative(face);
            if (cpu.blocks.containsKey(adjacent)) continue;
            port = new TerminalFace(terminal, face);
            work.add(() -> {
                Cell cell = at(adjacent);
                if (cell.accepts(face ^ 1)) follow(adjacent, face / 2);
                else if (powerPole(adjacent, cell.part)) powerContactsOnWire.add(adjacent);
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
                else if (adjacent.part.memory()) directRamContacts.add(next);
                else if (adjacent.part==Part.HARDWARE_CONNECTOR && graphicsMembers.containsKey(next)) {
                    var region=graphicsMembers.get(next);
                    for (var component : region.entrySet()) {
                        if (component.getValue()==Part.GRAPHICS_CONTROLLER) expansionsOnWire.put(component.getKey(),component.getValue());
                        else if (GraphicsCard.electronic(component.getValue())) expansionPartOnWire=component.getKey();
                    }
                    graphicsContacts.add(next);
                }
                else if (powerPole(next, adjacent.part)) powerContactsOnWire.add(next);
                else if (adjacent.part == Part.HARDWARE_CONNECTOR) {
                    if (next.equals(port.block()) && returnFace == port.face()) return;
                    if (cpu.blocks.containsKey(next) || powerMembers.containsKey(next) || !peripheralSocket(next, true))
                        stop(Status.JOINED_TERMINALS, next);
                }
                else if (peripheralCategory(adjacent.part) != null) directControllerContacts.put(next, peripheralCategory(adjacent.part));
                else if (adjacent.part == Part.GRAPHICS_CONTROLLER) directControllerContacts.put(next,Category.GRAPHICS);
                else if (GraphicsCard.electronic(adjacent.part)) expansionPartOnWire = next;
            });
        }
    }

    private static Category peripheralCategory(Part part) {
        return switch (part) {
            case DRIVE_CONTROLLER, DRIVE_PLATTER -> Category.STORAGE;
            case NETWORK_CONTROLLER -> Category.NETWORKING;
            case COMMUNICATIONS_ARRAY, ANTENNA_ELEMENT, QUANTUM_ANTENNA -> Category.COMMUNICATIONS;
            default -> null;
        };
    }

    private boolean peripheralSocket(Pos socket, boolean recordConnection) {
        boolean found = false;
        boolean besideRam = false;
        int bankFaces = 0;
        for (int face = 0; face < 6; face++) {
            Pos member = socket.relative(face);
            Cell cell=at(member);
            Part part=cell.part;
            if(part.memory()){
                found=besideRam=true;
                if(!recordConnection)return true;
                if(face>=2 && cell.normalAxis==face/2)bankFaces|=1<<face;
                continue;
            }
            Category category = peripheralCategory(part);
            if (category == null) continue;
            found = true;
            if (!recordConnection) return true;
            if (!supported(socket)) {
                warnPeripheral(category,member,part,Status.BOARD_SUPPORT,new Pos(socket.x,cpu.minY-1,socket.z));
            } else {
                peripheralSockets.add(socket);
                if(category==Category.NETWORKING)networkOnWire.add(member);
                else assemblyContacts.add(member);
            }
        }
        if(besideRam && recordConnection){
            if(bankFaces==0)warn(Category.RAM,Status.RAM_CONNECTOR,socket);
            else if(!supported(socket))warn(Category.RAM,Status.BOARD_SUPPORT,new Pos(socket.x,cpu.minY-1,socket.z));
            else ramSockets.put(socket,bankFaces);
        }
        return found;
    }

    private void finishWire() {
        if (!assemblyContacts.isEmpty()) {
            if (!expansionsOnWire.isEmpty() || !networkOnWire.isEmpty() || !powerContactsOnWire.isEmpty() || !ramSockets.isEmpty()) {
                stop(Status.MODULE_CONFLICT, terminal);
                return;
            }
            expansionRoot = assemblyContacts.iterator().next();
            expansionType = peripheralCategory(at(expansionRoot).part) == Category.STORAGE
                    ? Part.DRIVE_CONTROLLER : Part.COMMUNICATIONS_ARRAY;
            expansion = new Solid();
            work.add(() -> collect(expansionRoot, expansion, false));
            return;
        }
        if (!expansionsOnWire.isEmpty()) {
            if (expansionsOnWire.size() != 1 || !networkOnWire.isEmpty() || !powerContactsOnWire.isEmpty()
                    || !ramSockets.isEmpty()) { stop(Status.MODULE_CONFLICT, terminal); return; }
            var entry = expansionsOnWire.entrySet().iterator().next();
            expansionRoot = entry.getKey(); expansionType = entry.getValue();
            if (!moduleConnections.add(expansionRoot)) { stop(Status.JOINED_TERMINALS, expansionRoot); return; }
            if (expansionType==Part.GRAPHICS_CONTROLLER) {
                discoverPower(expansionRoot);
                var region=graphicsMembers.get(expansionRoot);
                if (region==null) warnAssembly(Category.GRAPHICS,expansionRoot,Status.GRAPHICS_SHAPE,expansionRoot);
                else {
                    GraphicsCard card=GraphicsCard.inspect(expansionRoot,region,this::at);
                    cards.put(expansionRoot,card);
                    Pos unsupported=card.parts().keySet().stream().filter(p->!supported(p)).findFirst().orElse(null);
                    if (!card.valid()) warnAssembly(Category.GRAPHICS,expansionRoot,card.fault().reason(),card.fault().position());
                    else if (unsupported!=null) warnAssembly(Category.GRAPHICS,expansionRoot,Status.BOARD_SUPPORT,unsupported);
                    else if (graphicsContacts.isEmpty()) warnAssembly(Category.GRAPHICS,expansionRoot,Status.GRAPHICS_CONNECTOR,expansionRoot);
                    else if (graphicsControllers.size() >= 4) warnAssembly(Category.GRAPHICS,expansionRoot,Status.GRAPHICS_LIMIT,expansionRoot);
                    else graphicsControllers.put(expansionRoot,card.displaySlots());
                }
                nextPort();
                return;
            }
            expansion = new Solid();
            work.add(() -> collect(expansionRoot,expansion,false));
            return;
        }
        if (!networkOnWire.isEmpty()) {
            if (networkOnWire.size() != 1 || !powerContactsOnWire.isEmpty() || !ramSockets.isEmpty()) {
                stop(Status.MODULE_CONFLICT, terminal); return;
            }
            Pos controller = networkOnWire.iterator().next();
            if (!moduleConnections.add(controller)) { stop(Status.JOINED_TERMINALS, controller); return; }
            networkControllers.add(controller);
            var networkBounds=new ArrayList<PowerAssembly.Bounds>();
            networkBounds.add(new PowerAssembly.Bounds(controller,controller));
            for(var socket:peripheralSockets)networkBounds.add(new PowerAssembly.Bounds(socket,socket));
            assemblyBounds.put(controller,List.copyOf(networkBounds));
            boolean supported=supported(controller);
            if (networkControllers.size() > networkSlots || !supported) {
                networkControllers.remove(controller);
                var site=supported?controller:new Pos(controller.x,cpu.minY-1,controller.z);
                warnAssembly(Category.NETWORKING,controller,supported?Status.NETWORK_CONTROLLER_LIMIT:Status.BOARD_SUPPORT,site);
            } else formedModules.addAll(peripheralSockets);
            nextPort();
            return;
        }
        if (!powerContactsOnWire.isEmpty()) {
            if (powerContactsOnWire.size() != 1 || !ramSockets.isEmpty()) { stop(Status.MODULE_CONFLICT, terminal); return; }
            Pos contact = powerContactsOnWire.iterator().next();
            if (!powerConnections.add(contact)) { stop(Status.JOINED_TERMINALS, contact); return; }
            nextPort();
            return;
        }
        if (ramSockets.isEmpty()) {
            if (expansionPartOnWire != null) {
                warn(Category.GRAPHICS, Status.GRAPHICS_CONTROLLER_MISSING, expansionPartOnWire);
            }
            empty++; nextPort(); return;
        }
        if(ramSockets.size()>1){stop(Status.MULTIPLE_BANKS,terminal);return;}
        var entry=ramSockets.entrySet().iterator().next();
        Pos socket=entry.getKey();
        if(!moduleConnections.add(socket)){stop(Status.JOINED_TERMINALS,socket);return;}
        for(int face=2;face<6;face++){
            int direction=face;
            if((entry.getValue() & (1<<direction))!=0)work.add(()->inspectRamBank(socket,direction));
        }
        work.add(this::nextPort);
    }

    private void inspectRamBank(Pos socket,int direction) {
        Pos start=socket.relative(direction), end=start, unsupported=null;
        Part bankTier=at(start).part;
        int modules=0;
        for(Pos member=start;modules<9;member=member.relative(direction)){
            Cell cell=at(member);
            if(cell.part!=bankTier || cell.normalAxis!=direction/2)break;
            if(!claimedRam.add(member)){stop(Status.SHARED_BANK,member);return;}
            if(unsupported==null && !supported(member))unsupported=new Pos(member.x,cpu.minY-1,member.z);
            modules++;
            end=member;
        }
        Pos anchor=(direction & 1)==0?end:start;
        if(modules>8){warnAssembly(Category.RAM,anchor,Status.BANK_LENGTH,anchor);return;}
        if(unsupported!=null){warnAssembly(Category.RAM,anchor,Status.BOARD_SUPPORT,unsupported);return;}
        if(banks>=8){warnAssembly(Category.RAM,anchor,Status.RAM_CAPACITY,anchor);return;}
        int contribution = modules * (bankTier == Part.DENSE_RAM ? 4 : 1) * ComputingResources.MB_PER_GB;
        tier = bankTier;
        banks++;
        formedModules.add(socket);
        slots += contribution;
        bankMemoryMb.put(anchor,contribution);
        assemblyBounds.put(anchor,List.of(new PowerAssembly.Bounds(anchor,anchor.equals(start)?end:start),
                new PowerAssembly.Bounds(socket,socket)));
        bankModules.put(anchor,modules);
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
        Category category = switch (expansionType) {
            case DRIVE_CONTROLLER -> Category.STORAGE;
            case GRAPHICS_CONTROLLER -> Category.GRAPHICS;
            default -> Category.COMMUNICATIONS;
        };
        if (unavailableExpansion!=null || expansion.unsupportedTile!=null) {
            Pos anchor=expansion.blocks.entrySet().stream().filter(p->p.getValue()==expansionType)
                    .map(Map.Entry::getKey).findFirst().orElse(expansionRoot);
            if(unavailableExpansion!=null)
                rememberAssemblyFault(category,anchor,new Fault(Status.DRIVE_UNAVAILABLE,unavailableExpansion));
            else warnAssembly(category,anchor,Status.BOARD_SUPPORT,expansion.unsupportedTile);
            nextPort(); return;
        }
        if (!assemblyContacts.isEmpty()) {
            if (!expansion.blocks.keySet().containsAll(assemblyContacts)) { stop(Status.MODULE_CONFLICT, terminal); return; }
            if (!java.util.Collections.disjoint(wiredAssemblyParts, expansion.blocks.keySet())) {
                stop(Status.JOINED_TERMINALS, expansionRoot);
                return;
            }
            wiredAssemblyParts.addAll(expansion.blocks.keySet());
            for (var part : expansion.blocks.entrySet()) {
                if (part.getValue() == expansionType) { expansionRoot = part.getKey(); break; }
            }
        }
        for(var socket:peripheralSockets){
            if(!expansion.blocks.containsKey(socket))expansion.add(socket,Part.HARDWARE_CONNECTOR);
        }
        boolean exteriorSockets=peripheralSockets.stream().allMatch(expansion::exterior);
        int blocks = expansion.count(expansionType.expansionBlock());
        if(expansionType==Part.COMMUNICATIONS_ARRAY) blocks+=expansion.count(Part.QUANTUM_ANTENNA);
        if (expansion.count(expansionType) != 1 || blocks == 0 || !expansion.full() || !exteriorSockets || expansion.count(Part.QUANTUM_ANTENNA)>1) {
            warnAssembly(category,expansionRoot,switch(expansionType) {
                case DRIVE_CONTROLLER -> Status.DRIVE_SHAPE;
                case COMMUNICATIONS_ARRAY -> Status.ARRAY_SHAPE;
                default -> Status.GRAPHICS_SHAPE;
            }, expansionRoot);
            nextPort();
            return;
        }
        if (expansionType == Part.COMMUNICATIONS_ARRAY && blocks > MAX_ANTENNAS_PER_ARRAY) {
            warnAssembly(category,expansionRoot,Status.ANTENNA_LIMIT,expansionRoot); nextPort(); return;
        }
        formedModules.addAll(expansion.blocks.keySet());
        formedModules.addAll(peripheralSockets);
        rememberBounds(expansionRoot,expansion,true);
        expansionMap().put(expansionRoot, expansionType == Part.GRAPHICS_CONTROLLER ? 2 * blocks : blocks);
        if(expansionType==Part.DRIVE_CONTROLLER){
            var members=expansion.blocks.entrySet().stream().filter(e->e.getValue()==Part.DRIVE_PLATTER).map(Map.Entry::getKey).toList();
            platters.addAll(members);
            driveBanks.put(expansionRoot,members);
        }
        if(expansion.count(Part.QUANTUM_ANTENNA)==1) expansion.blocks.forEach((pos,part)->{
            if(part==Part.QUANTUM_ANTENNA) quantumAntennas.add(pos);
        });
        nextPort();
    }

    private void checkFoundation() {
        footprint.addAll(powerConnections);
        footprint.addAll(supplies);
        footprint.addAll(networkControllers);
        int plane = cpu.minY - 1;
        Pos start = new Pos(control.x, plane, control.z);
        if (boardContact == null) {
            stop(Status.BOARD_SUPPORT,start); return;
        }

        work.add(() -> {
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

    private void findBoard(java.util.Iterator<Pos> connectors) {
        if (!connectors.hasNext()) return;
        Pos connector = connectors.next();
        Pos tile = new Pos(connector.x, cpu.minY - 1, connector.z);
        if (at(tile).part == Part.MOTHERBOARD_TILE) {
            boardContact = tile;
            visitBoard(tile);
        } else {
            work.add(() -> findBoard(connectors));
        }
    }

    private void visitBoard(Pos pos) {
        Part part = at(pos).part;
        if (part != Part.MOTHERBOARD_TILE) return;
        if (!board.add(pos)) return;
        Pos above=pos.relative(1);
        Part mounted = at(above).part;
        if ((GraphicsCard.electronic(mounted) || mounted==Part.THERMAL_CONDUCTOR || mounted==Part.COOLANT_PORT || PowerAssembly.shared(mounted)) && !cpu.blocks.containsKey(above)) discoverPower(above);
        if (mounted.cpu() && !cpu.blocks.containsKey(above) && !graphicsMembers.containsKey(above) && !powerMembers.containsKey(above) && !powerPole(above, mounted)
                && !(mounted == Part.HARDWARE_CONNECTOR && peripheralSocket(above, false))) {
            outsideCpu.add(above);
            if (strayCpuBlock == null) strayCpuBlock = above;
            if (mounted == Part.HARDWARE_CONNECTOR) {
                if (strayCpuConnector == null) strayCpuConnector = above;
            }
        }
        for (int face = 2; face < 6; face++) {
            Pos next = pos.relative(face);
            if (!board.contains(next)) work.addFirst(() -> visitBoard(next));
        }
    }

    private void inspectOutsideCpu(Pos pos) {
        if (cpu.blocks.containsKey(pos) || !outsideCpuVisited.add(pos)) return;
        Part part = at(pos).part;
        if (part == Part.CPU_CONTROL) {
            otherCpuControl = pos;
        } else if (part.cpu() && !graphicsMembers.containsKey(pos) && !powerMembers.containsKey(pos) && !powerPole(pos, part)
                && !(part == Part.HARDWARE_CONNECTOR && peripheralSocket(pos, false))) {
            for (int face = 0; face < 6; face++) outsideCpu.add(pos.relative(face));
        }
    }

    private boolean supported(Pos p) {
        return p.y >= cpu.minY && board.contains(new Pos(p.x, cpu.minY - 1, p.z));
    }

    private void warnPeripheral(Category category,Pos member,Part part,Status reason,Pos site) {
        if(part==Part.NETWORK_CONTROLLER || part==Part.DRIVE_CONTROLLER || part==Part.COMMUNICATIONS_ARRAY)
            warnAssembly(category,member,reason,site);
        else warn(category,reason,site);
    }

    private void warnAssembly(Category category,Pos anchor,Status reason,Pos site) {
        warn(category,reason,site);
        rememberAssemblyFault(category,anchor,new Fault(reason,site));
    }

    private void rememberAssemblyFault(Category category,Pos anchor,Fault fault) {
        assemblyFaults.merge(new AssemblyKey(category,anchor),fault,HardwareSurvey::highest);
    }

    private static Fault highest(Fault prior,Fault next) {
        return prior.reason().operationalLimitation() && !next.reason().operationalLimitation()?next:prior;
    }

    private void warn(Category category, Status reason, Pos pos) {
        var fault=new Fault(reason,pos);
        warnings.putIfAbsent(category,fault);
        diagnostics.merge(category,fault,HardwareSurvey::highest);
    }

    private void stop(Status reason, Pos pos) {
        if (status != Status.INSPECTING) return;
        switch (reason) {
            case NOT_CUBE, CPU_SIZE, MISSING_BLOCK, DESK_TERMINAL_IN_CUBE, CONTROL_COUNT, MISSING_PROCESSOR,
                    MISSING_TERMINAL, CONTROL_EXTERIOR -> {
                if (cpuFault == null) cpuFault = new Fault(reason, pos);
                startPorts();
                return;
            }
            case FORMED, BOARD_SUPPORT -> {
                if (cpuFault != null) {
                    reason = cpuFault.reason();
                    pos = cpuFault.position();
                }
            }
            default -> {}
        }
        status = reason;
        diagnostic = pos;
    }

    private void checkPowerContact(Pos contact) {
        for (int face = 0; face < 6; face++) {
            Pos center = contact.relative(face);
            if (!at(center).part.powerController()) continue;

            discoverPower(center);
            PowerAssembly assembly = powerMembers.get(center);
            if (assembly == null) { stop(Status.POWER_CONTACT, center); return; }
            if (powerMembers.get(contact) != assembly) continue;
            if (supplies.contains(center)) return;
            switch (assembly.fault()) {
                case NONE -> {}
                case GAP -> { stop(Status.POWER_GAP, assembly.problem()); return; }
                case WRONG_INPUT_TIER, MISSING_INPUT -> { stop(Status.POWER_INPUT_MISSING, center); return; }
                case STANDARD_BATTERY_REQUIRED -> { stop(Status.POWER_STANDARD_BATTERY_REQUIRED, assembly.problem()); return; }
                case ADVANCED_BATTERY_REQUIRED -> { stop(Status.POWER_ADVANCED_BATTERY_REQUIRED, assembly.problem()); return; }
                case INTERIOR_INPUT -> { stop(Status.POWER_INPUT_INTERIOR, assembly.problem()); return; }
                case EXTRA_CONNECTOR -> { stop(Status.POWER_EXTRA_CONNECTOR, assembly.problem()); return; }
                case SHARED -> { stop(Status.SHARED_POWER_ASSEMBLY, assembly.problem()); return; }
                case SURVEY_LIMIT -> { stop(Status.SAFETY_LIMIT, assembly.problem()); return; }
                case TOO_LARGE -> { stop(Status.POWER_BANK_LIMIT, center); return; }
                case UNAVAILABLE -> { stop(Status.INACCESSIBLE, center); return; }
                default -> { stop(Status.POWER_CONTACT, center); return; }
            }
            Pos opposite = center.relative(face);
            if (!powerConnections.contains(opposite)) { stop(Status.POWER_PAIR, opposite); return; }
            assemblyBounds.put(center,List.of(new PowerAssembly.Bounds(assembly.minimum(),assembly.maximum())));
            footprint.addAll(assembly.members());
            if (supplies.add(center) && supplies.size() > MAX_POWER_CONTROLLERS)
                stop(Status.POWER_CONTROLLER_LIMIT, center);
            return;
        }
        stop(Status.POWER_CONTACT, contact);
    }

    private boolean powerPole(Pos pos, Part part) {
        if (part != Part.HARDWARE_CONNECTOR || !PowerAssembly.besideController(pos, p -> at(p).part)) return false;
        discoverPower(pos);
        return powerMembers.containsKey(pos);
    }
}
