package net.sprocketgames.basecontrol.runtime;

import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;
import net.sprocketgames.basecontrol.core.StarterRule;

/** Reads the configured item on the attached face of a powered ME Storage Monitor. */
public final class AeStock {
    private AeStock() {}

    public static boolean supports(ServerLevel level,BlockPos pos,Direction face,UUID actor) {
        return ModList.get().isLoaded("ae2") && AccessPolicy.allowed(level,pos,actor)
                && Monitor.authorized(level,pos,face,actor) != null;
    }

    public static StarterRule.Reading read(ServerLevel level,BlockPos pos,Direction face,UUID actor,long tick) {
        if (!ModList.get().isLoaded("ae2") || !AccessPolicy.allowed(level,pos,actor)) return StarterRule.Reading.missing();
        return Monitor.read(level,pos,face,actor,tick);
    }

    private static final class Monitor {
        private static final int NODE_BUDGET = 256;

        static appeng.api.implementations.parts.IStorageMonitorPart authorized(ServerLevel level,BlockPos pos,Direction face,UUID actor) {
            if (!(level.getBlockEntity(pos) instanceof appeng.api.parts.IPartHost host)
                    || !(host.getPart(face) instanceof appeng.api.implementations.parts.IStorageMonitorPart monitor)
                    || !(monitor.getDisplayed() instanceof appeng.api.stacks.AEItemKey)) return null;
            var node = monitor.getGridNode();
            if (node == null || !node.isActive()) return null;
            var checkedOwners = new HashSet<UUID>();
            var checkedPositions = new HashSet<BlockPos>();
            int visited = 0;
            for (var member : node.getGrid().getNodes()) {
                if (++visited > NODE_BUDGET || member.getLevel() != level) return null;
                UUID owner = member.getOwningPlayerProfileId();
                if (checkedOwners.add(owner) && !AccessPolicy.teammate(owner,actor)) return null;
                Object part = member.getOwner();
                BlockEntity location;
                if (part instanceof BlockEntity block) location = block;
                else if (part instanceof appeng.parts.AEBasePart mounted) location = mounted.getBlockEntity();
                else return null;
                if (location == null || location.isRemoved()) return null;
                var at = location.getBlockPos();
                if (checkedPositions.add(at) && !AccessPolicy.allowed(level,at,actor)) return null;
            }
            return monitor;
        }

        static StarterRule.Reading read(ServerLevel level,BlockPos pos,Direction face,UUID actor,long tick) {
            var monitor = authorized(level,pos,face,actor);
            if (monitor == null) return StarterRule.Reading.missing();
            long quantity = monitor.getAmount();
            if (quantity < 0 || quantity > Integer.MAX_VALUE) return StarterRule.Reading.missing();
            return StarterRule.Reading.of((int)quantity,tick);
        }
    }
}
