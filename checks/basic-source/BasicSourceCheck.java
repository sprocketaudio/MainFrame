package net.sprocketgames.mainframe.runtime;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.sprocketgames.mainframe.core.StarterRule;

public final class BasicSourceCheck {
    public static void main(String[] args) {
        var rule = new StarterController();
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var third = UUID.randomUUID();
        var blocked = StarterRule.Input.MANUFACTURING_BLOCKED;
        rule.sensor = first;
        rule.settings = new StarterRule.Settings(blocked, StarterRule.Comparison.AT_LEAST, 3, 1);
        rule.enabled = true;
        if (!rule.selectSource(second, List.of(second), Set.of(blocked, StarterRule.Input.MANUFACTURING_FULL))
                || rule.settings.input() != blocked || rule.enabled || rule.reading != -1)
            throw new AssertionError("Compatible reading must survive a source change");
        if (!rule.selectSource(third, List.of(third), Set.of(StarterRule.Input.REDSTONE_INPUT))
                || rule.settings.input() != StarterRule.Input.REDSTONE_INPUT
                || rule.settings.threshold() != 3 || rule.settings.hysteresis() != 1)
            throw new AssertionError("Incompatible reading must be replaced");
        if (rule.selectSource(first, List.of(first), Set.of(StarterRule.Input.FE_PERCENT))
                || !rule.sensor.equals(third))
            throw new AssertionError("Source without a selectable reading must be rejected");
    }
}
