package net.sprocketgames.mainframe.core;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;

/** Distributes a cached assembly across a 40-tick sweep. */
public final class SnowSweep {
    public static final int INTERVAL = 40;
    public static final double MELT_TEMPERATURE = 35;

    private SnowSweep() {}

    public static List<Pos> ordered(Collection<Pos> positions) {
        return positions.stream().sorted(Comparator.comparingInt(Pos::x)
                .thenComparingInt(Pos::z).thenComparingInt(Pos::y)).toList();
    }

    public static int phase(long tick, int offset) {
        return Math.floorMod(tick + offset, INTERVAL);
    }

    public static void visit(List<Pos> positions, int phase, Predicate<Pos> visit) {
        int size = positions.size();
        int start = (int) ((long) size * phase / INTERVAL);
        int end = (int) ((long) size * (phase + 1) / INTERVAL);
        for (int i = start; i < end; i++) {
            if (!visit.test(positions.get(i))) break;
        }
    }
}
