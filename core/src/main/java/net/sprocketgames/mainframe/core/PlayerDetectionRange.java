package net.sprocketgames.mainframe.core;

import java.util.List;
import java.util.stream.IntStream;

/** The configured extension of the sensor block's existing detection box. */
public final class PlayerDetectionRange {
    public static final String SAVE_KEY = "detectionRange";
    public static final int MIN = 1;
    public static final int MAX = 32;
    public static final int DEFAULT = 6;
    public static final List<Integer> OPTIONS = IntStream.rangeClosed(MIN,MAX).boxed().toList();
    private int blocks = DEFAULT;

    public int blocks() { return blocks; }
    public static boolean valid(int blocks) { return blocks >= MIN && blocks <= MAX; }
    public boolean set(int blocks) {
        if (!valid(blocks)) return false;
        this.blocks = blocks;
        return true;
    }
    public void restore(int saved) { blocks = valid(saved) ? saved : DEFAULT; }
}
