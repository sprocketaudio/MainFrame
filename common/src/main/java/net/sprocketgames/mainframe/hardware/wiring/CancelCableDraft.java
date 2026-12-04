package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

record CancelCableDraft(InteractionHand hand) implements CustomPacketPayload {
    private static final Type<CancelCableDraft> TYPE = WireRegistration.type("cancel_cable_draft");
    private static final StreamCodec<RegistryFriendlyByteBuf,CancelCableDraft> CODEC =
            StreamCodec.of((buf,p) -> buf.writeEnum(p.hand), buf -> new CancelCableDraft(buf.readEnum(InteractionHand.class)));

    @Override public Type<CancelCableDraft> type() { return TYPE; }

    static void install(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("2").playToServer(TYPE,CODEC,(packet,ctx) -> {
            if (ctx.player() instanceof ServerPlayer player && !player.isSpectator()
                    && CableDraft.read(player.getItemInHand(packet.hand),player.level()) != null
                    && player.pick(player.blockInteractionRange(),1,false).getType() == HitResult.Type.MISS) {
                Wiring.cancelDraft(player,packet.hand);
            }
        }));
    }
}
