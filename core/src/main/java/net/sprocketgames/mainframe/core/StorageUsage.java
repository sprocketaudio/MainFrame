package net.sprocketgames.mainframe.core;

import java.util.EnumMap;
import java.util.Map;

public record StorageUsage(int installed, int accessible, long usedMb, Map<Assignment, Allocation> allocations, boolean layoutComplete) {
    public enum Assignment {
        REPORTING("reporting"), MINING("mining_partition"), BIOLOGICAL("biological_partition");

        private final String label;
        Assignment(String label) { this.label = label; }
        public String label() { return label; }
        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
        public static Assignment byId(String id) {
            for (var assignment : values()) if (assignment.id().equals(id)) return assignment;
            return null;
        }
    }

    public record Allocation(int platters, long usedMb) {
        public long capacityMb() { return (long) platters * SignaturePlatter.CAPACITY; }
    }

    public long capacityMb() { return (long) installed * SignaturePlatter.CAPACITY; }
    public boolean complete() { return layoutComplete && accessible == installed; }
    public Allocation allocation(Assignment assignment) {
        return allocations.getOrDefault(assignment, new Allocation(0, 0));
    }

    public static final class Builder {
        private final EnumMap<Assignment, Allocation> allocations = new EnumMap<>(Assignment.class);
        private int accessible;
        private long used;

        public void add(Assignment assignment, int stored) {
            var old = allocations.getOrDefault(assignment, new Allocation(0, 0));
            allocations.put(assignment, new Allocation(old.platters() + 1, old.usedMb() + stored));
            accessible++;
            used += stored;
        }

        public StorageUsage finish(int installed) {
            return finish(installed,true);
        }

        public StorageUsage finish(int installed, boolean layoutComplete) {
            return new StorageUsage(installed, accessible, used, Map.copyOf(allocations), layoutComplete);
        }
    }
}
