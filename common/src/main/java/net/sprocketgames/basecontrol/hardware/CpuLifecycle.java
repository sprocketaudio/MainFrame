package net.sprocketgames.basecontrol.hardware;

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
import net.sprocketgames.basecontrol.core.HardwareSurvey.Part;
import net.sprocketgames.basecontrol.hardware.display.DisplaySystem;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.basecontrol.core.HardwareSurvey;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;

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
    private static final List<BiConsumer<ServerPlayer,CpuEntity>> INSPECT = new ArrayList<>();

    private CpuLifecycle() {}
    public static void listen(Consumer<CpuEntity> ready, Consumer<CpuEntity> invalidated) {
        READY.add(ready);
        INVALID.add(invalidated);
    }
    public static void onInspect(BiConsumer<ServerPlayer,CpuEntity> listener) { INSPECT.add(listener); }
    public static HardwareSurvey.Result report(CpuEntity cpu,java.util.UUID viewer) {
        var track=TRACKED.get(cpu);
        return track!=null && AccessPolicy.teammate(cpu.ownerId(),viewer) && structureAllowed(cpu,viewer) ? track.report : null;
    }
    public static boolean structureAllowed(CpuEntity cpu,java.util.UUID actor) {
        var track=TRACKED.get(cpu);
        if(track==null || !(cpu.getLevel() instanceof ServerLevel level)) return false;
        for(var position:track.protectedCells.values()) {
            if(!AccessPolicy.allowed(level,position,actor))return false;
        }
        return AccessPolicy.allowed(level,cpu.getBlockPos(),actor);
    }
    public static CpuEntity attachedCpu(ServerLevel level,BlockPos block,java.util.UUID actor) {
        var candidates=BY_CHUNK.get(new Chunk(level,block));
        if (candidates==null || !AccessPolicy.allowed(level,block,actor)) return null;
        for(var cpu:candidates) {
            var track=TRACKED.get(cpu);
            if (track==null || track.minimum==null || cpu.formation()==null) continue;
            int x=block.getX()-track.minimum.x(), y=block.getY()-track.minimum.y(), z=block.getZ()-track.minimum.z();
            int width=cpu.formation().width();
            if (x>=0 && x<width && y>=0 && y<width && z>=0 && z<width
                    && AccessPolicy.teammate(cpu.ownerId(),actor) && structureAllowed(cpu,actor)) return cpu;
        }
        return null;
    }
    static void describe(ServerPlayer player, CpuEntity cpu) {
        if (cpu.formation() != null) INSPECT.forEach(listener -> listener.accept(player, cpu));
    }
    static void install() {
        NeoForge.EVENT_BUS.addListener(CpuLifecycle::tick);
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e) -> chunkChanged(e));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e) -> chunkChanged(e));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            TRACKED.clear(); BY_CHUNK.clear(); QUEUE.clear(); RETRY.clear();
        });
    }
    public static void changed(ServerLevel level,BlockPos pos,BlockState old,BlockState state) {
        var subscribers=BY_CHUNK.get(new Chunk(level,pos));
        if(subscribers==null)return;
        Part before=HardwareBlocks.part(old), after=HardwareBlocks.part(state);
        // Survey cells outside hardware matter only when their block supports a mounted trace.
        if(before==Part.OTHER && after==Part.OTHER){
            boolean supportChanged=false;
            for(var face:net.minecraft.core.Direction.values()){
                var beside=pos.relative(face);
                if(!level.hasChunkAt(beside))continue;
                var mount=level.getBlockState(beside);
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
        boolean graphics=before==Part.GRAPHICS_CONTROLLER || before==Part.GRAPHICS_CAPACITY || after==Part.GRAPHICS_CONTROLLER || after==Part.GRAPHICS_CAPACITY;
        boolean growth=old.isAir() && after==Part.MOTHERBOARD_TILE;
        for(var cpu:List.copyOf(subscribers)){
            var t=TRACKED.get(cpu);
            if(t==null || !t.cells.contains(pos) && (t.checking==null || !t.checking.cells.contains(pos)))continue;
            if(cpu.formation()!=null && (growth || graphics && (before==Part.OTHER || after==Part.OTHER))){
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
        if (track != null) {if(track.checking!=null)unsubscribe(cpu,track.checking);unsubscribe(cpu, track);}
        if (cpu.formation() != null) {
            cpu.setFormation(null);
            INVALID.forEach(listener -> listener.accept(cpu));
        }
    }
    private static int previousNetworkSlots;

    private static void tick(ServerTickEvent.Post event) {
        int slots = HardwareSurvey.networkControllerSlots(net.sprocketgames.basecontrol.runtime.NetworkConfig.addressLimit());
        if (slots != previousNetworkSlots) {
            previousNetworkSlots = slots;
            for (var cpu : TRACKED.keySet()) queue(cpu);
        }
        if(!RETRY.isEmpty()) {
            var head=RETRY.firstEntry();
            if(event.getServer().getTickCount()>=head.getValue())queue(RETRY.pollFirstEntry().getKey());
        }
        int budget = 1024;
        int waiting = QUEUE.size();
        while (waiting-- > 0 && budget > 0) {
            var scheduled = QUEUE.pollFirstEntry();
            var cpu = scheduled.getKey();
            if (cpu.isRemoved() || !(cpu.getLevel() instanceof ServerLevel level)
                    || net.sprocketgames.basecontrol.runtime.LoadedWorld.blockEntity(level,cpu.getBlockPos()) != cpu) {
                remove(cpu); continue;
            }
            var track = TRACKED.computeIfAbsent(cpu, key -> new Track());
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
                    return AccessPolicy.allowed(level, pos, cpu.ownerId());
                });
            }
            budget -= track.scan.advance(Math.min(budget, 256));
            if (track.scan.status() == HardwareSurvey.Status.INSPECTING) QUEUE.putIfAbsent(cpu,false);
            else {
                var next=track.checking;
                boolean refreshGraphics=track.graphicsDirty;
                for(var chunk:track.chunks)if(!next.chunks.contains(chunk))removeFromChunk(cpu,chunk);
                next.scan=track.scan;track.checking=null;track=next;TRACKED.put(cpu,next);
                var previous=cpu.formation();
                track.report=track.scan.result();
                if (track.scan.status() == HardwareSurvey.Status.FORMED) {
                    track.minimum=track.scan.cpuMinimum();
                    cpu.setFormation(track.report);
                    if(previous==null)READY.forEach(listener -> listener.accept(cpu));
                    else if(refreshGraphics || !previous.graphicsControllers().equals(track.report.graphicsControllers())) DisplaySystem.formed(cpu);
                } else {
                    if(previous!=null){cpu.setFormation(null);INVALID.forEach(listener->listener.accept(cpu));}
                    if(track.scan.status()==HardwareSurvey.Status.INACCESSIBLE || track.scan.status()==HardwareSurvey.Status.DRIVE_UNAVAILABLE)
                        RETRY.put(cpu,event.getServer().getTickCount()+200L);
                }
                track.scan = null;
            }
        }
    }
}
