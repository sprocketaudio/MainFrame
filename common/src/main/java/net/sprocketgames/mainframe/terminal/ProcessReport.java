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
    static final List<String> SERVICES=List.of("SYSTEM","POLLING","AUTOMATION","RECORDING","HISTORY","DASHBOARD","DISPLAYS","DELIVERY","GPU");
    static final List<String> COLUMNS=List.of("name","status","cpu","ram","power","storage","graphics","network");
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
            case "storage"->Comparator.comparingInt(ProcessRow::readings);
            case "graphics"->Comparator.comparingInt(ProcessRow::displays);
            case "network"->Comparator.comparingInt(ProcessRow::deviceRefs);
            case "status"->Comparator.comparingInt(r->severity(r.state()));
            default->Comparator.comparing(ProcessRow::job,String.CASE_INSENSITIVE_ORDER);
        };
    }
    private static final class Group {
        double cpu,fe;
        boolean measured;
        int ram,matching,graphics=-1,storage=-1;
        String state="IDLE";
        final Set<UUID> addresses=new HashSet<>();
        final List<ProcessRow> children=new ArrayList<>();
        void measure(double units,double power,int ramMb){
            if(units>=0){measured=true;cpu+=units;fe+=power;}
            ram+=ramMb;
        }
        void include(String reason){
            matching++;
            if(severity(reason)>severity(state))state=reason;
        }
    }
    static List<ProcessRow> read(AdvancedNetwork network,UUID actor,Query query,List<DisplaySystem.PanelInfo> panels,HardwareDetails hardware){
        var cpu=network.cpu();
        var pool=query.storage?cpu.recordingPool(actor):null;
        var groups=new LinkedHashMap<String,Group>();
        for(String key:SERVICES)groups.put(key,new Group());
        var logging=groups.get("RECORDING");
        logging.storage=pool==null?-1:pool.count();
        for(var sample:network.processRates()){
            var item=sample.usage();
            boolean spare=item.job().service()==WorkloadScheduler.Service.RECORDING_POOL;
            String key=spare?"RECORDING":item.job().service().name();
            var group=groups.get(key);
            group.measure(sample.cpuRate(),sample.powerRate(),item.ramMb());
            var channel=sample.channel();
            boolean address=key.equals("POLLING") && channel!=null && cpu.addressBook().address(channel.device())>0;
            if(address)group.addresses.add(channel.device());
            if(spare)continue;
            String state=switch(item.waiting()){
                case NONE,TURN -> sample.cpuRate()>0?"RUNNING":"IDLE";
                default -> item.waiting().name();
            };
            if(!matches(query.filter,state))continue;
            group.include(state);
            if(key.equals("SYSTEM") || !query.pages.containsKey(key))continue;
            String name="";
            var id=sample.target();
            if(key.equals("AUTOMATION") && cpu.programs().get(id)!=null)name=cpu.programs().get(id).name();
            else if(key.equals("DASHBOARD") && cpu.controlRoom.get(id)!=null)name=cpu.controlRoom.get(id).name();
            else if(channel!=null)name=cpu.programs().name(channel.device());
            group.children.add(new ProcessRow(key,name,sample.cpuRate(),sample.powerRate(),item.ramMb(),state,true,id,channel,0,
                    key.equals("RECORDING") && pool!=null && channel!=null?pool.span(channel).count():-1,-1,address?1:-1));
        }
        // Paused recording schedules have no active scheduler account.
        var schedule=cpu.loggingSettings();
        if(matches(query.filter,"DISABLED"))for(var channel:schedule.schedules().keySet())if(schedule.paused(channel)){
            logging.include("DISABLED");
            if(query.pages.containsKey("RECORDING"))logging.children.add(new ProcessRow("RECORDING",cpu.programs().name(channel.device()),
                    0,0,0,"DISABLED",true,channel.device(),channel,0,pool==null?-1:pool.span(channel).count(),-1,-1));
        }
        if (hardware!=null) {
            var gpu=groups.get("GPU");
            for (var card:hardware.cards()) {
                if (card.processors()==0) continue;
                String state=card.trip()?"THERMAL":card.used()>0?"RUNNING":"IDLE";
                if (!matches(query.filter,state)) continue;
                gpu.include(state);
                gpu.measure(0,card.used(),0);
                if (query.pages.containsKey("GPU")) {
                    String name=card.x()+", "+card.y()+", "+card.z()+" · "+ComputingResources.gpu(card.used())+" / "+ComputingResources.gpu(card.effective());
                    gpu.children.add(new ProcessRow("GPU",name,0,card.used(),0,state,true,null,null,0,-1,-1,-1));
                }
            }
        }
        var displays=groups.get("DISPLAYS");
        displays.graphics=hardware!=null && hardware.displays().ready()?hardware.displays().assigned():-1;
        if(matches(query.filter,"RUNNING")){
            for(var panel:panels){
                displays.include("RUNNING");
                if(query.pages.containsKey("DISPLAYS")){
                    String name=panel.profile().name();
                    displays.children.add(new ProcessRow("DISPLAYS",name,-1,-1,0,"RUNNING",true,new UUID(0,panel.panel().asLong()),null,0,-1,1,-1));
                }
            }
            var terminals=DisplaySystem.assignedTerminals(cpu,actor);
            for(var pos:terminals){
                displays.include("RUNNING");
                if(query.pages.containsKey("DISPLAYS")){
                    String location=terminals.size()>1?pos.toShortString():"";
                    displays.children.add(new ProcessRow("DISPLAYS",location,-1,-1,0,"RUNNING",true,null,null,0,-1,1,-1));
                }
            }
        }
        var result=new ArrayList<ProcessRow>();
        Comparator<ProcessRow> order=comparator(query.sort);
        if(query.descending)order=order.reversed();
        order=order.thenComparing(ProcessRow::job).thenComparing(r->Objects.toString(r.target(),"")).thenComparing(r->Objects.toString(r.source(),""));
        for(var entry:groups.entrySet()){
            String key=entry.getKey();
            var g=entry.getValue();
            if(g.matching==0 && (query.filter!=Filter.ALL || key.equals("DELIVERY") || key.equals("GPU")))continue;
            result.add(new ProcessRow(key,"",g.measured?g.cpu:-1,g.measured?g.fe:-1,g.ram,g.state,false,null,null,g.matching,g.storage,g.graphics,
                    key.equals("POLLING")?g.addresses.size():-1));
            if(g.children.isEmpty())continue;
            g.children.sort(order);
            int page=Math.min(query.pages.get(key),(g.children.size()-1)/PAGE);
            int first=page*PAGE;
            result.addAll(g.children.subList(first,Math.min(first+PAGE,g.children.size())));
        }
        return List.copyOf(result);
    }
}
