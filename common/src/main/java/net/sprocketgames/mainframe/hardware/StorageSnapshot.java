package net.sprocketgames.mainframe.hardware;

import java.util.HashMap;
import java.util.UUID;
import java.util.Map;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.StorageUsage;

/** Read-only totals from the authorised mount list and cached physical formation. */
public record StorageSnapshot(StorageUsage total, Map<Pos, StorageUsage> drives) {
    public static StorageSnapshot read(CpuEntity cpu, UUID actor, boolean individual) {
        var formation = cpu.formation();
        var total = new StorageUsage.Builder();
        var disks = new HashMap<Pos, DriveEntity>();
        for (var disk : cpu.mounts.readablePlatters(actor)) {
            total.add(disk.assignment(), disk.usedMb());
            if (individual) {
                var pos = disk.getBlockPos();
                disks.put(new Pos(pos.getX(), pos.getY(), pos.getZ()), disk);
            }
        }
        var drives = new HashMap<Pos, StorageUsage>();
        if (individual && formation != null) formation.inspection().driveBanks().forEach((anchor, members) -> {
            var usage = new StorageUsage.Builder();
            for (var member : members) {
                var disk = disks.get(member);
                if (disk != null) usage.add(disk.assignment(), disk.usedMb());
            }
            drives.put(anchor, usage.finish(members.size()));
        });
        boolean layoutComplete = formation != null && formation.inspection().assemblyFaults().keySet().stream()
                .noneMatch(key -> key.category() == net.sprocketgames.mainframe.core.HardwareSurvey.Category.STORAGE);
        return new StorageSnapshot(total.finish(formation == null ? 0 : formation.platters().size(),layoutComplete),
                Map.copyOf(drives));
    }
}
