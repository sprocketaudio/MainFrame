package net.sprocketgames.mainframe.hardware.wiring;

import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;

/** A local view of the inventory-synchronised draft. Only a Use action can cancel it. */
@EventBusSubscriber(modid="mainframe", value=Dist.CLIENT)
final class CablePreview {
    record View(CableKind kind, WireMap.Port start, WireMap.Port destination, CableGeometry.Plan plan) {}
    private record Aim(CableKind kind, CableDraft draft, WireMap.Port destination, CableGeometry.Pin surface) {}
    private static ClientLevel world;
    private static View view;
    private static Aim previous;
    private static CableGeometry.Plan localPlan;
    private static java.util.UUID surveyOwner;
    private static long nextGeometryCheck;
    private static long feedbackUntil;
    private static long refreshHint;
    private static boolean hadDraft;
    private static boolean handledHeldUse;
    private static boolean wiringHeldUse;
    private static Component lastHint;

    static View current() { return view; }

    @SubscribeEvent static void use(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (!event.isUseItem() || mc.player == null || mc.level == null || mc.screen != null) return;
        if (wiringHeldUse) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        if (!mc.player.isSpectator() && mc.options.keyShift.isDown()
                && mc.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && mc.level.hasChunkAt(hit.getBlockPos())) {
            var state=mc.level.getBlockState(hit.getBlockPos());
            if(Wiring.reverseTarget(state,hit)){
                // Let the first block interaction reach the server, then suppress held-Use repeats.
                if(event.getHand()==InteractionHand.MAIN_HAND)wiringHeldUse=mc.options.keyUse.isDown();
                return;
            }
            var port=Wiring.exposedTarget(state,hit);
            int socket=port==null ? WirePicture.occupiedRearSocket() : port.index();
            if(socket>=0){
                if(event.getHand()==InteractionHand.MAIN_HAND){
                    mc.player.connection.send(new ServerboundCustomPayloadPacket(new DisconnectCable(hit.getBlockPos(),socket)));
                    wiringHeldUse=mc.options.keyUse.isDown();
                    feedbackUntil=mc.level.getGameTime()+30;
                }
                event.setSwingHand(false);
                event.setCanceled(true);
                return;
            }
        }
        var hand = CableDraft.hand(mc.player);
        if (hand == null) return;
        boolean airCancel = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS
                && CableDraft.read(mc.player.getItemInHand(hand),mc.level) != null;
        if (event.getHand() != (airCancel ? InteractionHand.MAIN_HAND : hand)) return;
        // Vanilla repeats Use while held. Each pin or cancellation needs a fresh press.
        if (handledHeldUse && mc.options.keyUse.isDown()) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        handledHeldUse = mc.options.keyUse.isDown();
        // Let server confirmations and actionable rejection messages finish in the action bar.
        feedbackUntil = mc.level.getGameTime() + 30;
        if (!airCancel) return;
        mc.player.connection.send(new ServerboundCustomPayloadPacket(new CancelCableDraft(hand)));
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    @SubscribeEvent static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!mc.options.keyUse.isDown()) {
            handledHeldUse=false;
            wiringHeldUse=false;
        }
        if (world != mc.level) {
            if (world != null && surveyOwner != null) CableTerrain.forget(world,surveyOwner);
            surveyOwner = null;
            CableRemotePreview.clear();
            WirePicture.levelChanged(mc.level);
            world = mc.level;
            clear();
            feedbackUntil = 0;
        }
        if (world == null || mc.player == null || mc.player.isSpectator() || mc.screen != null) {
            clear();
            return;
        }
        var hand = CableDraft.hand(mc.player);
        if (hand == null) { clear(); return; }
        var stack = mc.player.getItemInHand(hand);
        var kind = CableKind.of(stack);
        var draft = CableDraft.read(stack,world);
        long now = world.getGameTime();
        if (hadDraft && draft == null) {
            CableTerrain.forget(world,mc.player.getUUID());
            surveyOwner = null;
            feedbackUntil = now + 32;
        }
        hadDraft = draft != null;
        var hit = mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK
                && world.hasChunkAt(h.getBlockPos()) ? h : null;
        var state = hit == null ? null : world.getBlockState(hit.getBlockPos());
        var destination = state == null ? null : Wiring.targetPort(state,hit,kind.domain);
        boolean socket = state != null && (CableRoutes.endpoint(state,CableRoutes.Domain.NETWORK)
                || CableRoutes.endpoint(state,CableRoutes.Domain.DISPLAY) || PowerSockets.endpoint(state));
        var surface = hit != null && !socket && !kind.patch() ? GuidedRoute.target(world,hit,draft,kind,mc.player.getOffhandItem()) : null;
        if (draft != null) {
            CableTerrain.observe(world,mc.player,draft);
            surveyOwner = mc.player.getUUID();
            var aim = new Aim(kind,draft,destination,surface);
            if (!aim.equals(previous) || now >= nextGeometryCheck) {
                localPlan = CableGeometry.plan(world,draft,destination,surface);
                previous = aim;
                nextGeometryCheck = now + 10;
                view = new View(kind,draft.start(),destination,localPlan);
            }
            var plan = CableRemotePreview.fallback(world,draft,destination,surface,localPlan);
            if (plan != view.plan()) view = new View(kind,draft.start(),destination,plan);
        } else {
            view = null;
            previous = null;
            localPlan = null;
        }
        if (now < feedbackUntil) return;
        Component use = net.sprocketgames.mainframe.client.ControlText.action(mc.options.keyUse,true);
        var fault = destination == null ? null : WirePicture.socketFault(destination,WireView.cableContext(stack));
        Component hint;
        if (fault != null && !fault.isEmpty()) hint = message(fault);
        else if (socket && destination == null) {
            hint = CableRoutes.endpoint(state,kind.domain) ? message("aim_socket")
                    : message(kind==CableKind.POWER?"requires_power":kind.display()?"requires_display":"requires_network");
        } else if (draft == null) {
            hint = destination == null ? message(kind==CableKind.POWER?"choose_power":kind.display()?"choose_display":"choose_network")
                    : message(kind==CableKind.POWER?"start_power":kind.display()?"start_display":"start_network",use);
        } else if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS) hint = message("air_cancel",use);
        else if (hit == null || kind.patch() && destination == null)
            hint = message(kind==CableKind.POWER?"choose_power":kind.display()?"choose_display":"choose_network");
        else if (destination != null && destination.pos().equals(draft.start().pos())) hint = message("same_socket");
        else if (view.plan().error().equals("hits_wall")) hint = message(kind.patch() ? "patch_blocked" : "hits_wall");
        else if (!view.plan().error().isEmpty()) hint = message(view.plan().error());
        else if (kind.patch()) hint = message("patch_connect",use,state.getBlock().getName());
        else {
            int blocks = (int)Math.ceil(view.plan().length());
            hint = destination != null ? message("connect",use,state.getBlock().getName(),blocks,kind.range)
                    : message(GuidedRoute.tray(surface)?"pin_tray":GuidedRoute.guided(surface)?"pin_clip":"pin_bend",use,Math.max(0,kind.range-blocks));
            if (!mc.player.getAbilities().instabuild) {
                int needed = kind.itemsFor(view.plan().length());
                var cost = message(needed==1?"one_cable_needed":"cables_needed",needed);
                if (Wiring.inventoryUnits(mc.player,stack,needed,false)<needed) cost.withStyle(ChatFormatting.RED);
                hint = message("route_cost",hint,cost);
            }
        }
        if (!Objects.equals(hint,lastHint) || now >= refreshHint) {
            mc.gui.setOverlayMessage(hint,false);
            lastHint = hint;
            refreshHint = now + 22;
        }
    }

    private static net.minecraft.network.chat.MutableComponent message(String key,Object... args) {
        return Component.translatable("mainframe.wire."+key,args);
    }

    private static void clear() {
        previous = null;
        localPlan = null;
        view = null;
        lastHint = null;
        hadDraft = false;
    }
}
