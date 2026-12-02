package net.sprocketgames.basecontrol.hardware;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.basecontrol.core.HardwareSurvey;
import net.sprocketgames.basecontrol.core.HistoryLog;
import net.sprocketgames.basecontrol.core.RecordingPool;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;
import net.sprocketgames.basecontrol.runtime.LoadedWorld;

final class DriveMounts {
    private static final Map<DriveEntity,Set<DriveMounts>> users=new IdentityHashMap<>();
    private final CpuEntity cpu;
    private final List<DriveEntity> drives=new ArrayList<>();
    private final List<DriveEntity> platters=new ArrayList<>();
    private RecordingPool pooled;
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
    byte[] pending(){return pending;}
    void restore(byte[] legacy) {
        pending=legacy;decodable=true;
        if(legacy.length==0)return;
        try {if(HistoryLog.decode(legacy).empty())pending=new byte[0];}catch(IllegalArgumentException unsupported){decodable=false;}
    }
    void formation(HardwareSurvey.Result result) {
        pooled=null;unregister(drives);unregister(platters);
        if(result==null || !(cpu.getLevel() instanceof ServerLevel world))return;
        for(var p:result.drives().keySet())attach(world,p,drives);
        for(var p:result.platters())attach(world,p,platters);
        platters.sort(Comparator.comparing(DriveEntity::getBlockPos));
    }
    private void unregister(List<DriveEntity> mounts){
        for(var mount:mounts){
            var owners=users.get(mount);
            if(owners!=null){owners.remove(this);if(owners.isEmpty())users.remove(mount);}
        }
        mounts.clear();
    }
    private void attach(ServerLevel world,HardwareSurvey.Pos p,List<DriveEntity> mounts){
        var pos=new BlockPos(p.x(),p.y(),p.z());
        if(!AccessPolicy.allowed(world,pos,cpu.ownerId()))return;
        var chunk=LoadedWorld.chunk(world,pos);
        if(chunk==null)return;
        var entity=chunk.getBlockEntity(pos);
        var state=chunk.getBlockState(pos);
        if(entity==null && state.getBlock() instanceof DriveBlock block){
            entity=block.newBlockEntity(pos,state);world.setBlockEntity(entity);
        }
        if(entity instanceof DriveEntity disk){
            disk.adopt(cpu.ownerId());mounts.add(disk);
            users.computeIfAbsent(disk,k->Collections.newSetFromMap(new IdentityHashMap<>())).add(this);
        }
    }
    private boolean allowed(ServerLevel world,DriveEntity mount,UUID actor) {
        var disk=mount;var pos=disk.getBlockPos();
        var attached=users.get(disk);
        return attached!=null && attached.size()==1 && disk.allows(cpu.ownerId()) && disk.allows(actor)
                && AccessPolicy.allowed(world,pos,cpu.ownerId()) && AccessPolicy.allowed(world,pos,actor)
                && LoadedWorld.blockEntity(world,pos)==disk;
    }
    private boolean access(UUID actor) {
        return !drives.isEmpty() && cpu.formation()!=null && AccessPolicy.teammate(cpu.ownerId(),actor)
                && CpuLifecycle.structureAllowed(cpu,cpu.ownerId()) && CpuLifecycle.structureAllowed(cpu,actor);
    }
    RecordingPool pool(UUID actor){
        if(unreadableSchedule!=null || !access(actor))return null;
        var world=(ServerLevel)cpu.getLevel();
        for(var controller:drives)if(!allowed(world,controller,actor))return null;
        if(drives.size()!=cpu.formation().drives().size() || platters.size()!=cpu.formation().platters().size())return null;
        if(platters.isEmpty())return null;
        for(var platter:platters){
            if(!allowed(world,platter,actor))return null;
        }
        if(pooled==null && platters.stream().map(DriveEntity::identity).distinct().count()!=platters.size())return null;
        if(pooled==null)pooled=new RecordingPool(platters.stream().map(DriveEntity::history).toList(),schedule);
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
