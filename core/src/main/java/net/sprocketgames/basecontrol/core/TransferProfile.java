package net.sprocketgames.basecontrol.core;

import java.util.Set;
import java.util.Objects;

/** The complete gate command for one known condition. */
public record TransferProfile(boolean open, Mode mode, Set<String> items) {
    public enum Mode { ANY, ALLOW, BLOCK }
    public static final TransferProfile OPEN = new TransferProfile(true, Mode.ANY, Set.of());
    public static final TransferProfile CLOSED = new TransferProfile(false, Mode.ANY, Set.of());
    public static final int MAX_ITEMS = 32;

    public TransferProfile {
        Objects.requireNonNull(mode);
        items = Set.copyOf(items);
        if (items.size() > MAX_ITEMS || items.stream().anyMatch(id -> !validId(id)))
            throw new IllegalArgumentException("Invalid item list");
    }
    public static boolean validId(String id) {
        return id != null && id.length() <= 128 && id.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+");
    }
    public boolean permits(String item) {
        return mode == Mode.ANY || (mode == Mode.ALLOW) == items.contains(item);
    }
}
