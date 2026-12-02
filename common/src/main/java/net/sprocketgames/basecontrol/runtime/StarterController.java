package net.sprocketgames.basecontrol.runtime;

import java.util.List;
import java.util.UUID;
import net.sprocketgames.basecontrol.core.StarterRule;

public final class StarterController {
    public UUID sensor;
    public UUID actuator;
    public StarterRule.Settings settings = new StarterRule.Settings(StarterRule.Input.PLAYER_NEARBY,
            StarterRule.Comparison.AT_LEAST, 1, 0);
    public boolean enabled;
    public int reading = -1;
    public int status;

    public void fault(int code) {
        reading = -1;
        status = code;
    }

    public StarterRule.Result evaluate(StarterRule.Reading sample, long now) {
        if (!enabled) {
            fault(0);
            return StarterRule.Result.OFF;
        }
        var result = StarterRule.evaluate(settings, sample, now, 20, status == 1);
        reading = result == StarterRule.Result.UNAVAILABLE ? -1 : Math.clamp(sample.value(),Integer.MIN_VALUE,Integer.MAX_VALUE);
        status = switch (result) {
            case ON -> 1;
            case OFF -> 2;
            case UNAVAILABLE -> 3;
        };
        return result;
    }

    public boolean edit(int button, List<UUID> sensors, List<UUID> actuators, boolean hasInventory) {
        return edit(button,sensors,actuators,hasInventory,false);
    }

    public boolean edit(int button, List<UUID> sensors, List<UUID> actuators, boolean hasInventory, boolean hasAeMonitor) {
        var supported=java.util.EnumSet.of(StarterRule.Input.PLAYER_NEARBY,StarterRule.Input.REDSTONE_INPUT);
        if (hasInventory) supported.add(StarterRule.Input.ITEM_COUNT);
        if (hasAeMonitor) supported.add(StarterRule.Input.AE2_MONITOR_ITEMS);
        return edit(button,sensors,actuators,supported);
    }
    public boolean edit(int button,List<UUID> sensors,List<UUID> actuators,java.util.Set<StarterRule.Input> supported) {
        var input = settings.input();
        var comparison = settings.comparison();
        int threshold = settings.threshold();
        int band = settings.hysteresis();
        switch (button) {
            case 0 -> sensor = next(sensors, sensor);
            case 1 -> actuator = next(actuators, actuator);
            case 2 -> {
                if (supported.stream().allMatch(StarterRule.Input::percentage)) return false;
                var inputs = StarterRule.Input.values();
                do {
                    input = inputs[(input.ordinal()+1) % inputs.length];
                } while (!supported.contains(input) || input.percentage());
            }
            case 3 -> comparison = comparison == StarterRule.Comparison.AT_LEAST
                    ? StarterRule.Comparison.AT_MOST : StarterRule.Comparison.AT_LEAST;
            case 4 -> threshold = Math.max(0, threshold - 1);
            case 5 -> threshold = Math.min(32767, threshold + 1);
            case 6 -> {
                if (!enabled && (sensor == null || actuator == null || !supported.contains(input) || !sensors.contains(sensor)
                        || !actuators.contains(actuator))) return false;
                enabled = !enabled;
                fault(enabled ? 3 : 0);
                return true;
            }
            case 7 -> band = Math.max(0, band - 1);
            case 8 -> band = Math.min(32767, band + 1);
            default -> { return false; }
        }
        settings = new StarterRule.Settings(input, comparison, threshold, band);
        enabled = false;
        fault(0);
        return true;
    }

    private static UUID next(List<UUID> ids, UUID id) {
        if (ids.isEmpty()) return null;
        int index = id == null ? -1 : ids.indexOf(id);
        return ids.get((index + 1) % ids.size());
    }
}
