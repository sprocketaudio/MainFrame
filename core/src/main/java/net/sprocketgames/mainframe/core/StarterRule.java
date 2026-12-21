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
        MANUFACTURING_WORKING, MANUFACTURING_INPUT, MANUFACTURING_OUTPUT, THERMAL_GENERATION, COMBUSTION_HEAT,
        CHAMBER_TEMPERATURE, CHAMBER_INLET, CHAMBER_OUTLET, COMBUSTION_FIRED, FUEL_AVAILABLE, FUEL_REMAINING,
        THERMAL_ENABLED, STEAM_PROGRESS,
        FEED_WATER, FEED_ROOM, STEAM_PRODUCTION, FEED_ACTIVE,
        THERMAL_HOT, THERMAL_COLD, THERMAL_DELTA, THERMAL_EFFICIENCY, THERMAL_EXTRACTED, THERMAL_REJECTED,
        THERMAL_DELIVERY, ACTIVE_CELLS, ARRAY_STORAGE,
        BANK_TEMPERATURE, BANK_RECEIVED, BANK_RETURNED, BANK_REJECTION,
        COOLANT_STEAM,
        CPU_THROTTLING,
        MANUFACTURING_CONFIGURED, MANUFACTURING_ENABLED, MANUFACTURING_RATE, MANUFACTURING_MISSING,
        MANUFACTURING_FULL, MANUFACTURING_LIMITED, MANUFACTURING_PAUSED, MANUFACTURING_BLOCKED,
        CONDENSATION_PROGRESS, PHASE_TRANSITION,
        CELL_GENERATION, CELL_HOT, CELL_COLD, CELL_DELTA, CELL_EFFICIENCY, CELL_EXTRACTED, CELL_REJECTED,
        PORT_TEMPERATURE, PORT_CIRCULATION,
        UNREAD_NOTIFICATIONS, UNREAD_INFORMATION, UNREAD_WARNINGS, UNREAD_CRITICAL_ALERTS,
        ACTIVE_WARNINGS, ACTIVE_CRITICAL_FAULTS, SUPPLY_ITEM_COUNT;

        public boolean notification(){return ordinal()>=UNREAD_NOTIFICATIONS.ordinal() && ordinal()<=ACTIVE_CRITICAL_FAULTS.ordinal();}

        /** Only these readings have an unambiguous automatic transition. Custom limits belong to graphs. */
        public FaultTracker.Issue automaticFault(){
            return switch(this){
                case FUEL_AVAILABLE -> FaultTracker.Issue.FUEL;
                case CONDENSATION_PROGRESS -> FaultTracker.Issue.CONDENSING;
                case COOLANT_CIRCULATION -> FaultTracker.Issue.CIRCULATION;
                case COOLANT_VOLUME,COOLANT_FILL -> FaultTracker.Issue.EMPTY;
                default -> null;
            };
        }
        public boolean binary(){
            return switch(this){
                case FUEL_AVAILABLE, THERMAL_ENABLED, FEED_ACTIVE, COOLANT_STEAM, PHASE_TRANSITION,
                        MANUFACTURING_ENABLED, MANUFACTURING_MISSING, MANUFACTURING_FULL,
                        MANUFACTURING_LIMITED, MANUFACTURING_BLOCKED -> true;
                default -> false;
            };
        }
        public boolean production(){
            return this==SUPPLY_ITEM_COUNT || this==MANUFACTURING_WORKING || this==MANUFACTURING_INPUT || this==MANUFACTURING_OUTPUT
                    || ordinal()>=MANUFACTURING_CONFIGURED.ordinal() && ordinal()<=MANUFACTURING_BLOCKED.ordinal();
        }
        public String productionUnit(){
            return switch(this){
                case MANUFACTURING_WORKING, MANUFACTURING_CONFIGURED, MANUFACTURING_PAUSED -> "jobs";
                case MANUFACTURING_INPUT, MANUFACTURING_OUTPUT, SUPPLY_ITEM_COUNT -> "items";
                case MANUFACTURING_RATE -> "items/min";
                default -> production()?"":null;
            };
        }

        public String thermalUnit(){
            return switch(this){
                case CHAMBER_TEMPERATURE, CHAMBER_INLET, CHAMBER_OUTLET, THERMAL_HOT, THERMAL_COLD, THERMAL_DELTA, CELL_HOT, CELL_COLD, CELL_DELTA, PORT_TEMPERATURE, BANK_TEMPERATURE -> "°C";
                case COMBUSTION_FIRED, THERMAL_EXTRACTED, THERMAL_REJECTED, CELL_EXTRACTED, CELL_REJECTED, BANK_RECEIVED, BANK_RETURNED, BANK_REJECTION -> "mHU/t";
                case FUEL_AVAILABLE, THERMAL_ENABLED, FEED_ACTIVE, COOLANT_STEAM, PHASE_TRANSITION -> "";
                case FUEL_REMAINING -> "s";
                case FEED_WATER, FEED_ROOM -> "mB";
                case STEAM_PRODUCTION -> "mB/t";
                case PORT_CIRCULATION -> "mB/t";
                case CELL_GENERATION, THERMAL_DELIVERY -> "FE/t";
                case ACTIVE_CELLS -> "cells";
                case ARRAY_STORAGE -> "FE";
                default -> null;
            };
        }
        public boolean systemOnly(){
            return production() || notification() || this==CPU_THROTTLING
                    || ordinal()>=CPU_TEMPERATURE.ordinal() && ordinal()<=CPU_FREE_ADDRESSES.ordinal()
                    || ordinal()>=CPU_UTILISATION.ordinal() && ordinal()<THERMAL_GENERATION.ordinal();
        }
        public boolean percentage() { return this==CELL_EFFICIENCY || this==THERMAL_EFFICIENCY || this==STEAM_PROGRESS || this==CONDENSATION_PROGRESS || this==CPU_THROTTLING || this==CPU_UTILISATION || this==GPU_UTILISATION || this==GPU_THROTTLING || this == COOLANT_FILL || this == FE_PERCENT || this == FLUID_PERCENT || this == CHEMICAL_PERCENT; }
        public boolean selectable() { return this == SUPPLY_ITEM_COUNT || this == MANUFACTURING_INPUT || this == MANUFACTURING_OUTPUT || this == ITEM_COUNT || this == STORED_FLUID || this == FLUID_CAPACITY || this == FLUID_PERCENT
                || this == MEKANISM_CHEMICAL || this == CHEMICAL_CAPACITY || this == CHEMICAL_PERCENT; }
        public boolean fluid() { return this==STORED_FLUID || this==FLUID_CAPACITY || this==FLUID_PERCENT; }
        public boolean chemical() { return this==MEKANISM_CHEMICAL || this==CHEMICAL_CAPACITY || this==CHEMICAL_PERCENT; }
        // Circuit samples carry tenths. Settings and histories written before format 6 use whole degrees.
        public boolean circuitTemperature(){
            return switch(this){
                case COOLANT_TEMPERATURE, CHAMBER_INLET, CHAMBER_OUTLET, THERMAL_HOT, THERMAL_COLD, THERMAL_DELTA, CELL_HOT, CELL_COLD, CELL_DELTA, PORT_TEMPERATURE -> true;
                default -> false;
            };
        }
        public long sampleUnits(long setting){
            if(!circuitTemperature())return setting;
            if(setting>Long.MAX_VALUE/10)return Long.MAX_VALUE;
            if(setting<Long.MIN_VALUE/10)return Long.MIN_VALUE;
            return setting*10;
        }
        public int sampleDivisor(){return percentage()?100:circuitTemperature()?10:1;}
        public String format(long value) {
            return circuitTemperature()?NumberText.compact(java.math.BigDecimal.valueOf(value,1)):formatSetting(value);
        }
        public String formatSetting(long value) {
            return percentage()?NumberText.compact(java.math.BigDecimal.valueOf(value,2))+"%":Long.toString(value);
        }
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

    static boolean matches(Input input,long value,Comparison comparison,long threshold,long band,boolean previouslyOn){
        boolean held=previouslyOn && band>0;
        return switch(comparison){
            case AT_LEAST -> held ? threshold<Long.MIN_VALUE+band || value>input.sampleUnits(threshold-band)
                    : value>=input.sampleUnits(threshold);
            case AT_MOST -> held ? threshold>Long.MAX_VALUE-band || value<input.sampleUnits(threshold+band)
                    : value<=input.sampleUnits(threshold);
        };
    }

    private StarterRule() {}

    public static Result evaluate(Settings settings, Reading reading, long now, int maxAge, boolean previouslyOn) {
        if (!reading.available || reading.sampledAt < 0 || now < reading.sampledAt
                || now - reading.sampledAt > maxAge) {
            return Result.UNAVAILABLE;
        }
        boolean active=matches(settings.input,reading.value,settings.comparison,settings.threshold,settings.hysteresis,previouslyOn);
        return active ? Result.ON : Result.OFF;
    }
}
