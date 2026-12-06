package net.sprocketgames.mainframe.runtime;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

public final class AccessPolicy {
    private AccessPolicy() {}

    public static boolean teammate(UUID owner, UUID actor) {
        return owner != null && actor != null && (owner.equals(actor)
                || ModList.get().isLoaded("ftbteams") && Teams.same(owner, actor));
    }

    public static boolean allowed(ServerLevel level, BlockPos pos, UUID actor) {
        return actor != null && LoadedWorld.chunk(level,pos) != null
                && (!ModList.get().isLoaded("ftbchunks") || Claims.allows(level, pos, actor));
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
        return !ModList.get().isLoaded("ftbchunks") || Claims.coordinateAllowed(level,pos,actor);
    }

    private static final class Teams {
        static boolean same(UUID owner, UUID actor) {
            var api = dev.ftb.mods.ftbteams.api.FTBTeamsAPI.api();
            return api.isManagerLoaded() && api.getManager().arePlayersInSameTeam(owner, actor);
        }
    }

    private static final class Claims {
        static boolean build(net.minecraft.server.level.ServerPlayer actor,ServerLevel level,BlockPos pos){
            var api=dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
            return api.isManagerLoaded() && !api.getManager().shouldPreventInteraction(actor,net.minecraft.world.InteractionHand.MAIN_HAND,
                    pos,dev.ftb.mods.ftbchunks.api.Protection.EDIT_BLOCK,null);
        }
        static boolean allows(ServerLevel level, BlockPos pos, UUID actor) {
            var api = dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
            if (!api.isManagerLoaded()) return false;
            var manager = api.getManager();
            var player = level.getServer().getPlayerList().getPlayer(actor);
            if (player != null && player.level() == level) {
                return !manager.shouldPreventInteraction(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                        pos, dev.ftb.mods.ftbchunks.api.Protection.INTERACT_BLOCK, null);
            }
            return coordinateAllowed(level,pos,actor);
        }
        static boolean coordinateAllowed(ServerLevel level, BlockPos pos, UUID actor) {
            var api = dev.ftb.mods.ftbchunks.api.FTBChunksAPI.api();
            if (!api.isManagerLoaded()) return false;
            var chunk = api.getManager().getChunk(new dev.ftb.mods.ftblibrary.math.ChunkDimPos(level, pos));
            return chunk == null || chunk.getTeamData().isTeamMember(actor);
        }
    }
}
