package net.sprocketgames.mainframe.hardware;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.display.DisplaySystem;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Only active survey work goes on the tick queue. Each survey subscribes to the positions it examined. */
public final class CpuLifecycle {
    private record Chunk(ServerLevel level, int x, int z) {
        Chunk(ServerLevel level, BlockPos pos) { this(level, pos.getX() >> 4, pos.getZ() >> 4); }
    }
    private static final class Track {
        final Set<BlockPos> cells = new HashSet<>();
        final Map<Chunk,BlockPos> protectedCells = new HashMap<>();
        final Set<Chunk> chunks = new HashSet<>();
        boolean graphicsDirty;
        HardwarePanels panels = new HardwarePanels();
        Track checking;
        HardwareSurvey scan;
        HardwareSurvey.Result report;
        HardwareSurvey.Pos minimum;
    }
    private static final Map<CpuEntity, Track> TRACKED = new HashMap<>();
    private static final Map<Chunk, Set<CpuEntity>> BY_CHUNK = new HashMap<>();
    private static final LinkedHashMap<CpuEntity, Boolean> QUEUE = new LinkedHashMap<>();
    private static final LinkedHashMap<CpuEntity,Long> RETRY = new LinkedHashMap<>();
    private static final List<Consumer<CpuEntity>> READY = new ArrayList<>();
    private static final List<Consumer<CpuEntity>> INVALID = new ArrayList<>();

    private CpuLifecycle() {}
    public static void listen(Consumer<CpuEntity> ready, Consumer<CpuEntity> invalidated) {
        READY.add(ready);
        INVALID.add(invalidated);
    }
    public static HardwareSurvey.Result report(CpuEntity cpu,java.util.UUID viewer) {
        var track=TRACKED.get(cpu);
        return track!=null && AccessPolicy.canUse(cpu.ownerId(),viewer) && structureAllowed(cpu,viewer) ? track.report : null;
    }
    public static boolean structureAllowed(CpuEntity cpu,java.util.UUID actor) {
        var track=TRACKED.get(cpu);
        if(track==null || !(cpu.getLevel() instanceof ServerLevel level)) return false;
        for(var position:track.protectedCells.values()) {
            if(!AccessPolicy.allowed(level,position,actor))return false;
        }
        return AccessPolicy.allowed(level,cpu.getBlockPos(),actor);
    }
    public static CpuEntity peripheralHost(ServerLevel level, HardwareSurvey.Pos point, Part part, java.util.UUID actor) {
        var candidates = BY_CHUNK.get(new Chunk(level, new BlockPos(point.x(), point.y(), point.z())));
        if (candidates == null) return null;
        CpuEntity match = null;
        for (var cpu : candidates) {
            var result = TRACKED.get(cpu).report;
            if (result == null || !switch (part) {
                case DRIVE_CONTROLLER -> result.drives().containsKey(point);
                case NETWORK_CONTROLLER -> result.networkControllers().contains(point);
                case COMMUNICATIONS_ARRAY -> result.communications().containsKey(point);
                case POWER_CONTROLLER,ADVANCED_POWER_CONTROLLER -> result.powerControllers().contains(point);
                default -> false;
            }) continue;
            if (match != null || report(cpu, actor) == null) return null;
            match = cpu;
        }
        return match;
    }

    // Graphics and communications have no independent owner. A hidden computer must not
    // turn its attached hardware into an apparently unconnected, public diagnostic.
    public static boolean mayInspectModule(ServerLevel level, HardwareSurvey.Pos point,
                                           HardwareSurvey.Category category, java.util.UUID actor) {
        var pos = InspectionLocation.block(point);
        var candidates = BY_CHUNK.get(new Chunk(level, pos));
        if (candidates == null) return true;
        var key = new HardwareSurvey.AssemblyKey(category, point);
        for (var cpu : candidates) {
            var track = TRACKED.get(cpu);
            if (track == null) continue;
            var result = track.report;
            // Retain the previous survey's protection while the replacement is pending.
            boolean attached = result == null ? track.cells.contains(pos)
                    : result.inspection().assemblyFaults().containsKey(key) || switch (category) {
                        case GRAPHICS -> result.inspection().cards().containsKey(point);
                        case COMMUNICATIONS -> result.communications().containsKey(point);
                        default -> false;
                    };
            if (attached && (!AccessPolicy.canUse(cpu.ownerId(), actor) || !structureAllowed(cpu, actor))) return false;
        }
        return true;
    }

    static HardwareSurvey.Fault peripheralFault(ServerLevel level,HardwareSurvey.Pos point,
                                               HardwareSurvey.Category category,java.util.UUID actor){
        var candidates=BY_CHUNK.get(new Chunk(level,InspectionLocation.block(point)));
        if(candidates==null)return null;
        var key=new HardwareSurvey.AssemblyKey(category,point);
        for(var cpu:candidates){
            var result=report(cpu,actor);
            if(result==null)continue;
            var fault=result.inspection().assemblyFaults().get(key);
            if(fault!=null)return fault;
        }
        return null;
    }

    // Physical inspection can still identify a card when its computer failed POST.
    static CpuEntity graphicsInspectionHost(ServerLevel level,HardwareSurvey.Pos point){
        var candidates=BY_CHUNK.get(new Chunk(level,new BlockPos(point.x(),point.y(),point.z())));
        if(candidates!=null)for(var cpu:candidates){
            var track=TRACKED.get(cpu);
            if(track!=null && track.report!=null && track.report.inspection().cards().containsKey(point))return cpu;
        }
        return null;
    }
    public static CpuEntity graphicsHost(ServerLevel level,HardwareSurvey.Pos point,java.util.UUID actor) {
        var pos=new BlockPos(point.x(),point.y(),point.z());
        var candidates=BY_CHUNK.get(new Chunk(level,pos));
        if(candidates!=null)for(var cpu:candidates){
            if(cpu.formation()!=null && cpu.formation().graphicsControllers().containsKey(point)
                    && AccessPolicy.canUse(cpu.ownerId(),actor) && structureAllowed(cpu,actor))return cpu;
        }
        return null;
    }
    public static boolean graphicsOnline(ServerLevel level, HardwareSurvey.Pos point) {
        var candidates = BY_CHUNK.get(new Chunk(level, new BlockPos(point.x(), point.y(), point.z())));
        if (candidates == null) return false;
        for (var cpu : candidates) {
            var formation = cpu.formation();
            if (formation != null && formation.graphicsControllers().containsKey(point)
                    && net.sprocketgames.mainframe.hardware.power.PowerSystem.canRun(level, cpu.getBlockPos())) return true;
        }
        return false;
    }

    static boolean quantumOnline(ServerLevel level, BlockPos pos) {
        var candidates=BY_CHUNK.get(new Chunk(level,pos));
        if(candidates==null)return false;
        var point=new HardwareSurvey.Pos(pos.getX(),pos.getY(),pos.getZ());
        return candidates.stream().anyMatch(cpu->cpu.formation()!=null && cpu.formation().quantumAntennas().contains(point)
                && net.sprocketgames.mainframe.hardware.power.PowerSystem.status(cpu).online());
    }
    static void install() {
        NeoForge.EVENT_BUS.addListener(CpuLifecycle::tick);
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e) -> chunkChanged(e));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e) -> chunkChanged(e));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            HardwarePanels.stopped(); TRACKED.clear(); BY_CHUNK.clear(); QUEUE.clear(); RETRY.clear();
        });
    }
    public static void changed(ServerLevel level,BlockPos pos,BlockState old,BlockState state) {
        var subscribers=BY_CHUNK.get(new Chunk(level,pos));
        if(subscribers==null)return;
        Part before=HardwareBlocks.part(old), after=HardwareBlocks.part(state);
        if (old.getBlock()==state.getBlock() && (old.hasProperty(HardwarePanels.JOINS) || before.powerController() || before.powerInput() || before.battery() || net.sprocketgames.mainframe.core.PowerAssembly.shared(before))) return;
        if (old.getBlock()==state.getBlock() && (old.hasProperty(BlockStateProperties.LIT)
                && (before==Part.PROCESSOR || before==Part.PARALLEL_UNIT || before==Part.CPU_CONTROL)
                || before==Part.ANTENNA_ELEMENT || before==Part.QUANTUM_ANTENNA || before==Part.COOLANT_PIPE
                || (before==Part.RAM || before==Part.DENSE_RAM) && old.getValue(CpuParts.Ram.ALONG_X)==state.getValue(CpuParts.Ram.ALONG_X))) return;
        // Exterior air supplies passive cooling. Mounted traces also depend on face support.
        if(before==Part.OTHER && after==Part.OTHER){
            boolean supportChanged=false;
            for(var face:net.minecraft.core.Direction.values()){
                var beside=pos.relative(face);
                if(!level.hasChunkAt(beside))continue;
                var mount=level.getBlockState(beside);
                if(old.isAir()!=state.isAir() && switch(HardwareBlocks.part(mount)){
                    case GRAPHICS_OUTPUT, GRAPHICS_PROCESSOR, MATRIX_PROCESSOR, GRAPHICS_CAPACITY, GRAPHICS_CONTROLLER, COOLING_FIN, CPU_CONTROL, PROCESSOR, PARALLEL_UNIT, HARDWARE_CASING, HARDWARE_INSPECTION_CASING, HARDWARE_CONNECTOR,
                            THERMAL_CONDUCTOR, COOLANT_PORT, COOLANT_PIPE -> true;
                    default -> false;
                }){supportChanged=true;break;}
                if(mount.getBlock() instanceof HardwareBlocks.SurfaceTrace &&
                        mount.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)==face &&
                        old.isFaceSturdy(level,pos,face)!=state.isFaceSturdy(level,pos,face)){supportChanged=true;break;}
            }
            if(!supportChanged)return;
        }
        if(old.getBlock()==state.getBlock() && before==after && old.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)
                && old.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)==state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)
                && (before==Part.CIRCUIT_TRACE || before==Part.CONTACT_BRIDGE)
                && HardwareBlocks.SurfaceTrace.isolatedFaces(old)==HardwareBlocks.SurfaceTrace.isolatedFaces(state))return;
        boolean graphics=net.sprocketgames.mainframe.core.GraphicsCard.electronic(before) || net.sprocketgames.mainframe.core.GraphicsCard.electronic(after);
        boolean growth=old.isAir() && after==Part.MOTHERBOARD_TILE;
        if (growth) {
            int neighbors=0;
            for (var side:net.minecraft.core.Direction.Plane.HORIZONTAL) {
                var adjacent=pos.relative(side);
                if (level.hasChunkAt(adjacent) && HardwareBlocks.part(level.getBlockState(adjacent))==Part.MOTHERBOARD_TILE) neighbors++;
            }
            // A bridge can join independent computers. Suspend them while the survey resolves ownership.
            growth=neighbors==1 && level.getBlockState(pos.above()).isAir();
        }
        for(var cpu:List.copyOf(subscribers)){
            var t=TRACKED.get(cpu);
            if(t==null || !t.cells.contains(pos) && (t.checking==null || !t.checking.cells.contains(pos)))continue;
            if(cpu.formation()!=null && (growth || graphics && (before==Part.OTHER || after==Part.OTHER))){
                if(graphics && (cpu.formation().inspection().cards().values().stream().anyMatch(card->card.rated()>0)
                        || before==Part.GRAPHICS_PROCESSOR || after==Part.GRAPHICS_PROCESSOR
                        || before==Part.MATRIX_PROCESSOR || after==Part.MATRIX_PROCESSOR)){queue(cpu);continue;}
                if(graphics){t.graphicsDirty=true;DisplaySystem.remove(cpu); }
                QUEUE.put(cpu,true);
            } else queue(cpu);
        }
    }
    private static void chunkChanged(ChunkEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        var pos = e.getChunk().getPos();
        var subscribers = BY_CHUNK.get(new Chunk(level, pos.getMinBlockX() >> 4, pos.getMinBlockZ() >> 4));
        if (subscribers != null) subscribers.forEach(CpuLifecycle::queue);
    }
    static void queue(CpuEntity cpu) {
        if (cpu.isRemoved() || !(cpu.getLevel() instanceof ServerLevel) || cpu.ownerId() == null) return;
        var track=TRACKED.get(cpu);
        if(track!=null)track.report=null;
        RETRY.remove(cpu);
        if (cpu.formation() != null) {
            cpu.setFormation(null);
            INVALID.forEach(listener -> listener.accept(cpu));
        }
        QUEUE.put(cpu, true);
    }
    private static void removeFromChunk(CpuEntity cpu,Chunk key){
        var members=BY_CHUNK.get(key);
        if(members!=null){members.remove(cpu);if(members.isEmpty())BY_CHUNK.remove(key);}
    }
    private static void discardChecking(CpuEntity cpu,Track track){
        for(var key:track.checking.chunks)if(!track.chunks.contains(key))removeFromChunk(cpu,key);
        track.checking=null;
    }
    private static void unsubscribe(CpuEntity cpu, Track track) {
        track.protectedCells.clear();
        for (Chunk key : track.chunks) {
            Set<CpuEntity> members = BY_CHUNK.get(key);
            if (members != null) {
                members.remove(cpu);
                if (members.isEmpty()) BY_CHUNK.remove(key);
            }
        }
        track.chunks.clear();
        track.cells.clear();
    }
    public static void remove(CpuEntity cpu) {
        RETRY.remove(cpu);
        QUEUE.remove(cpu);
        var track = TRACKED.remove(cpu);
        if (track != null) {track.panels.clear();if(track.checking!=null)unsubscribe(cpu,track.checking);unsubscribe(cpu, track);}
        if (cpu.formation() != null) {
            cpu.setFormation(null);
            INVALID.forEach(listener -> listener.accept(cpu));
        }
    }
    private static int previousNetworkSlots;

    private static void tick(ServerTickEvent.Post event) {
        int slots = HardwareSurvey.networkControllerSlots(net.sprocketgames.mainframe.runtime.NetworkConfig.addressLimit());
        if (slots != previousNetworkSlots) {
            previousNetworkSlots = slots;
            for (var cpu : TRACKED.keySet()) queue(cpu);
        }
        if(!RETRY.isEmpty()) {
            var head=RETRY.firstEntry();
            if(event.getServer().getTickCount()>=head.getValue()) {
                var cpu=RETRY.pollFirstEntry().getKey();
                if(cpu.formation()==null) queue(cpu);
                else QUEUE.put(cpu,true);
            }
        }
        int budget = 1024;
        int waiting = QUEUE.size();
        while (waiting-- > 0 && budget > 0) {
            var scheduled = QUEUE.pollFirstEntry();
            var cpu = scheduled.getKey();
            if (cpu.isRemoved() || !(cpu.getLevel() instanceof ServerLevel level)
                    || net.sprocketgames.mainframe.runtime.LoadedWorld.blockEntity(level,cpu.getBlockPos()) != cpu) {
                remove(cpu); continue;
            }
            var track = TRACKED.computeIfAbsent(cpu, key -> new Track());
            if(cpu.advanced()!=null){
                budget--;
                var chunk=new Chunk(level,cpu.getBlockPos());
                track.cells.add(cpu.getBlockPos());
                track.chunks.add(chunk);
                BY_CHUNK.computeIfAbsent(chunk,ignored->new HashSet<>()).add(cpu);
                if(!AccessPolicy.automationAllowed(level,cpu.getBlockPos(),cpu.ownerId())){
                    RETRY.put(cpu,event.getServer().getTickCount()+200L);
                    continue;
                }
                if(cpu.formation()==null){
                    track.report=cpu.advanced().formation(level);
                    cpu.setFormation(track.report);
                    cpu.faults.commissioned();
                    READY.forEach(listener->listener.accept(cpu));
                }
                continue;
            }
            if (scheduled.getValue() || track.scan == null) {
                // Keep the active subscriptions and permissions valid until the replacement survey completes.
                if(track.checking!=null)discardChecking(cpu,track);
                var next=new Track();
                track.checking=next;
                track.scan = HardwareBlocks.survey(level, cpu.getBlockPos(), pos -> {
                    next.cells.add(pos);
                    var chunk = new Chunk(level, pos);
                    next.protectedCells.putIfAbsent(chunk,pos);
                    if (next.chunks.add(chunk)) BY_CHUNK.computeIfAbsent(chunk, key -> new HashSet<>()).add(cpu);
                    return AccessPolicy.automationAllowed(level, pos, cpu.ownerId());
                });
            }
            budget -= track.scan.advance(Math.min(budget, 256));
            if (track.scan.status() == HardwareSurvey.Status.INSPECTING) QUEUE.putIfAbsent(cpu,false);
            else {
                var next=track.checking;
                boolean refreshGraphics=track.graphicsDirty;
                for(var chunk:track.chunks)if(!next.chunks.contains(chunk))removeFromChunk(cpu,chunk);
                next.panels=track.panels;next.scan=track.scan;track.checking=null;track=next;TRACKED.put(cpu,next);
                var previous=cpu.formation();
                track.report=track.scan.result();
                if (track.report.thermal()!=null && track.report.inspection().cpuFault()==null)
                    track.panels.form(level, track.scan.localBlocks(),HardwarePanels.CPU);
                else track.panels.clear();
                if (track.scan.status() == HardwareSurvey.Status.FORMED) {
                    var diskWarning=track.report.inspection().warnings().get(HardwareSurvey.Category.STORAGE);
                    if(diskWarning!=null && diskWarning.reason()==HardwareSurvey.Status.DRIVE_UNAVAILABLE)
                        RETRY.put(cpu,event.getServer().getTickCount()+200L);
                    track.minimum=track.scan.cpuMinimum();
                    cpu.setFormation(track.report);
                    cpu.faults.commissioned();
                    if(previous==null)READY.forEach(listener -> listener.accept(cpu));
                    else if(refreshGraphics || !previous.graphicsControllers().equals(track.report.graphicsControllers())) DisplaySystem.formed(cpu);
                } else {
                    if(previous!=null){cpu.setFormation(null);INVALID.forEach(listener->listener.accept(cpu));}
                    if(cpu.faults.formed() && track.scan.status()!=HardwareSurvey.Status.INACCESSIBLE
                            && AccessPolicy.automationAllowed(level,cpu.getBlockPos(),cpu.ownerId())){
                        var frame=cpu.faults.inspect(cpu.computerId(),"",level.getGameTime(),e->NotificationService.fault(cpu,e));
                        // A failed survey is authoritative. Other operating readings are unavailable.
                        frame.critical(net.sprocketgames.mainframe.core.FaultTracker.Issue.ASSEMBLY,"assembly");
                    }
                    if(track.scan.status()==HardwareSurvey.Status.INACCESSIBLE)
                        RETRY.put(cpu,event.getServer().getTickCount()+200L);
                }
                track.scan = null;
            }
        }
    }
}
