package net.sprocketgames.mainframe.hardware;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import net.sprocketgames.mainframe.core.ProductionMonitor;
import static net.sprocketgames.mainframe.hardware.ProductionTracking.Metric.*;

public final class ProductionTrackingCheck {
    public static void main(String[] args) {
        var owner = UUID.randomUUID();
        var operator = UUID.randomUUID();
        var device = UUID.randomUUID();
        String item = "minecraft:packed_ice";
        try (var reader = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of(
                "../../examples/production-tracking/data/example/advancement/synthesise_packed_ice.json"))) {
            var criterion = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject()
                    .getAsJsonObject("criteria").getAsJsonObject("synthesised_packed_ice");
            assert criterion.get("trigger").getAsString().equals("mainframe:synthesised_item");
            assert criterion.getAsJsonObject("conditions").get("item").getAsString().equals(item);
        } catch (java.io.IOException error) {
            throw new AssertionError(error);
        }
        var party = new MaterialResearch.Scope(UUID.randomUUID(), true);
        var state = new MaterialWorldState(() -> {});
        state.completeSynthesis(party, "example:material/ice");
        assert state.production.synthesised(operator).isEmpty();
        assert !ProductionMonitor.canBufferBatch(64, 4, 64);
        assert state.production.synthesised(operator).isEmpty();
        assert ProductionMonitor.canBufferBatch(60, 4, 64);
        state.production.add(SYNTHESISED_ITEMS, operator, owner, item, 4);
        assert !ProductionMonitor.canBufferBatch(64, 4, 64);
        state.production.control(device, "machine", "false", true, false, operator, owner);
        state.production.control(device, "machine", "false", false, false, operator, owner);
        state.production.add(AUTOMATIC_EXPORT_ITEMS, operator, owner, item, 0);
        state.production.add(AUTOMATIC_EXPORT_ITEMS, operator, owner, item, 3);
        state.production.add(MANUFACTURED_ITEMS, owner, owner, item, 2);
        var restored = new MaterialWorldState(() -> {});
        restored.load(state.bytes());
        assert restored.writable();
        assert restored.completedProductions(party).contains("example:material/ice");
        assert restored.production.synthesised(operator).equals(Set.of(item));
        assert restored.production.synthesised(owner).isEmpty();
        assert restored.production.count(SYNTHESISED_ITEMS, operator, owner, item) == 4;
        assert restored.production.count(SYNTHESISED_ITEMS, owner, null, item) == 0;
        restored.production.control(device, "machine", "false", true, false, operator, owner);
        assert restored.production.count(CONTROL_CHANGES, operator, owner, null) == 1;
        restored.production.control(device, "machine", "true", true, true, owner, owner);
        assert restored.production.count(CONTROL_CHANGES, null, owner, null) == 1;
        restored.production.control(device, "machine", "false", true, false, operator, owner);
        assert restored.production.count(CONTROL_CHANGES, operator, owner, null) == 2;
        assert restored.production.count(AUTOMATIC_EXPORT_ITEMS, operator, owner, item) == 3;
        assert restored.production.count(MANUFACTURED_ITEMS, owner, owner, item) == 2;
        var previousArchive = new Gson().fromJson(new String(state.bytes(), StandardCharsets.UTF_8),
                com.google.gson.JsonObject.class);
        previousArchive.addProperty("version", 8);
        previousArchive.remove("production");
        var upgraded = new MaterialWorldState(() -> {});
        upgraded.load(previousArchive.toString().getBytes(StandardCharsets.UTF_8));
        assert upgraded.writable() && upgraded.completedProductions(party).contains("example:material/ice");
        assert upgraded.production.synthesised(operator).isEmpty();
        System.out.println("Production tracking persistence, attribution and duplicate checks passed.");
    }
}
