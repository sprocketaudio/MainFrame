package net.sprocketgames.mainframe.core;

import java.util.Objects;

/** A sensor, a threshold with a release band, and a supervised digital output. */
public final class StarterRule {
    public enum Input { PLAYER_NEARBY, REDSTONE_INPUT, ITEM_COUNT, AE2_MONITOR_ITEMS, ITEM_FLOW, FLUID_FLOW, ENERGY_FLOW,
        CREATE_RPM, MEKANISM_CHEMICAL, MEKANISM_JOULES, MEKANISM_CHEMICAL_FLOW,
        CPU_TEMPERATURE, CPU_WORK, CPU_FREE_RULES, CPU_SUPPLY, CPU_BACKUP_DRAW, CPU_FREE_STORAGE, CPU_FREE_ADDRESSES,
        STORED_FE, STORED_FLUID, FE_CAPACITY, FE_PERCENT, FLUID_CAPACITY, FLUID_PERCENT, CHEMICAL_CAPACITY, CHEMICAL_PERCENT,
        COOLANT_VOLUME, COOLANT_CAPACITY, COOLANT_FILL, COOLANT_TEMPERATURE, COOLANT_CIRCULATION, COOLANT_HEAT,
        CPU_UTILISATION, RAM_USED, RAM_CAPACITY, GPU_WORK, GPU_CAPACITY, GPU_UTILISATION, VRAM_USED, VRAM_CAPACITY,
        GPU_TEMPERATURE, GPU_THROTTLING, STORAGE_USED, STORAGE_CAPACITY, MINING_WORK, MINING_STORAGE,
        MANUFACTURING_WORKING, MANUFACTURING_INPUT, MANUFACTURING_OUTPUT;
        public boolean systemOnly(){return ordinal()>=CPU_UTILISATION.ordinal();}
        public boolean percentage() { return this==CPU_UTILISATION || this==GPU_UTILISATION || this==GPU_THROTTLING || this == COOLANT_FILL || this == FE_PERCENT || this == FLUID_PERCENT || this == CHEMICAL_PERCENT; }
        public boolean selectable() { return this == ITEM_COUNT || this == STORED_FLUID || this == FLUID_CAPACITY || this == FLUID_PERCENT
                || this == MEKANISM_CHEMICAL || this == CHEMICAL_CAPACITY || this == CHEMICAL_PERCENT; }
        public boolean fluid() { return this==STORED_FLUID || this==FLUID_CAPACITY || this==FLUID_PERCENT; }
        public boolean chemical() { return this==MEKANISM_CHEMICAL || this==CHEMICAL_CAPACITY || this==CHEMICAL_PERCENT; }
        public String format(long value) { return percentage() ? java.math.BigDecimal.valueOf(value,2).stripTrailingZeros().toPlainString()+"%" : Long.toString(value); }
    }
    public enum Comparison { AT_LEAST, AT_MOST }
    public enum Result { ON, OFF, UNAVAILABLE }

    public record Settings(Input input, Comparison comparison, int threshold, int hysteresis) {
        public Settings {
            Objects.requireNonNull(input);
            Objects.requireNonNull(comparison);
            if (threshold < 0 || hysteresis < 0) {
                throw new IllegalArgumentException("Threshold and hysteresis must be nonnegative");
            }
        }
    }

    public record Reading(long value, long sampledAt, boolean available, long stored, long capacity, long interval) {
        public Reading(long value,long sampledAt,boolean available) { this(value,sampledAt,available,0,0,0); }
        public static Reading storage(Input input,long stored,long capacity,long now) {
            if (stored < 0) return missing();
            if (input.percentage()) {
                if (capacity <= 0 || stored > capacity) return missing();
                long percent = java.math.BigDecimal.valueOf(stored).multiply(java.math.BigDecimal.valueOf(10000))
                        .divide(java.math.BigDecimal.valueOf(capacity),0,java.math.RoundingMode.HALF_UP).longValueExact();
                return new Reading(percent,now,true,stored,capacity,0);
            }
            if (input == Input.FE_CAPACITY || input == Input.FLUID_CAPACITY || input == Input.CHEMICAL_CAPACITY)
                return capacity > 0 ? of(capacity,now) : missing();
            return of(stored,now);
        }
        public static Reading missing() {
            return new Reading(0, 0, false);
        }

        public static Reading of(long value, long tick) {
            return new Reading(value, tick, true);
        }
    }

    private StarterRule() {}

    public static Result evaluate(Settings settings, Reading reading, long now, int maxAge, boolean previouslyOn) {
        if (!reading.available || reading.sampledAt < 0 || now < reading.sampledAt
                || now - reading.sampledAt > maxAge) {
            return Result.UNAVAILABLE;
        }
        long threshold = settings.threshold;
        boolean active = switch (settings.comparison) {
            case AT_LEAST -> previouslyOn && settings.hysteresis > 0
                    ? reading.value > threshold - settings.hysteresis : reading.value >= threshold;
            case AT_MOST -> previouslyOn && settings.hysteresis > 0
                    ? reading.value < threshold + settings.hysteresis : reading.value <= threshold;
        };
        return active ? Result.ON : Result.OFF;
    }
}
