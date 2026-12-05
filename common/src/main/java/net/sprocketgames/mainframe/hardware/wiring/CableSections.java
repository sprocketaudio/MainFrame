package net.sprocketgames.mainframe.hardware.wiring;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Stable, short pieces of an installed centreline for nearby observers. */
final class CableSections {
    static final int POINTS_PER_SECTION = 65;
    private static final double SECTION_LENGTH = 8;
    private static final Map<ServerLevel, Map<WireMap.Lead, CableSections>> WORLDS = new WeakHashMap<>();
    final List<WireView.Span> spans;
    private final List<BlockPos> claimChunks;
    private final int startAnchor, endAnchor;

    private CableSections(List<Vec3> path, CableKind kind, Direction start, Direction end, WireMap.Lead lead,
                          int startAnchor, int endAnchor) {
        this.startAnchor = startAnchor;
        this.endAnchor = endAnchor;
        var chunks = new HashMap<Long, BlockPos>();
        for (var p : PatchShape.cells(lead)) {
            long key = (long)(p.getX() >> 4) << 32 | Integer.toUnsignedLong(p.getZ() >> 4);
            chunks.putIfAbsent(key, p);
        }
        claimChunks = List.copyOf(chunks.values());
        var points = new ArrayList<Vec3>();
        points.add(path.getFirst());
        // Split very long straight segments too, so their middles remain visible without their endpoints.
        for (int i = 1; i < path.size(); i++) {
            var from = points.getLast();
            var to = path.get(i);
            double distance = from.distanceTo(to);
            if (distance < 1e-8) continue;
            int steps = Math.max(1, (int)Math.ceil(distance / SECTION_LENGTH));
            for (int j = 1; j < steps; j++) points.add(from.lerp(to, j / (double)steps));
            points.add(to);
        }
        var pieces = new ArrayList<WireView.Span>();
        int first = 0;
        double distance = 0;
        for (int i = 1; i < points.size(); i++) {
            distance += points.get(i-1).distanceTo(points.get(i));
            if (distance < SECTION_LENGTH && i-first+1 < POINTS_PER_SECTION && i+1 < points.size()) continue;
            pieces.add(new WireView.Span(kind, first == 0 ? start : null, i+1 == points.size() ? end : null,
                    first == 0 ? null : points.get(first-1), i+1 == points.size() ? null : points.get(i+1),
                    List.copyOf(points.subList(first,i+1))));
            first = i;
            distance = 0;
        }
        spans = List.copyOf(pieces);
    }

    static CableSections get(ServerLevel level, WireMap.Lead lead) {
        var cache = WORLDS.computeIfAbsent(level, ignored -> new WeakHashMap<>());
        var known = cache.get(lead);
        int start = displayAnchor(level,lead,lead.start(),lead.startAnchor(),known == null ? -1 : known.startAnchor);
        int end = displayAnchor(level,lead,lead.end(),lead.endAnchor(),known == null ? -1 : known.endAnchor);
        if (known != null && known.startAnchor == start && known.endAnchor == end) return known;
        int a = start < 0 ? lead.startAnchor() : start;
        int b = end < 0 ? lead.endAnchor() : end;
        List<Vec3> path = lead.route();
        if (path.isEmpty()) {
            // Pre-route saves store the two anchors and the original hanging curve.
            var displayShape = new WireMap.Lead(lead.start(),lead.end(),lead.domain(),lead.owner(),lead.paid(),a,b);
            var sampled = new ArrayList<Vec3>();
            sampled.add(CableGeometry.plugTip(lead.start(),a));
            for (int i=1; i<PatchShape.SEGMENTS; i++) sampled.add(PatchShape.point(displayShape,i));
            sampled.add(CableGeometry.plugTip(lead.end(),b));
            path = sampled;
        } else if (a != lead.startAnchor() || b != lead.endAnchor()) {
            // Re-seat only the visible ends. Keep the player's saved bends and cable cost.
            var adjusted = new ArrayList<>(path);
            if (a != lead.startAnchor()) adjusted.set(0,CableGeometry.plugTip(lead.start(),a));
            if (b != lead.endAnchor()) adjusted.set(adjusted.size()-1,CableGeometry.plugTip(lead.end(),b));
            path = adjusted;
        }
        var result = new CableSections(path,lead.kind(),PortGeometry.face(lead.start(),a),PortGeometry.face(lead.end(),b),lead,start,end);
        cache.put(lead,result);
        return result;
    }

    private static int displayAnchor(ServerLevel level,WireMap.Lead lead,WireMap.Port port,int saved,int known) {
        if (known >= 0 || !CableTerrain.loaded(level,port.pos())) return known;
        var state = level.getBlockState(port.pos());
        boolean broadcast = state.getBlock() instanceof BroadcastHubBlock;
        if (broadcast || !lead.route().isEmpty()) {
            if ((!port.physical() && !port.power() && !broadcast) || !PortGeometry.installedAnchor(state,port,saved)) return saved;
        }
        if (port.physical() && !LegacySockets.allows(state,port.face(),lead.domain())) return saved;
        int current = CableGeometry.socketAnchor(state,port);
        return current < 0 ? saved : current;
    }

    boolean allowed(ServerLevel level, UUID actor, Map<Long,Boolean> decisions) {
        for (var p : claimChunks) {
            long key = (long)(p.getX() >> 4) << 32 | Integer.toUnsignedLong(p.getZ() >> 4);
            if (!decisions.computeIfAbsent(key, ignored -> AccessPolicy.passiveRouteAllowed(level,p,actor))) return false;
        }
        return true;
    }

    static void clear() { WORLDS.clear(); }
}
