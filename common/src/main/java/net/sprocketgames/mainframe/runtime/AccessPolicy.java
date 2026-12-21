package net.sprocketgames.mainframe.runtime;

import java.lang.ref.WeakReference;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

public final class AccessPolicy {
    private AccessPolicy() {}

    // Only synchronous interactions by a connected player may use live claim permissions.
    // Never infer authority for a machine from an online owner with the same UUID.
    private static final ThreadLocal<ServerPlayer> VIEWER = new ThreadLocal<>();

    private static final ThreadLocal<ServerPlayer> INSPECTOR = new ThreadLocal<>();

    /** Read-only previews must not report failed interactions to the player or claim owner. */
    public static Interaction inspection(ServerPlayer player) {
        var scope = new Interaction(player);
        if (player != null && VIEWER.get() == player) INSPECTOR.set(player);
        return scope;
    }

    public static Interaction interaction(ServerPlayer player) {
        return new Interaction(player);
    }

    /** Revalidate a machine as its owner even when queried from a player operation. */
    public static Interaction automation() {
        return VIEWER.get()==null ? null : new Interaction(null);
    }

    public static final class Interaction implements AutoCloseable {
        private final ServerPlayer previous = VIEWER.get();
        private final ServerPlayer previousInspector = INSPECTOR.get();
        private Interaction(ServerPlayer player) {
            INSPECTOR.remove();
            if (player != null && player.level() instanceof ServerLevel world && LoadedWorld.active(world)
                    && world.getServer().getPlayerList().getPlayer(player.getUUID()) == player)
                VIEWER.set(player);
            else VIEWER.remove();
        }
        @Override public void close() {
            if (previousInspector == null) INSPECTOR.remove();
            else INSPECTOR.set(previousInspector);
            if (previous == null) VIEWER.remove();
            else VIEWER.set(previous);
        }
    }

    private static boolean interacting(UUID actor) {
        var player = VIEWER.get();
        return player != null && player.getUUID().equals(actor);
    }

    // Capture only the initiating session. A later login with the same UUID cannot resume it.
    record Requester(UUID actor,WeakReference<ServerPlayer> player,boolean inspection) {
        static Requester capture(UUID actor) {
            var viewer=interacting(actor)?VIEWER.get():null;
            return new Requester(actor,viewer==null?null:new WeakReference<>(viewer),viewer!=null && INSPECTOR.get()==viewer);
        }
        AccessPolicy.Interaction resume() {
            if(player==null)return AccessPolicy.automation();
            return inspection ? AccessPolicy.inspection(player.get()) : AccessPolicy.interaction(player.get());
        }
        boolean active() {
            return player==null || interacting(actor);
        }
    }

    /** Only replaces the ownership gate. Each position still requires a claim check. */
    public static boolean canUse(UUID owner, UUID actor) {
        return interacting(actor) || teammate(owner, actor);
    }

    public static boolean teammate(UUID owner, UUID actor) {
        return owner != null && actor != null && (owner.equals(actor)
                || ModList.get().isLoaded("ftbteams") && Teams.same(owner, actor));
    }

    public static UUID researchParty(UUID actor) {
        return actor != null && ModList.get().isLoaded("ftbteams") ? Teams.party(actor) : null;
    }

    public static boolean allowed(ServerLevel level, BlockPos pos, UUID actor) {
        if (!interacting(actor)) return automationAllowed(level,pos,actor);
        return LoadedWorld.loaded(level,pos) && (!ModList.get().isLoaded("ftbchunks") || Claims.allows(level,pos,actor));
    }

    public static boolean automationAllowed(ServerLevel level, BlockPos pos, UUID owner) {
        return owner != null && LoadedWorld.loaded(level,pos)
                && (!ModList.get().isLoaded("ftbchunks") || Claims.coordinateAllowed(level,pos,owner));
    }

    public static boolean mayBuild(net.minecraft.server.level.ServerPlayer actor,ServerLevel level,BlockPos pos) {
        return actor.level()==level && mayConfigure(actor,level,pos);
    }

    static boolean mayConfigure(net.minecraft.server.level.ServerPlayer actor,ServerLevel level,BlockPos pos) {
        return actor.getAbilities().mayBuild && !actor.isSpectator()
                && LoadedWorld.loaded(level,pos) && level.mayInteract(actor,pos)
                && (!ModList.get().isLoaded("ftbchunks") || Claims.build(actor,level,pos));
    }

    /** Permission for a previously verified passive cable. Offline claims use only FTB's coordinate index. */
    public static boolean passiveRouteAllowed(ServerLevel level, BlockPos pos, UUID actor) {
        if (actor == null || !LoadedWorld.active(level)) return false;
        if (LoadedWorld.chunk(level,pos) != null) return allowed(level, pos, actor);
        return !ModList.get().isLoaded("ftbchunks") || Claims.passive(level,pos,actor);
    }

    private static final class Teams {
        static UUID party(UUID actor) {
            var api = dev.ftb.mods.ftbteams.api.FTBTeamsAPI.api();
            if (!api.isManagerLoaded()) return null;
            return api.getManager().getTeamForPlayerID(actor)
                    .filter(team -> team.isPartyTeam() && team.getMembers().contains(actor))
                    .map(dev.ftb.mods.ftbteams.api.Team::getTeamId).orElse(null);
        }

        static boolean same(UUID owner, UUID actor) {
            var api = dev.ftb.mods.ftbteams.api.FTBTeamsAPI.api();
            return api.isManagerLoaded() && api.getManager().arePlayersInSameTeam(owner, actor);
        }
    }

    private static final class Claims {
        // FTB's manager sends notifications and logs denied attempts. Query the same policy
        // directly for passive reads by a connected player, including previewed edit positions.
        static boolean inspect(ServerPlayer actor, ServerLevel level, BlockPos pos,
                               dev.ftb.mods.ftbchunks.api.Protection protection) {
            if (actor.level()!=level) return false;
            var api=dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
            if (!api.isManagerLoaded()) return false;
            var manager=api.getManager();
            if (ClaimSettings.disabled() || manager.getBypassProtection(actor.getUUID())) return true;
            var chunk=manager.getChunk(new dev.ftb.mods.ftblibrary.math.ChunkDimPos(level,pos));
            if (chunk==null && !ClaimSettings.requiresClaim(actor)) return true;
            var policy=protection.getProtectionPolicy(actor,pos,net.minecraft.world.InteractionHand.MAIN_HAND,chunk,null);
            return policy.isOverride() ? !policy.shouldPreventInteraction() : actor.isSpectator();
        }

        static boolean build(net.minecraft.server.level.ServerPlayer actor,ServerLevel level,BlockPos pos){
            var api=dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
            if (INSPECTOR.get()==actor) return inspect(actor,level,pos,dev.ftb.mods.ftbchunks.api.Protection.EDIT_BLOCK);
            return api.isManagerLoaded() && !api.getManager().shouldPreventInteraction(actor,net.minecraft.world.InteractionHand.MAIN_HAND,
                    pos,dev.ftb.mods.ftbchunks.api.Protection.EDIT_BLOCK,null);
        }
        static boolean allows(ServerLevel level, BlockPos pos, UUID actor) {
            var api = dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
            if (!api.isManagerLoaded()) return false;
            var manager = api.getManager();
            var player = VIEWER.get();
            if (player.level() == level) {
                if (INSPECTOR.get()==player) return inspect(player,level,pos,dev.ftb.mods.ftbchunks.api.Protection.INTERACT_BLOCK);
                return !manager.shouldPreventInteraction(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                        pos, dev.ftb.mods.ftbchunks.api.Protection.INTERACT_BLOCK, null);
            }
            return manager.getBypassProtection(actor) || coordinateAllowed(level,pos,actor);
        }
        static boolean passive(ServerLevel level,BlockPos pos,UUID actor) {
            var api = dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
            return api.isManagerLoaded() && ((interacting(actor) && api.getManager().getBypassProtection(actor))
                    || coordinateAllowed(level,pos,actor));
        }
        static boolean coordinateAllowed(ServerLevel level, BlockPos pos, UUID actor) {
            var api = dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
            if (!api.isManagerLoaded()) return false;
            var chunk = api.getManager().getChunk(new dev.ftb.mods.ftblibrary.math.ChunkDimPos(level, pos));
            return chunk == null || chunk.getTeamData().isTeamMember(actor);
        }
    }
}
