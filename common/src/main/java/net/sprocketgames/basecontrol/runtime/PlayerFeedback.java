package net.sprocketgames.basecontrol.runtime;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.server.level.ServerPlayer;

/** Use the action bar for brief feedback. Keep instructions and inspection reports in chat. */
public final class PlayerFeedback {
    private PlayerFeedback() {}

    public static void actionBar(ServerPlayer player, String key, Object... args) {
        player.connection.send(new ClientboundSetActionBarTextPacket(Component.translatable(key, args)));
    }
}
