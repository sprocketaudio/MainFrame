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

    private NumberText() {}
}
