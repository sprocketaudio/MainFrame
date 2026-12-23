package net.sprocketgames.mainframe.terminal;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.core.HistoryLog;

public record StationView(UUID session, UUID worldId, UUID computerId, long revision, String notice, List<Device> devices, List<Entry> programs,
                          boolean deviceListReset, boolean deviceListComplete, int programPage, int programPages, String selectedProgram,
                          int memoryMb, int usedMemoryMb, int waiting, int waitingForWork, boolean powered, double temperature, int work, int capacity,
                          int diskSize,int stored,UUID channel,StarterRule.Input property,String resource,long live,boolean liveAvailable,List<Recording> recordings,int interval,List<HistoryLog.Point> samples,
                          List<Panel> panels,Map<Integer,LogicProgram.Signal> signals,Map<Integer,Long> windows,
                          Map<Integer,Long> readings,Map<Integer,Long> remaining,
                          List<Policy> policies,String folder,List<String> folders,int recordingChannels,List<String> providers,Inspection inspection,boolean directoryOpen,List<Device> directory,int directoryStart,int directoryTotal,Device inspectedDevice,HardwareDetails hardware,Archive archive,List<ProcessRow> processes,
                          List<net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Summary> boards,
                          net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Board dashboard,List<StarterRule.Reading> widgetValues,java.util.Map<UUID,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.ChartFrame> widgetCharts,Plot plot,Long localDisplay,UUID localSensor,int effectivePoll,net.sprocketgames.mainframe.runtime.ControlRoomLimits controlRoomLimits,int loggingPage,int loggingPages,int displayPage,int displayPages,net.sprocketgames.mainframe.hardware.display.DisplaySystem.Usage graphics,int displayCapacity,boolean directoryPending, ProductionView production, net.sprocketgames.mainframe.runtime.WirelessBridges.View bridge,boolean localBridge,boolean guideOnly,net.sprocketgames.mainframe.core.StorageUsage overallStorage,
                          net.sprocketgames.mainframe.hardware.NotificationService.View notifications,
                          List<net.sprocketgames.mainframe.manufacturing.ManufacturingService.Target> recipeTargets, boolean hardwareAccess) {
    static StationView guide(UUID player,UUID world,List<String> providers){
        return new StationView(UUID.randomUUID(),world,player,0,"",List.of(),List.of(),true,true,0,1,"",0,0,0,0,
                false,-1,0,0,0,0,null,null,"",0,false,List.of(),0,List.of(),List.of(),Map.of(),Map.of(),Map.of(),Map.of(),
                List.of(),"",List.of(),0,providers,null,false,List.of(),0,1,null,null,null,List.of(),List.of(),null,List.of(),
                java.util.Map.of(),null,null,null,0,net.sprocketgames.mainframe.runtime.ControlRoomLimits.DEFAULT,0,1,0,1,
                null,0,false,null,null,false,true,null,net.sprocketgames.mainframe.hardware.NotificationService.View.empty(),List.of(),false);
    }
    public record Plot(List<net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Summary> charts,
                       net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Chart chart,long from,long to,
                       List<List<net.sprocketgames.mainframe.core.RecordingPool.Bucket>> series,int inspected,List<HistoryLog.Point> details,String state){
        public Plot(List<net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Summary> charts,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Chart chart,
                    long from,long to,List<List<net.sprocketgames.mainframe.core.RecordingPool.Bucket>> series){this(charts,chart,from,to,series,-1,List.of(),"chart_loading");}
    }
    public record Dataset(HistoryLog.Channel key,String name,HistoryLog.Span span,int interval,boolean paused){}
    public enum ChartBatch { NONE, RESET, FIRST, CONTINUATION }
    public record Archive(List<Dataset> datasets,boolean more,int base,int effective,boolean paused,HistoryLog.Retention retention,long fillTicks,boolean selectedStored,ChartBatch chartBatch){}
    public record ProcessRow(String service,String job,double units,double fe,int ramMb,String state,boolean detail,UUID target,HistoryLog.Channel source,int entries,int storageMb,int gpuWork,int vramMb,int deviceRefs,String reason){
        boolean expandable(){return !detail && entries>0 && !service.equals("SYSTEM") && !service.equals("MINING") && !service.equals("SIMULATION");}
    }
    public record Inspection(UUID id,String role,String block,String blockName,String face,boolean group,List<String> members,
            List<String> bindings,int signal,Boolean gate,String mode,List<String> items,StarterRule.Input input,
            String resource,long value,boolean available,long age,int detectionRange,UUID manufacturingId,List<DeviceReading> readings) {}
    public record DeviceReading(StarterRule.Input input,long value,boolean available,long age) {}
    public record Recording(UUID device,StarterRule.Input input,String resource,int ticks,boolean paused,String name,int readings,String status) {}
    public record Policy(String family,String filter,int rate,int batch,long delivered) {}
    public record Panel(long pos,int width,int height,String name,UUID board,net.sprocketgames.mainframe.hardware.display.DisplayProfile profile,net.sprocketgames.mainframe.hardware.ControlRoomLibrary.Picture preview) {}
    // Logger interval and archive age share the same eight-bit reading index.
    static int readingSelection(HistoryLog.Channel key,int option){
        int index=key.input().ordinal();
        if(index>255 || option<0 || option>Integer.MAX_VALUE>>>8)throw new IllegalArgumentException("Invalid reading selection");
        return option<<8 | index;
    }
    static int readingIndex(int selection){return selection & 255;}
    static int readingOption(int selection){return selection >>> 8;}
    public record Device(UUID id, String role, int address, String name, int x, int y, int z,
                         List<StarterRule.Input> inputs, long live,boolean available,boolean routed,String dimension,
                         int pollTicks,String authority,boolean hasPort,int profileSupport,String block,String blockName,String face,boolean group,boolean connected,
                         String targetName,UUID targetPort) {
        public boolean machine(){return role.equals("bio_simulation_controller") || net.sprocketgames.mainframe.manufacturing.MachineKind.isMachine(role);}
        public boolean controllable(){return role.equals("actuator") || machine();}
        public Device(UUID id,String role,int address,String name,int x,int y,int z,List<StarterRule.Input> inputs,long live,
                      boolean available,boolean routed,String dimension,int pollTicks,String authority,boolean hasPort,int profileSupport){
            this(id,role,address,name,x,y,z,inputs,live,available,routed,dimension,pollTicks,authority,hasPort,profileSupport,"","","",false,true,"",null);
        }
    }
    public enum Runtime { DISABLED, WAITING, UNAVAILABLE, RUNNING }
    public record Entry(UUID id, String name, String folder, boolean enabled, int priority,
                        LogicProgram.Fault fault, Runtime runtime) {}
}
