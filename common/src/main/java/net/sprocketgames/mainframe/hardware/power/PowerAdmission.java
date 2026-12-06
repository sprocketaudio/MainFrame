package net.sprocketgames.mainframe.hardware.power;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import net.sprocketgames.mainframe.hardware.power.PowerSystem.StopReason;

/** Idle power admission can call code that invalidates the current hardware. */
final class PowerAdmission {
    private PowerAdmission() {}

    static boolean sameFormation(Object expected, Object current, boolean retiredOrRemoved) {
        return !retiredOrRemoved && expected != null && expected == current;
    }

    static int usableDelivery(BooleanSupplier valid, int delivered) {
        return valid.getAsBoolean() ? delivered : 0;
    }

    static StopReason idle(BooleanSupplier valid, boolean thermalTrip, int deliveryLimit, int demand,
                           boolean retrying, int memory, int requiredMemory,
                           IntSupplier available, IntUnaryOperator draw) {
        if(!valid.getAsBoolean())return StopReason.DELIVERY;
        if(thermalTrip)return StopReason.THERMAL;
        if(demand>deliveryLimit)return StopReason.DELIVERY;
        if(retrying)return StopReason.BROWNOUT;
        int stored=available.getAsInt();
        if(!valid.getAsBoolean())return StopReason.DELIVERY;
        if(stored<demand)return StopReason.STORAGE;
        if(memory<requiredMemory)return StopReason.MEMORY;
        int delivered=draw.applyAsInt(demand);
        if(!valid.getAsBoolean())return StopReason.DELIVERY;
        return delivered==demand?StopReason.NONE:StopReason.STORAGE;
    }
}
