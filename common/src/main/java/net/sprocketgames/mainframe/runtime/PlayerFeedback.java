package net.sprocketgames.mainframe.runtime;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.server.level.ServerPlayer;

/** Use the action bar for brief feedback. Keep instructions and inspection reports in chat. */
public final class PlayerFeedback {
    private PlayerFeedback() {}

    public static void accessDenied(ServerPlayer player) {
        actionBar(player,"gui.mainframe.console.access_denied");
    }

    public static void actionBar(ServerPlayer player, String key, Object... args) {
        player.connection.send(new ClientboundSetActionBarTextPacket(Component.translatable(key, args)));
    }
}
