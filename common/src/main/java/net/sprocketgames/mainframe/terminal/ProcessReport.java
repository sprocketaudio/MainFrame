package net.sprocketgames.mainframe.terminal;

import java.util.*;
import net.sprocketgames.mainframe.core.ComputingResources;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.core.WorkloadScheduler;
import net.sprocketgames.mainframe.hardware.display.DisplaySystem;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.terminal.StationView.ProcessRow;

/** A read-only projection of the scheduler. Only expanded groups send a page of details. */
final class ProcessReport {
    static final List<String> SERVICES=List.of("SYSTEM","POLLING","AUTOMATION","RECORDING","HISTORY","DASHBOARD","DISPLAYS","DELIVERY","MINING","MANUFACTURING","SIMULATION","FRAMEBIT");
    static final List<String> COLUMNS=List.of("name","status","cpu","gpu","ram","vram","power","storage","network");
    static final int PAGE=24;
    enum Filter { ALL, ACTIVE, WAITING }
    record Query(String sort,boolean descending,Filter filter,boolean storage,Map<String,Integer> pages) {
        static Query initial(){return new Query("name",false,Filter.ALL,false,Map.of());}
        String encode(){
            var out=new StringBuilder(sort+","+descending+","+filter+","+storage);
            for(var service:SERVICES)out.append(',').append(pages.getOrDefault(service,-1));
            return out.toString();
        }
        static Query parse(String raw){
            var fields=raw.split(",",-1);
            if(fields.length!=4+SERVICES.size() || !COLUMNS.contains(fields[0]))return initial();
            try{
                var pages=new HashMap<String,Integer>();
                for(int i=0;i<SERVICES.size();i++){
                    int p=Integer.parseInt(fields[i+4]);
                    if(p>=0)pages.put(SERVICES.get(i),Math.min(512,p));
                }
                return new Query(fields[0],Boolean.parseBoolean(fields[1]),Filter.valueOf(fields[2]),Boolean.parseBoolean(fields[3]),Map.copyOf(pages));
            }catch(IllegalArgumentException e){return initial();}
        }
    }
    static int severity(String state){
        return switch(state){
            case "POWER","THERMAL"->5;
            case "CPU","RAM","STORAGE","INPUT"->4;
            case "RUNNING"->3;
            case "DISABLED"->2;
            default->1;
        };
    }
    private static boolean matches(Filter filter,String state){
        return filter==Filter.ALL || (filter==Filter.ACTIVE?state.equals("RUNNING"):severity(state)>=4);
    }
    static Comparator<ProcessRow> comparator(String key){
        return switch(key){
            case "cpu"->Comparator.comparingDouble(ProcessRow::units);
            case "ram"->Comparator.comparingInt(ProcessRow::ramMb);
            case "power"->Comparator.comparingDouble(ProcessRow::fe);
            case "storage"->Comparator.comparingInt(ProcessRow::storageMb);
            case "gpu"->Comparator.comparingInt(ProcessRow::gpuWork);
            case "vram"->Comparator.comparingInt(ProcessRow::vramMb);
            case "network"->Comparator.comparingInt(ProcessRow::deviceRefs);
            case "status"->Comparator.comparingInt(r->severity(r.state()));
            default->Comparator.comparing(ProcessRow::job,String.CASE_INSENSITIVE_ORDER);
        };
    }
    private static final class Group {
        double cpu,fe;
        boolean measured;
        int ram,matching,gpuWork,vram,storage=-1;
        String state="IDLE",reason="";
        final Set<UUID> addresses=new HashSet<>();
        final List<ProcessRow> children=new ArrayList<>();
        void measure(double units,double power,int ramMb){
            if(units>=0){measured=true;cpu+=units;fe+=power;}
            ram+=ramMb;
        }
        void include(String stateCode,String explanation){
            matching++;
            if(severity(stateCode)>severity(state) || matching==1){state=stateCode;reason=explanation;}
        }
    }
    static List<ProcessRow> read(AdvancedNetwork network,UUID actor,Query query,List<DisplaySystem.PanelInfo> panels,HardwareDetails hardware){
        var cpu=network.cpu();
        var pool=query.storage?cpu.recordingPool(actor):null;
        var groups=new LinkedHashMap<String,Group>();
        for(String key:SERVICES)groups.put(key,new Group());
        var logging=groups.get("RECORDING");
        logging.storage=pool==null?-1:pool.count()*ComputingResources.RECORD_MB;
        var mining=groups.get("MINING");
        var simulation=groups.get("SIMULATION");
        if(query.storage)mining.storage=net.sprocketgames.mainframe.hardware.MiningService.occupiedMb(cpu,actor);
        if(hardware!=null){
            for(var card:hardware.cards()){
                mining.gpuWork+=card.miningWork();mining.vram+=card.miningVram();
                simulation.gpuWork+=card.used()-card.miningWork();
            }
        }
        for(var sample:network.processRates()){
            var item=sample.usage();
            boolean spare=item.job().service()==WorkloadScheduler.Service.RECORDING_POOL;
            String key=spare?"RECORDING":item.job().service().name();
            var machine=key.equals("MANUFACTURING") && sample.target()!=null?network.machine(sample.target(),actor):null;
            if(key.equals("MANUFACTURING") && machine==null)continue;
            var group=groups.get(key);
            group.measure(sample.cpuRate(),sample.powerRate(),item.ramMb());
            var channel=sample.channel();
            var endpoint=machine!=null?machine.deviceId():key.equals("POLLING") && channel!=null?channel.device():null;
            boolean address=endpoint!=null && cpu.addressBook().address(endpoint)>0;
            if(address)group.addresses.add(endpoint);
            if(spare)continue;
            String state=switch(item.waiting()){
                case NONE,TURN -> sample.cpuRate()>0 || group.gpuWork>0?"RUNNING":"IDLE";
                default -> item.waiting().name();
            };
            String reason="";
            if(machine!=null){
                var states=new java.util.LinkedHashSet<>(machine.productionStates());
                if(machine.productionPaused())state="DISABLED";
                else if(states.contains("Working"))state="RUNNING";
                else if(states.isEmpty() || states.stream().allMatch(s->s.equals("Batch complete")))state="IDLE";
                else if(states.stream().allMatch(s->s.equals("Paused") || s.equals("Batch complete")))state="DISABLED";
                else if(item.waiting()==WorkloadScheduler.Wait.INPUT || state.equals("IDLE") || state.equals("RUNNING"))state="INPUT";
                if(severity(state)>=4){
                    states.remove("Paused");states.remove("Batch complete");
                    if(state.equals("POWER") || state.equals("THERMAL"))states.remove("Waiting for CPU");
                }
                reason=String.join(" · ",states);
                if(states.isEmpty() && state.equals("IDLE"))reason="No recipes";
            }
            if(!matches(query.filter,state))continue;
            group.include(state,reason);
            if(key.equals("SYSTEM") || key.equals("MINING") || key.equals("SIMULATION") || !query.pages.containsKey(key))continue;
            String name="";
            var id=sample.target();
            if(key.equals("AUTOMATION") && cpu.programs().get(id)!=null)name=cpu.programs().get(id).name();
            else if(key.equals("DASHBOARD") && cpu.controlRoom.get(id)!=null)name=cpu.controlRoom.get(id).name();
            else if(machine!=null)name=machine.displayName(cpu);
            else if(channel!=null)name=network.sourceName(channel.device(),actor);
            group.children.add(new ProcessRow(key,name,sample.cpuRate(),sample.powerRate(),item.ramMb(),state,true,id,channel,0,
                    key.equals("RECORDING") && pool!=null && channel!=null?pool.span(channel).count()*ComputingResources.RECORD_MB:-1,0,0,address?1:-1,reason));
        }
        // Paused recording schedules have no active scheduler account.
        var schedule=cpu.loggingSettings();
        if(matches(query.filter,"DISABLED"))for(var channel:schedule.schedules().keySet())if(schedule.paused(channel)){
            logging.include("DISABLED","");
            if(query.pages.containsKey("RECORDING"))logging.children.add(new ProcessRow("RECORDING",network.sourceName(channel.device(),actor),
                    0,0,0,"DISABLED",true,channel.device(),channel,0,pool==null?-1:pool.span(channel).count()*ComputingResources.RECORD_MB,0,0,-1,""));
        }
        var displays=groups.get("DISPLAYS");
        // Panels and terminals have no dedicated compute charge. Shared dashboard work has its own scheduler account.
        displays.measured=true;
        if(matches(query.filter,"RUNNING")){
            for(var panel:panels){
                displays.include("RUNNING","");
                if(query.pages.containsKey("DISPLAYS")){
                    String name=panel.name();
                    displays.children.add(new ProcessRow("DISPLAYS",name,0,0,0,"RUNNING",true,new UUID(0,panel.panel().asLong()),null,0,-1,0,0,-1,""));
                }
            }
            var terminals=DisplaySystem.assignedTerminals(cpu,actor);
            for(var pos:terminals){
                displays.include("RUNNING","");
                var entity=net.sprocketgames.mainframe.runtime.LoadedWorld.blockEntity((net.minecraft.server.level.ServerLevel)cpu.getLevel(),pos);
                if(!(entity instanceof net.sprocketgames.mainframe.runtime.WiredDevice device))continue;
                boolean addressed=cpu.addressBook().address(device.deviceId())>0 && displays.addresses.add(device.deviceId());
                if(query.pages.containsKey("DISPLAYS")){
                    String name=net.sprocketgames.mainframe.hardware.AssemblyIdentity.deviceName(cpu,"terminal",device.deviceId(),entity.getBlockState().getBlock().getName().getString());
                    displays.children.add(new ProcessRow("DISPLAYS",name,0,0,0,"RUNNING",true,null,null,0,-1,0,0,addressed?1:-1,""));
                }
            }
        }
        if(matches(query.filter,"RUNNING")){
            var watches=groups.get("FRAMEBIT");
            net.sprocketgames.mainframe.watch.Abilities.activeCounts(cpu).forEach((ability,count)->{
                int work=ability.workload()*count,fe=ability.energy()*count;
                watches.measure(work,fe,0);
                watches.include("RUNNING","");
                if(query.pages.containsKey("FRAMEBIT")){
                    String name=ability.title()+(count>1?" × "+count:"");
                    watches.children.add(new ProcessRow("FRAMEBIT",name,work,fe,0,"RUNNING",true,null,null,0,-1,0,0,-1,""));
                }
            });
        }
        var result=new ArrayList<ProcessRow>();
        Comparator<ProcessRow> order=comparator(query.sort);
        if(query.descending)order=order.reversed();
        order=order.thenComparing(ProcessRow::job).thenComparing(r->Objects.toString(r.target(),"")).thenComparing(r->Objects.toString(r.source(),""));
        for(var entry:groups.entrySet()){
            String key=entry.getKey();
            var g=entry.getValue();
            if(g.matching==0 && (query.filter!=Filter.ALL || key.equals("DELIVERY") || key.equals("FRAMEBIT")
                    || key.equals("SIMULATION") && g.gpuWork==0))continue;
            result.add(new ProcessRow(key,"",g.measured?g.cpu:-1,g.measured?g.fe:-1,g.ram,g.state,false,null,null,g.matching,g.storage,g.gpuWork,g.vram,
                    key.equals("POLLING") || key.equals("MANUFACTURING") || key.equals("DISPLAYS")?g.addresses.size():-1,g.reason));
            if(g.children.isEmpty())continue;
            g.children.sort(order);
            int page=Math.min(query.pages.get(key),(g.children.size()-1)/PAGE);
            int first=page*PAGE;
            result.addAll(g.children.subList(first,Math.min(first+PAGE,g.children.size())));
        }
        return List.copyOf(result);
    }
}
