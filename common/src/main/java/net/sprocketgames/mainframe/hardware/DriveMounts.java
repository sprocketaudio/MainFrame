package net.sprocketgames.mainframe.hardware;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.core.RecordingPool;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

final class DriveMounts {
    private static final Map<DriveEntity,Set<DriveMounts>> users=new IdentityHashMap<>();
    private final CpuEntity cpu;
    private final List<DriveEntity> drives=new ArrayList<>();
    private final List<DriveEntity> platters=new ArrayList<>();
    private RecordingPool pooled;
    private final NavigableMap<Integer,Set<DriveEntity>> space = new TreeMap<>();
    private final Map<String,Set<DriveEntity>> sources = new HashMap<>();
    private final Map<DriveEntity,Integer> free = new IdentityHashMap<>();
    private boolean distinct;
    private boolean indexDirty = true;

    static void changed(DriveEntity disk) {
        var owners = users.get(disk);
        if (owners != null) for (var mounts : owners) mounts.repartition();
    }

    void signatureChanged(DriveEntity disk, String item) {
        Integer previous = free.get(disk);
        if (previous == null || indexDirty) return;
        int available = disk.signatures().free();
        if (previous != available) {
            var bucket = space.get(previous);
            bucket.remove(disk);
            if (bucket.isEmpty()) space.remove(previous);
            space.computeIfAbsent(available, k -> new LinkedHashSet<>()).add(disk);
            free.put(disk, available);
        }
        if (item==null) return;
        if (disk.signatures().count(item) > 0) {
            sources.computeIfAbsent(item, k -> new LinkedHashSet<>()).add(disk);
        } else {
            var bucket = sources.get(item);
            if (bucket != null) {
                bucket.remove(disk);
                if (bucket.isEmpty()) sources.remove(item);
            }
        }
    }

    private void index() {
        if (!indexDirty) return;
        free.clear();
        space.clear();
        sources.clear();
        var ids = new HashSet<UUID>();
        distinct = true;
        for (var disk : platters) {
            if (!ids.add(disk.identity()) || disk.isRemoved() || disk.ejected() || !disk.allows(cpu.ownerId()))
                distinct = false;
            var owners = users.get(disk);
            if (owners == null || owners.size() != 1) distinct = false;
            if (!disk.mining()) continue;
            int remaining = disk.signatures().free();
            free.put(disk, remaining);
            space.computeIfAbsent(remaining, k -> new LinkedHashSet<>()).add(disk);
            for (String item : disk.signatures().items())
                sources.computeIfAbsent(item, k -> new LinkedHashSet<>()).add(disk);
        }
        indexDirty = false;
    }

    boolean online(UUID actor) {
        if (!access(actor) || drives.size()!=cpu.formation().drives().size()
                || platters.size()!=cpu.formation().platters().size() || platters.isEmpty()) return false;
        index();
        if (!distinct) return false;
        var world = (ServerLevel)cpu.getLevel();
        for (var controller : drives) if (!allowed(world, controller, actor)) return false;
        return true;
    }

    boolean miningPartition() { return !free.isEmpty(); }

    DriveEntity destination(UUID actor, int size) {
        var entry = space.ceilingEntry(size);
        if (entry == null) return null;
        var disk = entry.getValue().iterator().next();
        return allowed((ServerLevel)cpu.getLevel(), disk, actor) ? disk : null;
    }

    DriveEntity source(UUID actor, String item) {
        var matches = sources.get(item);
        if (matches == null) return null;
        var disk = matches.iterator().next();
        return allowed((ServerLevel)cpu.getLevel(), disk, actor) ? disk : null;
    }

    private HistoryLog schedule=new HistoryLog();
    private byte[] pending=new byte[0];
    private boolean decodable=true;
    DriveMounts(CpuEntity cpu){this.cpu=cpu;schedule.onChanged(cpu::setChanged);}
    private byte[] unreadableSchedule;
    HistoryLog schedule(){return schedule;}
    byte[] scheduleBytes(){return unreadableSchedule==null?schedule.bytes():unreadableSchedule;}
    void loadSchedule(byte[] bytes){
        pooled=null;unreadableSchedule=null;
        try{schedule=HistoryLog.decode(bytes);}
        catch(IllegalArgumentException invalid){unreadableSchedule=bytes;schedule=HistoryLog.unavailable();}
        schedule.onChanged(cpu::setChanged);
    }
    void installSchedule(HistoryLog settings){
        pooled=null;
        unreadableSchedule=null;
        schedule=settings;
        schedule.onChanged(cpu::setChanged);
    }
    byte[] pending(){return pending;}
    void restore(byte[] legacy) {
        pending=legacy;decodable=true;
        if(legacy.length==0)return;
        try {if(HistoryLog.decode(legacy).empty())pending=new byte[0];}catch(IllegalArgumentException unsupported){decodable=false;}
    }
    void formation(HardwareSurvey.Result result) {
        repartition();free.clear();space.clear();sources.clear();unregister(drives);unregister(platters);
        if(result==null || !(cpu.getLevel() instanceof ServerLevel world))return;
        for(var p:result.drives().keySet())attach(world,p,drives);
        for(var p:result.platters())attach(world,p,platters);
        platters.sort(Comparator.comparing(DriveEntity::getBlockPos));
    }
    private void unregister(List<DriveEntity> mounts){
        for(var mount:mounts){
            var owners=users.get(mount);
            if(owners!=null){owners.remove(this);if(owners.isEmpty())users.remove(mount);else changed(mount);}
        }
        mounts.clear();
    }
    private void attach(ServerLevel world,HardwareSurvey.Pos p,List<DriveEntity> mounts){
        var pos=new BlockPos(p.x(),p.y(),p.z());
        if(!AccessPolicy.automationAllowed(world,pos,cpu.ownerId()))return;
        var chunk=LoadedWorld.chunk(world,pos);
        if(chunk==null)return;
        Object entity=chunk.getBlockEntity(pos);
        if(entity==cpu && cpu.advanced()!=null)entity=cpu.advanced().platter();
        if(entity instanceof DriveEntity disk){
            disk.adopt(cpu.ownerId());mounts.add(disk);
            users.computeIfAbsent(disk,k->Collections.newSetFromMap(new IdentityHashMap<>())).add(this);
            changed(disk);
        }
    }
    private boolean allowed(ServerLevel world,DriveEntity mount,UUID actor) {
        var disk=mount;var pos=disk.getBlockPos();
        var attached=users.get(disk);
        return attached!=null && attached.size()==1 && disk.allows(cpu.ownerId()) && disk.allows(actor)
                && AccessPolicy.automationAllowed(world,pos,cpu.ownerId()) && AccessPolicy.allowed(world,pos,actor)
                && (LoadedWorld.blockEntity(world,pos)==disk || cpu.advanced()!=null && cpu.advanced().platter()==disk
                    && LoadedWorld.blockEntity(world,pos)==cpu);
    }
    private boolean access(UUID actor) {
        return !drives.isEmpty() && cpu.formation()!=null && AccessPolicy.canUse(cpu.ownerId(),actor)
                && CpuLifecycle.structureAllowed(cpu,cpu.ownerId()) && CpuLifecycle.structureAllowed(cpu,actor);
    }
    List<DriveEntity> mounted(UUID actor){
        if (!online(actor)) return List.of();
        var world = (ServerLevel)cpu.getLevel();
        for (var disk : platters) if (!allowed(world, disk, actor)) return List.of();
        return platters;
    }
    List<DriveEntity> readablePlatters(UUID actor) {
        if (!access(actor)) return List.of();
        var world = (ServerLevel) cpu.getLevel();
        var banks = cpu.formation().inspection().driveBanks();
        var accessibleBanks = new HashSet<HardwareSurvey.Pos>();
        for (var controller : drives) {
            if (allowed(world,controller,actor)) accessibleBanks.add(position(controller));
        }
        var accessiblePositions = new HashSet<HardwareSurvey.Pos>();
        for (var bank : accessibleBanks) accessiblePositions.addAll(banks.getOrDefault(bank,List.of()));
        var counts = new HashMap<UUID,Integer>();
        for (var disk : platters) counts.merge(disk.identity(),1,Integer::sum);
        return platters.stream().filter(disk -> counts.get(disk.identity())==1
                && accessiblePositions.contains(position(disk)) && allowed(world,disk,actor)).toList();
    }
    private static HardwareSurvey.Pos position(DriveEntity disk) {
        var p = disk.getBlockPos();
        return new HardwareSurvey.Pos(p.getX(),p.getY(),p.getZ());
    }
    void repartition(){pooled=null;indexDirty=true;}
    RecordingPool pool(UUID actor){
        if(unreadableSchedule!=null || !online(actor))return null;
        var world=(ServerLevel)cpu.getLevel();
        if(pooled==null)pooled=new RecordingPool(platters.stream().filter(p->p.signatures()==null).map(DriveEntity::history).toList(),schedule);
        if(pooled.capacity()==0)return null;
        if(pending.length!=0 && decodable)migrate(world,drives.getFirst());
        for(var controller:drives)if(!controller.history().empty())controller.history().moveTo(pooled);
        return pooled;
    }
    private void migrate(ServerLevel world,DriveEntity chosen) {
        var transit=DriveTransit.at(world);if(!transit.readable())return;var reserved=transit.assignment(cpu.computerId());
        for(var disk:drives) {
            if(!allowed(world,disk,cpu.ownerId()))continue;
            if(cpu.computerId().equals(disk.imported())){pending=new byte[0];cpu.setChanged();return;}
        }
        DriveEntity destination=null;
        if(reserved==null && chosen.blank())destination=chosen;
        else for(var disk:drives)if((reserved==null || reserved.equals(disk.identity())) && disk.blank()
                && allowed(world,disk,cpu.ownerId())){destination=disk;break;}
        if(destination!=null && destination.importFrom(cpu.computerId(),pending)) {
            transit.assign(cpu.computerId(),destination.identity());pending=new byte[0];cpu.setChanged();
        }
    }
}
