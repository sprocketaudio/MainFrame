package net.sprocketgames.mainframe.hardware;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

final class ProductionLedger {
    record Attribution(UUID operator, UUID owner) {}
    record Counter(ProductionTracking.Metric metric, Attribution attribution, String item, long count) {}
    record Archive(java.util.List<Counter> counters, Map<UUID, Map<String, String>> signals) {}
    private record Key(ProductionTracking.Metric metric, Attribution attribution, String item) {}

    private final Map<Key, Long> counters = new HashMap<>();
    private final Map<UUID, Map<String, String>> signals = new HashMap<>();
    private final Runnable dirty;

    ProductionLedger(Runnable dirty) { this.dirty = dirty; }

    void add(ProductionTracking.Metric metric, UUID operator, UUID owner, String item, long count) {
        if (count <= 0) return;
        counters.merge(new Key(metric, new Attribution(operator, owner), item), count, ProductionLedger::sum);
        dirty.run();
    }

    void control(UUID device, String channel, String signal, boolean changed, boolean manual, UUID operator, UUID owner) {
        String previous = signals.computeIfAbsent(device, ignored -> new HashMap<>()).put(channel, signal);
        if (signal.equals(previous)) return;
        dirty.run();
        if (changed && !manual) add(ProductionTracking.Metric.CONTROL_CHANGES, operator, owner, "", 1);
    }

    long count(ProductionTracking.Metric metric, UUID operator, UUID owner, String item) {
        return counters.entrySet().stream().filter(entry -> {
            Key key = entry.getKey();
            return key.metric == metric && (item == null || item.equals(key.item))
                    && (operator == null || operator.equals(key.attribution.operator))
                    && (owner == null || owner.equals(key.attribution.owner));
        }).mapToLong(Map.Entry::getValue).reduce(0, ProductionLedger::sum);
    }

    Set<String> synthesised(UUID operator) {
        return counters.keySet().stream().filter(key -> key.metric == ProductionTracking.Metric.SYNTHESISED_ITEMS
                && operator.equals(key.attribution.operator)).map(Key::item).collect(Collectors.toUnmodifiableSet());
    }

    private static long sum(long a, long b) { return Math.min(Long.MAX_VALUE - b, a) + b; }

    Archive archive() {
        return new Archive(counters.entrySet().stream().map(entry -> new Counter(entry.getKey().metric,
                entry.getKey().attribution, entry.getKey().item, entry.getValue())).toList(), signals);
    }

    void load(Archive archive) {
        for (var counter : archive.counters) {
            if (counter.metric == null || counter.attribution == null || counter.item == null || counter.count <= 0)
                throw new IllegalArgumentException("Invalid production counter");
            counters.put(new Key(counter.metric, counter.attribution, counter.item), counter.count);
        }
        archive.signals.forEach((device, channels) -> signals.put(device, new HashMap<>(Map.copyOf(channels))));
    }

    void clear() {
        counters.clear();
        signals.clear();
    }
}
