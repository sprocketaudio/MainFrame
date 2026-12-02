package net.sprocketgames.basecontrol.terminal;

import java.util.List;
import java.util.UUID;
import net.sprocketgames.basecontrol.core.StarterRule;
import net.sprocketgames.basecontrol.core.HistoryLog;

public record StationView(UUID session, UUID worldId, UUID computerId, long revision, String notice, List<Device> devices, List<Entry> programs,
                          int devicePage, int devicePages, int programPage, int programPages, String selectedProgram,
                          int slots, int usedSlots, int waiting, int waitingForWork, boolean powered, double temperature, int work, int capacity,
                          int diskSize,int stored,UUID channel,StarterRule.Input property,String resource,long live,boolean liveAvailable,List<Recording> recordings,int interval,List<HistoryLog.Point> samples,
                          List<Panel> panels,java.util.Map<Integer,net.sprocketgames.basecontrol.core.LogicProgram.Signal> signals,
                          java.util.Map<Integer,Long> windows,List<Policy> policies,String folder,List<String> folders,int recordingChannels,List<String> providers,Inspection inspection,boolean directoryOpen,List<Device> directory,int directoryPage,int directoryPages,Device inspectedDevice,HardwareDetails hardware,Archive archive,List<ProcessRow> processes,
                          List<net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Summary> boards,
                          net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Board dashboard,List<StarterRule.Reading> widgetValues,java.util.Map<UUID,net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.ChartFrame> widgetCharts,Plot plot,Long localDisplay,UUID localSensor,int effectivePoll,net.sprocketgames.basecontrol.runtime.ControlRoomLimits controlRoomLimits,int loggingPage,int loggingPages,int displayPage,int displayPages,net.sprocketgames.basecontrol.hardware.display.DisplaySystem.Usage graphics,int displayCapacity,boolean directoryPending) {
    public record Plot(List<net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Summary> charts,
                       net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Chart chart,long from,long to,
                       List<List<net.sprocketgames.basecontrol.core.RecordingPool.Bucket>> series,int inspected,List<HistoryLog.Point> details,String state){
        public Plot(List<net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Summary> charts,net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Chart chart,
                    long from,long to,List<List<net.sprocketgames.basecontrol.core.RecordingPool.Bucket>> series){this(charts,chart,from,to,series,-1,List.of(),"chart_loading");}
    }
    public record Dataset(HistoryLog.Channel key,String name,HistoryLog.Span span,int interval,boolean paused){}
    public record Archive(List<Dataset> datasets,boolean more,int base,int effective,boolean paused,HistoryLog.Retention retention,long fillTicks,boolean selectedStored){}
    public record ProcessRow(String service,String job,double units,double fe,int eighths,String state,boolean detail,UUID target,HistoryLog.Channel source,int entries,int readings,int displays,int deviceRefs){
        boolean expandable(){return !detail && entries>0 && !service.equals("SYSTEM");}
    }
    public record Inspection(UUID id,String role,String block,String blockName,String face,boolean group,List<String> members,
            List<String> bindings,int signal,Boolean gate,String mode,List<String> items,StarterRule.Input input,
            String resource,long value,boolean available,long age) {}
    public record Recording(UUID device,StarterRule.Input input,String resource,int ticks,boolean paused,String name,int readings,String status) {}
    public record Policy(String family,String filter,int rate,int batch,long delivered) {}
    public record Panel(long pos,int width,int height,String name,UUID board,net.sprocketgames.basecontrol.hardware.display.DisplayProfile profile,net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.Picture preview) {}
    public record Device(UUID id, String role, int address, String name, int x, int y, int z,
                         List<StarterRule.Input> inputs, long live,boolean available,boolean routed,String dimension,
                         int pollTicks,String authority,boolean hasPort,int profileSupport,String block,String blockName,String face,boolean group,boolean connected) {
        public Device(UUID id,String role,int address,String name,int x,int y,int z,List<StarterRule.Input> inputs,long live,
                      boolean available,boolean routed,String dimension,int pollTicks,String authority,boolean hasPort,int profileSupport){
            this(id,role,address,name,x,y,z,inputs,live,available,routed,dimension,pollTicks,authority,hasPort,profileSupport,"","","",false,true);
        }
    }
    public record Entry(UUID id, String name, String folder, boolean enabled) {}
}
