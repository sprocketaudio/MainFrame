package net.sprocketgames.mainframe.core;

import java.math.BigDecimal;
import java.util.Objects;

/** Plain decimal text for player-facing numbers. */
public final class NumberText {
    public static String plain(BigDecimal value) {
        return Objects.requireNonNull(value).toPlainString();
    }

    public static String compact(BigDecimal value) {
        return plain(Objects.requireNonNull(value).stripTrailingZeros());
    }

    /** Apply count agreement to a reading without changing a chart axis or unit selector. */
    public static String unit(String units,double value) {
        if(Math.abs(value)!=1)return units;
        return switch(units){
            case "jobs" -> "job";
            case "items" -> "item";
            case "items/min" -> "item/min";
            case "items/20t" -> "item/20t";
            case "players" -> "player";
            case "cells" -> "cell";
            case "addresses" -> "address";
            default -> units;
        };
    }

    private NumberText() {}
}
