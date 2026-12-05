package net.sprocketgames.mainframe.manufacturing;

import java.util.Locale;
import net.minecraft.network.chat.Component;

/** Display text for the production states carried by desktop and inspection snapshots. */
public final class ProductionText {
    private ProductionText() {}

    public static String state(String state) {
        String key = "mainframe.work." + state.toLowerCase(Locale.ROOT).replace(' ', '_');
        return Component.translatableWithFallback(key, state).getString();
    }

    public static String miningState(String state, String memory) {
        if (state.endsWith(" of free VRAM on one card"))
            return Component.translatable("mainframe.work.free_vram", memory).getString();
        if (state.endsWith(" VRAM on one card"))
            return Component.translatable("mainframe.work.card_vram", memory).getString();
        return state(state);
    }

    public static Component host(String host) {
        return switch (host) {
            case "Basic Computer" -> Component.translatable("block.mainframe.basic_computer");
            case "Disconnected" -> Component.translatable("mainframe.work.disconnected");
            default -> Component.literal(host);
        };
    }

    public static Component inspection(String host, int jobs, int working) {
        Component computer = host(host);
        if (host.equals("Disconnected")) return computer;
        Component activity = working > 0 ? Component.translatable("mainframe.jade.active_jobs", working)
                : Component.translatable(jobs == 0 ? "mainframe.work.no_recipes" : "mainframe.work.idle");
        return computer.copy().append(" · ").append(activity);
    }
}
