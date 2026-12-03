package net.sprocketgames.mainframe.core;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Logical capacities at the nominal 20 simulation ticks per second. */
public final class ComputingResources {
    public static final int MB_PER_GB = 1024;
    public static final int OS_MB = 128;
    public static final int LOGGER_MB = 16;
    public static final int SENSOR_MB = 4;
    public static final int GRAPHICS_MEMORY_MB = 256;
    public static final int RECORD_MB = 1;
    // A CPU step executes 50,000 simulated instructions. A GPU step executes 50 million operations.
    public static final int CPU_INSTRUCTIONS_PER_STEP = 50_000;
    public static final int GPU_OPERATIONS_PER_STEP = 50_000_000;
    public static int automationMb(int nodes) { return 16 + 4 * nodes; }
    public static int dashboardMb(int widgets) { return 32 + 8 * widgets; }
    public static int queryMb(int bins) { return 32 + Math.ceilDiv(Math.clamp(bins, 1, 192), 8); }
    public static String memory(long mb) {
        return mb < MB_PER_GB ? mb + " MB" : scaled(mb, MB_PER_GB) + " GB";
    }
    public static String gpu(int stepsPerTick) {
        long gflops = (long)stepsPerTick * GPU_OPERATIONS_PER_STEP * 20 / 1_000_000_000;
        return gflops < 1000 ? gflops + " GFLOPS" : scaled(gflops, 1000) + " TFLOPS";
    }
    private static String scaled(long value, int divisor) {
        return BigDecimal.valueOf(value).divide(BigDecimal.valueOf(divisor), 2, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
    }
    private ComputingResources() {}
}
