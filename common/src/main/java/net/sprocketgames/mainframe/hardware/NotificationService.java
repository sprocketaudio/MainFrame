package net.sprocketgames.mainframe.hardware;

import java.util.List;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.core.FaultTracker;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** The server derives the computer from the authorised session, and the research scope from the viewer. */
public final class NotificationService {
    public record Report(UUID computer,String host,UUID target,String source,String code,String detail,
                         LogicProgram.Severity severity,String title,String message) {}
    public record Entry(long id,String kind,String material,int detail,long createdAt,long timestamp,boolean read,boolean party,Report report) {
        public LogicProgram.Severity severity(){
            return report!=null?report.severity():kind.equals("UPGRADE_ISSUE")?
                    LogicProgram.Severity.WARNING:LogicProgram.Severity.INFORMATION;
        }
    }
    public record Upgrade(UUID source,String computer,List<MiningService.UpgradeEntry> issues) {
        public Upgrade { issues=List.copyOf(issues); }
    }
    public record View(List<Entry> entries,int unread) {
        public View { entries=List.copyOf(entries); }
        public static View empty(){return new View(List.of(),0);}
    }

    private NotificationService() {}

    public static View view(ServerLevel world,UUID computer,UUID player){
        return view(world,computer,player,true);
    }
    public static View view(ServerLevel world,UUID computer,UUID player,boolean expanded){
        if(world==null || player==null)return View.empty();
        return MaterialWorldState.at(world).inbox(computer,player,MaterialResearch.scope(player),expanded);
    }

    public static boolean read(ServerLevel world,UUID computer,UUID player,long id){
        if(world==null || player==null || id<1)return false;
        return MaterialWorldState.at(world).readNotice(computer,player,MaterialResearch.scope(player),id);
    }

    public static boolean readAll(ServerLevel world,UUID computer,UUID player){
        if(world==null || player==null)return false;
        return MaterialWorldState.at(world).readAllNotices(computer,player,MaterialResearch.scope(player));
    }

    public static void clear(ServerLevel world,UUID computer,UUID player,long through){
        if(world!=null && player!=null)MaterialWorldState.at(world).clearNotices(computer,player,MaterialResearch.scope(player),through);
    }

    static net.sprocketgames.mainframe.core.StarterRule.Reading measure(MaterialWorldState archive,UUID computer,
            FaultTracker faults,net.sprocketgames.mainframe.core.StarterRule.Input input,long now){
        if(computer==null || !archive.writable())return net.sprocketgames.mainframe.core.StarterRule.Reading.missing();
        int count=switch(input){
            case UNREAD_NOTIFICATIONS -> archive.unread(computer,null);
            case UNREAD_INFORMATION -> archive.unread(computer,LogicProgram.Severity.INFORMATION);
            case UNREAD_WARNINGS -> archive.unread(computer,LogicProgram.Severity.WARNING);
            case UNREAD_CRITICAL_ALERTS -> archive.unread(computer,LogicProgram.Severity.CRITICAL);
            case ACTIVE_WARNINGS -> faults.count(LogicProgram.Severity.WARNING);
            case ACTIVE_CRITICAL_FAULTS -> faults.count(LogicProgram.Severity.CRITICAL);
            default -> throw new IllegalArgumentException();
        };
        return net.sprocketgames.mainframe.core.StarterRule.Reading.of(count,now);
    }

    public static void fault(CpuEntity cpu,FaultTracker.Event event){
        post(cpu,event.target(),event.name(),event.code(),event.detail(),event.severity(),"","");
    }

    public static void automation(CpuEntity cpu,LogicProgram graph,LogicProgram.Notification alert){
        post(cpu,graph.id(),graph.name(),"automation","",alert.severity(),alert.title(),alert.message());
    }

    private static void post(CpuEntity cpu,UUID target,String source,String code,String detail,
                             LogicProgram.Severity severity,String title,String message){
        if(cpu.ownerId()==null || !(cpu.getLevel() instanceof ServerLevel level))return;
        var report=new Report(cpu.computerId(),net.sprocketgames.mainframe.terminal.ConfigurationFloppy.computerName(cpu),
                target,source,code,detail,severity,title,message);
        MaterialWorldState.at(level).report(report,level.getGameTime());
    }

    public static Upgrade upgrade(ServerLevel world,UUID computer,long notice){
        return MaterialWorldState.at(world).upgrade(computer,notice);
    }

    public static void reportUpgrade(ServerLevel world,UUID player,CpuEntity cpu,String computer){
        MaterialWorldState.at(world).reportUpgrade(cpu.computerId(),world.getGameTime(),()->{
            var issues=MiningService.upgradeReport(cpu,player).entries();
            return new Upgrade(cpu.computerId(),computer,issues);
        });
    }
}
