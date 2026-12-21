package net.sprocketgames.mainframe.runtime;

import dev.ftb.mods.ftbchunks.config.FTBChunksWorldConfig;
import net.minecraft.server.level.ServerPlayer;

final class ClaimSettings {
    private ClaimSettings() {}

    static boolean disabled() {
        return FTBChunksWorldConfig.DISABLE_PROTECTION.get();
    }

    static boolean requiresClaim(ServerPlayer player) {
        return FTBChunksWorldConfig.noWilderness(player);
    }
}
