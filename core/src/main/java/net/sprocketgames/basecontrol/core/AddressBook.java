package net.sprocketgames.basecontrol.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Device numbers are local to the computer. Missing devices release their slot after a complete survey. */
public final class AddressBook {
    public static final int MAXIMUM = 4096;
    private final Map<UUID, Integer> slots = new HashMap<>();

    public boolean reconcile(Collection<UUID> reachable, int capacity) {
        if (capacity < 1 || capacity > MAXIMUM) throw new IllegalArgumentException("Invalid address capacity");
        Set<UUID> present = new HashSet<>(reachable);
        boolean changed = slots.entrySet().removeIf(e -> !present.contains(e.getKey()) || e.getValue() > capacity);
        if (slots.size() >= capacity || slots.size() == present.size()) return changed;
        boolean[] used = new boolean[capacity + 1];
        for (int slot : slots.values()) used[slot] = true;
        int next = 1;
        for (UUID id : new TreeSet<>(present)) {
            if (slots.containsKey(id)) continue;
            while (next <= capacity && used[next]) next++;
            if (next > capacity) break;
            slots.put(id, next++);
            changed = true;
        }
        return changed;
    }

    public int address(UUID id) { return slots.getOrDefault(id, 0); }
    public int size() { return slots.size(); }

    public String encode() {
        if (slots.isEmpty()) return "";
        StringBuilder out = new StringBuilder("1");
        slots.entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(
                e -> out.append('|').append(e.getValue()).append('=').append(e.getKey()));
        return out.toString();
    }

    public void restore(String data) {
        slots.clear();
        if (data.isEmpty() || data.length() > MAXIMUM * 42 + 1 || !data.startsWith("1|")) return;
        Map<UUID, Integer> decoded = new HashMap<>();
        Set<Integer> occupied = new HashSet<>();
        try {
            for (String entry : data.substring(2).split("\\|", -1)) {
                int split = entry.indexOf('=');
                if (split < 1 || split > 4 || entry.length() != split + 37) return;
                int slot = Integer.parseInt(entry.substring(0, split));
                UUID id = UUID.fromString(entry.substring(split + 1));
                if (slot < 1 || slot > MAXIMUM || !occupied.add(slot) || decoded.put(id, slot) != null) return;
            }
        } catch (IllegalArgumentException malformed) {
            return;
        }
        slots.putAll(decoded);
    }
}
