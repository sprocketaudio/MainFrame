package net.sprocketgames.mainframe.hardware;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.core.ProgramBook;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.runtime.ControlRoomLimits;

/** Logical OS configuration. The physical computer identity and its devices remain authoritative. */
public final class ComputerConfiguration {
    public static final int MAX_BYTES=24*1024*1024;
    private static final int MAGIC=0x4d464346;
    private static final int VERSION=4;
    private static final int MAX_BINDINGS=65_536;

    private ComputerConfiguration(){}

    public static UUID bindingId(UUID cpu,String path){
        return UUID.nameUUIDFromBytes((cpu+"/"+path).getBytes(StandardCharsets.UTF_8));
    }

    public static byte[] capture(CpuEntity cpu){
        if(!cpu.readable())throw new IllegalArgumentException("Unreadable computer configuration");
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            out.writeInt(MAGIC);out.writeInt(VERSION);
            out.writeLong(cpu.computerId().getMostSignificantBits());
            out.writeLong(cpu.computerId().getLeastSignificantBits());
            out.writeLong(cpu.getBlockPos().asLong());
            out.writeInt(cpu.guideLayout);out.writeInt(cpu.guideOrientation);
            // Older worlds acquire a symbolic key as their devices are discovered. Always include the host itself.
            var paths=new LinkedHashSet<>(cpu.bindingPaths);
            long host=cpu.getBlockPos().asLong();
            for(String prefix:SELF_BINDINGS)paths.add(prefix+host);
            var used=cpu.programs().configuredDevices();
            cpu.controlRoom.collectBindings(used);
            for(var channel:cpu.loggingSettings().schedules().keySet())used.add(channel.device());
            paths.removeIf(path->!used.contains(bindingId(cpu.computerId(),path)));
            if(paths.size()>MAX_BINDINGS)throw new IllegalArgumentException("Too many local bindings");
            out.writeInt(paths.size());
            for(String path:paths)out.writeUTF(path);
            write(out,cpu.configurationBytes(),ProgramBook.MAX_BYTES);
            write(out,cpu.controlRoom.encode().getBytes(StandardCharsets.UTF_8),ControlRoomLimits.LIBRARY_BYTES);
            write(out,cpu.controlRoom.encodeCharts().getBytes(StandardCharsets.UTF_8),ControlRoomLimits.LIBRARY_BYTES);
            write(out,cpu.loggingSettings().settingsCopy(UnaryOperator.identity(),0).bytes(),2*1024*1024);
            var jobs=cpu.mining.settings();
            out.writeInt(jobs.size());
            for(var job:jobs){MiningUpgrade.writeSetting(out,job);out.writeInt(job.stockLimit());}
            MiningUpgrade.writeNotes(out,cpu.mining.upgradeNotes(),true);
        }catch(IOException ex){throw new IllegalArgumentException("Could not encode configuration",ex);}
        if(bytes.size()>MAX_BYTES)throw new IllegalArgumentException("Configuration too large");
        return bytes.toByteArray();
    }
    private static final Set<String> SELF_BINDINGS=Set.of("hardware/cpu/","SYSTEM/","CPU/","OTHER/");

    private record Prepared(ProgramBook programs,ControlRoomLibrary library,HistoryLog logging,MiningService mining,
                            int layout,int orientation,Set<String> bindings){}

    public static void restore(CpuEntity cpu,byte[] bytes){
        restore(cpu,bytes,cpu.ownerId());
    }
    public static void restore(CpuEntity cpu,byte[] bytes,UUID actor){
        if(!AccessPolicy.canUse(cpu.ownerId(),actor) || !CpuLifecycle.structureAllowed(cpu,actor))
            throw new IllegalArgumentException("Computer is unavailable");
        if(bytes==null || bytes.length>MAX_BYTES)throw new IllegalArgumentException("Invalid configuration size");
        Prepared config;
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=MAGIC)throw new IOException("Unknown configuration format");
            int version=in.readInt();
            if(version<1 || version>VERSION)throw new IOException("Unknown configuration version");
            var source=new UUID(in.readLong(),in.readLong());
            long originalPosition=in.readLong();
            int layout=in.readInt(),orientation=in.readInt();
            if(layout<0 || layout>=BoardLayout.values().length || orientation<2 || orientation>5)
                throw new IOException("Invalid guide settings");
            var bindings=new HashMap<UUID,UUID>();
            bindings.put(source,cpu.computerId());
            var paths=new LinkedHashSet<String>();
            int references=count(in,MAX_BINDINGS);
            for(int i=0;i<references;i++){
                String path=in.readUTF();
                if(!validBindingPath(path))throw new IOException("Invalid local binding");
                String mapped=path;
                int separator=path.lastIndexOf('/')+1;
                if(SELF_BINDINGS.contains(path.substring(0,separator)) && path.substring(separator).equals(Long.toString(originalPosition)))
                    mapped=path.substring(0,separator)+cpu.getBlockPos().asLong();
                if(!paths.add(mapped))throw new IOException("Duplicate local binding");
                bindings.put(bindingId(source,path),bindingId(cpu.computerId(),mapped));
            }
            UnaryOperator<UUID> remap=id->id==null?null:bindings.getOrDefault(id,id);
            var book=ProgramBook.decode(read(in,ProgramBook.MAX_BYTES),false).rebound(remap,cpu.programs().revision()+1);
            var boards=new String(read(in,ControlRoomLimits.LIBRARY_BYTES),StandardCharsets.UTF_8);
            var charts=new String(read(in,ControlRoomLimits.LIBRARY_BYTES),StandardCharsets.UTF_8);
            var library=ControlRoomLibrary.fromBackup(boards,charts,cpu.controlRoom,remap);
            var log=HistoryLog.decode(read(in,2*1024*1024));
            if(log.count()!=0)throw new IOException("Unexpected historical data");
            log=log.settingsCopy(remap,cpu.scheduleVersion()+1);
            int targets=count(in,MiningService.MAX_TARGETS);
            var jobs=new ArrayList<MiningService.Setting>(targets);
            for(int i=0;i<targets;i++){
                var setting=MiningUpgrade.readSetting(in,version>=2,version<4);
                int limit=version>=3?in.readInt():0;
                jobs.add(new MiningService.Setting(setting.item(),setting.enabled(),setting.priority(),setting.card(),setting.cap(),setting.conflict(),limit));
            }
            var notes=version>=2?MiningUpgrade.readNotes(in,true,version<4):java.util.List.<MiningUpgrade.Note>of();
            if(in.read()!=-1)throw new IOException("Unexpected trailing configuration");
            config=new Prepared(book,library,log,MiningService.configured(jobs,notes,version==1),layout,orientation,paths);
        }catch(IOException | RuntimeException invalid){throw new IllegalArgumentException("Invalid computer configuration",invalid);}

        var network=AdvancedNetwork.forCpu(cpu);
        if(!actor.equals(cpu.ownerId()))validateActiveBindings(network,config,actor);
        cpu.installConfiguration(config.programs,config.library,config.logging,config.mining,
                config.layout,config.orientation,config.bindings);
        if(network!=null)network.configurationRestored();
    }

    private static void validateActiveBindings(AdvancedNetwork network,Prepared config,UUID actor){
        if(network==null)throw new IllegalArgumentException("Network is unavailable");
        for(var program:config.programs.programs())if(program.enabled()){
            for(var node:program.nodes()){
                if(node.kind()==LogicProgram.Kind.ACTION){
                    var control=network.endpoint(node.device(),false,actor);
                    if(control==null || !control.canAct(actor) || !node.resource().isEmpty() && !(control instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity))throw new IllegalArgumentException("Control is unavailable");
                    if(node.profiles())for(var profile:java.util.List.of(node.onProfile(),node.offProfile())){
                        int required=profile.mode()==net.sprocketgames.mainframe.core.TransferProfile.Mode.ANY?1:2;
                        if(control.profileSupport(actor)<required)throw new IllegalArgumentException("Control profile is unavailable");
                    }
                }else if(node.kind()==LogicProgram.Kind.SENSOR || node.kind()==LogicProgram.Kind.TREND)
                    requireReading(network,actor,new HistoryLog.Channel(node.device(),node.input(),node.resource()));
            }
        }
        for(var channel:config.logging.schedules().keySet())if(!config.logging.paused(channel))requireReading(network,actor,channel);
    }
    private static void requireReading(AdvancedNetwork network,UUID actor,HistoryLog.Channel channel){
        var endpoint=network.endpoint(channel.device(),true,actor);
        if(endpoint==null || !endpoint.measurements(actor).contains(channel.input()))
            throw new IllegalArgumentException("Reading is unavailable");
    }
    private static boolean validBindingPath(String path){
        if(path.length()>80)return false;
        int slash=path.lastIndexOf('/');
        if(slash<1)return false;
        String kind=path.substring(0,slash),key=path.substring(slash+1);
        if(kind.equals("MACHINE"))return UUID.fromString(key).toString().equals(key);
        if(!kind.matches("hardware/[a-z_]+|[A-Z_]+"))return false;
        return Long.toString(Long.parseLong(key)).equals(key);
    }
    private static void write(DataOutputStream out,byte[] bytes,int limit)throws IOException{
        if(bytes.length>limit)throw new IOException("Section too large");
        out.writeInt(bytes.length);out.write(bytes);
    }
    private static byte[] read(DataInputStream in,int limit)throws IOException{
        int size=count(in,Math.min(limit,in.available()));
        var bytes=new byte[size];in.readFully(bytes);
        return bytes;
    }
    private static int count(DataInputStream in,int limit)throws IOException{
        int n=in.readInt();
        if(n<0 || n>limit)throw new IOException("Invalid section size");
        return n;
    }
}
