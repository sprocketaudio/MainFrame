package net.sprocketgames.mainframe.hardware;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** World-wide production counters. Call from the logical server thread. */
public final class ProductionTracking {
    public enum Metric { CONTROL_CHANGES, MANUFACTURED_ITEMS, SYNTHESISED_ITEMS, AUTOMATIC_EXPORT_ITEMS }

    private ProductionTracking() {}

    /** Null item or UUID filters match all values in that column. */
    public static long count(ServerLevel world, Metric metric, UUID operator, UUID owner, String item) {
        return state(world).production.count(Objects.requireNonNull(metric), operator, owner, item);
    }

    public static boolean hasSynthesised(ServerLevel world, UUID player, String outputItem) {
        return count(world, Metric.SYNTHESISED_ITEMS, Objects.requireNonNull(player), null,
                Objects.requireNonNull(outputItem)) > 0;
    }

    private static MaterialWorldState state(ServerLevel world) {
        if (!world.getServer().isSameThread()) throw new IllegalStateException("Production tracking requires the server thread");
        return MaterialWorldState.at(world);
    }

    /** Called by a machine after a successful commit. */
    public static void record(ServerLevel world, Metric metric, UUID operator, UUID owner, String item, int quantity) {
        var state = state(world);
        if (!state.writable() || quantity <= 0) return;
        state.production.add(metric, operator, owner, item, quantity);
        if (metric == Metric.SYNTHESISED_ITEMS && operator != null) {
            var player = world.getServer().getPlayerList().getPlayer(operator);
            if (player != null) SynthesisTrigger.fire(player, outputItem -> outputItem.equals(item));
        }
    }

    /** Called only after the target accepts a control command. */
    public static void control(ServerLevel world, UUID device, String channel, String signal, boolean changed,
                               boolean manual, UUID operator, UUID owner) {
        var state = state(world);
        if (state.writable()) state.production.control(device, channel, signal, changed, manual, operator, owner);
    }

    public static void deliverPending(ServerPlayer player) {
        var outputs = state((ServerLevel) player.level()).production.synthesised(player.getUUID());
        if (!outputs.isEmpty()) SynthesisTrigger.fire(player, outputs::contains);
    }
}
