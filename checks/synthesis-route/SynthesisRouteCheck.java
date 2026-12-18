package net.sprocketgames.mainframe.hardware;

import com.google.gson.JsonParser;
import java.util.Set;
import net.sprocketgames.mainframe.core.GpuScheduler;
import net.sprocketgames.mainframe.core.GpuScheduler.Card;
import net.sprocketgames.mainframe.core.GpuScheduler.Key;
import net.sprocketgames.mainframe.core.GpuScheduler.Kind;
import net.sprocketgames.mainframe.core.GpuScheduler.Request;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import java.util.List;

public final class SynthesisRouteCheck {
    public static void main(String[] args) {
        check(minimum("{}") == 0, "Omitting the gate must preserve the existing tier");
        check(minimum("{\"vram_mb\":512}") == 0, "Old VRAM values must not become CPU requirements");
        for (String bad : List.of("0", "-1", "4097", "40.5", "\"40\"", "null")) {
            try {
                minimum("{\"min_mips\":" + bad + "}");
                throw new AssertionError("Invalid minimum accepted: " + bad);
            } catch (IllegalArgumentException | ArithmeticException expected) {
                // Rejected by route validation.
            }
        }
        var route = new MaterialCatalogue.Simulation("example:family/test", 2, Set.of(), "none",
                100, 2400, 4, minimum("{\"min_mips\":40}"));
        check(!route.meetsMinimumMips(39) && route.meetsMinimumMips(40) && route.meetsMinimumMips(41),
                "Rated capacity must include the exact threshold");
        var material = new MaterialCatalogue.Material("example:material/test",
                new MaterialCatalogue.Unlock("known", 0, Set.of(), List.of(), List.of(), "", ""),
                1, "minecraft:packed_ice", 200, false, route, null, List.of(), List.of(),
                DiscoveryRules.read(new com.google.gson.JsonObject()));
        var view = MaterialRouteView.route(material, new MaterialResearch.Discovery(0, true));
        check(view.minMips() == 40 && view.totalCpuWork() == 900 && view.gpuWork() == 2400,
                "Recipe projections must carry the gate and original CPU and GPU costs");
        var pos = new Pos(0, 0, 0);
        var card = new Card(pos, 0, 0, 64, 0, 64);
        var synthesis = new Request(new Key(Kind.SIMULATION, "synthesis"), pos, 0, 100, 0, route.gpuWork());
        var mining = new Request(new Key(Kind.MINING, "mining"), pos, 0, 100, 256, 100);
        var plan = new GpuScheduler().plan(0, List.of(card), List.of(synthesis, mining));
        check(plan.grants().size() == 1 && plan.grants().getFirst().work().matrix() == 64,
                "Synthesis must receive Matrix work on a card without VRAM, while mining requires memory");
    }

    private static int minimum(String json) {
        return MaterialCatalogue.minimumMips(JsonParser.parseString(json).getAsJsonObject());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
