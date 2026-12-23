package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import java.util.UUID;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

record CancelCableDraft(InteractionHand hand,UUID token) implements CustomPacketPayload {
    private static final Type<CancelCableDraft> TYPE = WireRegistration.type("cancel_cable_draft");
    private static final StreamCodec<RegistryFriendlyByteBuf,CancelCableDraft> CODEC =
            StreamCodec.of((buf,p) -> {buf.writeEnum(p.hand);buf.writeUUID(p.token);},
                    buf -> new CancelCableDraft(buf.readEnum(InteractionHand.class),buf.readUUID()));

    @Override public Type<CancelCableDraft> type() { return TYPE; }

    static void install(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("2").playToServer(TYPE,CODEC,(packet,ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer player) || player.isSpectator())return;
            // Crosshair movement while the packet is in flight cannot invalidate a cancel.
            var active=CableDraft.active(player,player.getItemInHand(packet.hand));
            if(active!=null && active.token().equals(packet.token))Wiring.cancelDraft(player,packet.hand);
        }));
    }
}
