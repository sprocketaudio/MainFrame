package net.sprocketgames.mainframe.hardware;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.core.HardwareSurvey.Status;

/** Short fault descriptions used beside a separate location control. */
public final class HardwareDiagnosis {
    private HardwareDiagnosis() {}
    public enum Severity {
        NORMAL(0),WARNING(0xffffc774),ERROR(0xffff9990);
        private final int colour;
        Severity(int colour){this.colour=colour;}
        public int colour(){return colour;}
        public int colourOr(int normal){return this==NORMAL?normal:colour;}
        public Severity highest(Severity other){return ordinal()>=other.ordinal()?this:other;}
    }
    public static Severity severity(Status reason){
        return reason.operationalLimitation()?Severity.WARNING:Severity.ERROR;
    }
    public static Severity thermal(boolean stopped,boolean throttled){
        return stopped?Severity.ERROR:throttled?Severity.WARNING:Severity.NORMAL;
    }

    public static net.minecraft.network.chat.MutableComponent jade(Status reason) {
        if(reason==Status.INSPECTING || reason==Status.FORMED)
            return Component.translatable("mainframe.readout.pending");
        return Component.translatable("mainframe.jade.fault."+reason.name().toLowerCase(Locale.ROOT));
    }

    public static Component text(Status reason) {
        String prefix = switch (reason) {
            case GRAPHICS_SHAPE, DRIVE_SHAPE, ARRAY_SHAPE, EXPANSION_CONNECTION, NETWORK_CONTROLLER_LIMIT,
                    DRIVE_UNAVAILABLE, RAM_CAPACITY, ANTENNA_LIMIT, JOINED_TERMINALS,
                    POWER_BANK_LIMIT, SHARED_POWER_ASSEMBLY, GRAPHICS_OUTPUT_INSIDE, GRAPHICS_CONTROLLER_MISSING,
                    POWER_CONTACT, SAFETY_LIMIT, MISSING_BLOCK, DESK_TERMINAL_IN_CUBE, INTERNAL_TERMINAL,
                    BOARD_SUPPORT, SHARED_CPU_BOARD, STRAY_CPU_BLOCK, STRAY_CPU_CONNECTOR, FIN_BLOCKED,
                    POWER_GAP, POWER_EXTRA_CONNECTOR, POWER_INPUT_INTERIOR, POWER_STANDARD_BATTERY_REQUIRED,
                    POWER_ADVANCED_BATTERY_REQUIRED, POWER_INPUT_MISSING, GRAPHICS_GAP, GRAPHICS_MEMORY_CONTACT,
                    GRAPHICS_ELECTRONICS, GRAPHICS_CONTROLLER_INSIDE, NETWORK_CONNECTOR, DRIVE_CONNECTOR,
                    COMMUNICATIONS_CONNECTOR -> "mainframe.inspect.fault.";
            default -> "mainframe.hardware.";
        };
        return Component.translatable(prefix + reason.name().toLowerCase(Locale.ROOT));
    }
}
