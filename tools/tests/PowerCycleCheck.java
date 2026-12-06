package net.sprocketgames.mainframe.hardware.power;

import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import net.sprocketgames.mainframe.hardware.power.PowerSystem.StopReason;

public final class PowerCycleCheck {
    private static final class Cycle {
        final Object formation = new Object();
        Object installed = formation;
        boolean removed;
        boolean supplyCurrent = true;
        int stored;
        int consumed;
        int draws;

        boolean valid() {
            return supplyCurrent && PowerAdmission.sameFormation(formation, installed, removed);
        }

        int draw(int wanted) {
            draws++;
            int delivered = Math.min(stored, wanted);
            stored -= delivered;
            consumed += delivered;
            return delivered;
        }

        StopReason admit(boolean retrying, IntSupplier available, IntUnaryOperator draw) {
            return PowerAdmission.idle(this::valid, false, 16, 4, retrying, 16, 16, available, draw);
        }

        StopReason admit(boolean retrying) {
            return admit(retrying, () -> stored, this::draw);
        }
    }

    public static void main(String[] args) {
        var depleted = new Cycle();
        depleted.stored = 4;
        expect(depleted.admit(false) == StopReason.NONE && depleted.stored == 0, "last FE funds one idle tick");
        expect(depleted.admit(false) == StopReason.STORAGE, "no battery or FE");
        depleted.stored = 8;
        expect(depleted.admit(true) == StopReason.BROWNOUT && depleted.stored == 8, "no FE spent during retry delay");
        expect(depleted.admit(false) == StopReason.NONE && depleted.stored == 4, "automatic power recovery");
        expect(depleted.admit(false, () -> 4, units -> 0) == StopReason.STORAGE, "preflight alone cannot admit idle");

        var beforeIdle = new Cycle();
        beforeIdle.installed = null;
        expect(beforeIdle.admit(false, () -> { throw new AssertionError("invalid cycle queried supply"); },
                beforeIdle::draw) == StopReason.DELIVERY, "invalidation immediately before idle");
        var blockUpdate = new Cycle();
        expect(blockUpdate.admit(false, () -> { blockUpdate.installed = null; return 8; },
                blockUpdate::draw) == StopReason.DELIVERY && blockUpdate.draws == 0, "invalidation during supply check");

        var interrupted = new Cycle();
        interrupted.stored = 8;
        expect(interrupted.admit(false, () -> interrupted.stored, wanted -> {
            int delivered = interrupted.draw(2);
            interrupted.removed = true;
            interrupted.installed = null;
            return PowerAdmission.usableDelivery(interrupted::valid, delivered);
        }) == StopReason.DELIVERY, "removal during idle draw");
        expect(interrupted.stored == 6 && interrupted.consumed == 2, "paid FE remains accounted for");
        expect(interrupted.admit(false) == StopReason.DELIVERY && interrupted.draws == 1, "retired cycle draws no more FE");

        var old = new Cycle();
        old.installed = new Object();
        expect(old.admit(false) == StopReason.DELIVERY, "replacement geometry invalidates the old snapshot");
        var rebuilt = new Cycle();
        rebuilt.stored = 8;
        expect(rebuilt.admit(false) == StopReason.NONE, "rebuilt formation can operate");
        rebuilt.supplyCurrent = false;
        expect(PowerAdmission.usableDelivery(rebuilt::valid, 2) == 0, "invalid cabinet cannot fund new work");
        System.out.println("Power cycle admission checks passed");
    }

    private static void expect(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
