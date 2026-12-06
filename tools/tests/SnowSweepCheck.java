package net.sprocketgames.mainframe.hardware;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import net.sprocketgames.mainframe.core.CpuThermals;
import net.sprocketgames.mainframe.core.GraphicsCard;
import net.sprocketgames.mainframe.core.HardwareSurvey.Cell;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.SnowSweep;
import net.sprocketgames.mainframe.core.ThermalBalance;

public final class SnowSweepCheck {
    public static void main(String[] args) throws java.io.IOException {
        try (var resource = SnowSweepCheck.class.getResourceAsStream(
                "/data/minecraft/tags/block/snow_layer_cannot_survive_on.json")) {
            require(resource != null, "missing snow support tag");
            var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(
                    resource, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var values = new HashSet<String>();
            json.getAsJsonArray("values").forEach(value -> values.add(value.getAsString()));
            require(!json.get("replace").getAsBoolean() && values.containsAll(Set.of("mainframe:ram",
                    "mainframe:dense_ram", "mainframe:circuit_trace", "mainframe:contact_bridge",
                    "mainframe:antenna_element", "mainframe:quantum_antenna", "mainframe:cooling_fin")),
                    "incomplete snow support exclusions");
        }

        var positions = IntStream.range(0, 16384).mapToObj(i -> new Pos(i,0,0)).toList();
        var visited = new HashSet<Pos>();
        for (int phase = 0; phase < SnowSweep.INTERVAL; phase++) {
            int before = visited.size();
            SnowSweep.visit(positions, phase, p -> {
                require(visited.add(p), "position visited twice");
                return true;
            });
            require(visited.size() - before <= Math.ceilDiv(positions.size(), SnowSweep.INTERVAL), "unbounded slice");
        }
        require(visited.size() == positions.size(), "incomplete sweep");

        var root = new Pos(0,0,0);
        var processor = new Pos(1,0,0);
        var parts = Map.of(root, Part.GRAPHICS_CONTROLLER, processor, Part.GRAPHICS_PROCESSOR,
                new Pos(2,0,0), Part.GRAPHICS_CAPACITY, new Pos(3,0,0), Part.HARDWARE_CONNECTOR);
        var terrain = new Pos(1,1,2);
        var externalCable = new Pos(1,1,3);
        var snow = new HashSet<>(Set.of(processor.relative(1), terrain, externalCable));
        var exposure = new HashMap<Pos,Cell>();
        exposure.put(processor.relative(1), new Cell(Part.OTHER,0,-1,0,false));
        var blocked = card(root, parts, exposure);
        var hot = new CpuThermals(blocked.layout(), 145, ThermalBalance.DEFAULT);
        hot.tick(0,0);
        require(hot.reading().passiveHeat() == 0 && hot.hottest() >= 145, "blocked card still cooling or below shutdown");
        require(hot.warmAt(processor, SnowSweep.MELT_TEMPERATURE), "hot offline GPU must melt layers");
        var cold = new CpuThermals(blocked.layout(), 20, ThermalBalance.DEFAULT);
        require(!cold.warmAt(processor, SnowSweep.MELT_TEMPERATURE), "cold offline GPU melted layers");

        var members = SnowSweep.ordered(blocked.parts().keySet());
        for (int phase = 0; phase < SnowSweep.INTERVAL; phase++) {
            SnowSweep.visit(members, phase, p -> {
                Pos above = p.relative(1);
                if (snow.remove(above)) exposure.put(above, new Cell(Part.OTHER));
                return true;
            });
        }
        require(!snow.contains(processor.relative(1)) && snow.containsAll(Set.of(terrain, externalCable)),
                "online sweep missed GPU snow or touched unrelated blocks");

        var reopened = card(root, parts, exposure);
        var recovering = new CpuThermals(reopened.layout(), 20, ThermalBalance.DEFAULT);
        recovering.restoreCard(root, hot.cardHeat(root));
        recovering.tick(0,0);
        require(recovering.reading().passiveHeat() > 0 && recovering.hottest() < hot.hottest(),
                "updated exposure did not restore passive cooling");
        for (int tick = 0; tick < 3000; tick++) recovering.tick(0,0);
        require(recovering.hottest() < 105, "card failed to recover below thermal restart threshold");

        var interrupted = new HashSet<Pos>();
        SnowSweep.visit(positions, 0, p -> { interrupted.add(p); return false; });
        require(interrupted.size() == 1, "invalidated sweep continued visiting hardware");
        System.out.println("Snow sweep and GPU cooling regression checks passed");
    }

    private static GraphicsCard card(Pos root, Map<Pos,Part> parts, Map<Pos,Cell> exposure) {
        var card = GraphicsCard.inspect(root, parts, p -> exposure.getOrDefault(p,
                new Cell(parts.getOrDefault(p, Part.OTHER),0,-1,0,false)));
        require(card.valid() && card.layout() != null, "invalid graphics fixture");
        return card;
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
