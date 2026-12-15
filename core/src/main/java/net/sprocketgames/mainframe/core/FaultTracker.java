package net.sprocketgames.mainframe.core;

import java.util.*;
import java.util.function.Consumer;
import static net.sprocketgames.mainframe.core.LogicProgram.Severity;
import static net.sprocketgames.mainframe.core.LogicProgram.Signal;

/** One computer's observations. Only confirmed transitions are saved, independently of its inbox. */
public final class FaultTracker {
    public enum Issue {
        CPU_HEAT(100), GPU_HEAT(100), GPU_POWER(100), POWER(100), BATTERY(60),
        RAM(80), CPU(160), GRAPHICS(100), VRAM(100), STORAGE(100), RECORDING(100),
        NETWORK(100), ADDRESSES(100), ASSEMBLY(80), DISPLAY(100),
        OUTPUT(160), INPUT(300), REAGENT(300), CALIBRATION(160), ATTACHMENT(160),
        FIELD(100), RECIPE(120), ACCESS(100), SIGNATURE(300), PROCESSOR(100),
        SENSOR(100), ACTUATOR(100), FUEL(100), CONDENSING(40), EMPTY(100), CIRCULATION(100);
        final int delay;
        Issue(int delay){this.delay=delay;}
    }
    public record Event(UUID target,String code,Severity severity,String name,String detail) {}
    public record Contact(String kind,String name,boolean armed,String assembly) {}
    public record Saved(Map<UUID,Map<String,Integer>> active,Map<UUID,Contact> contacts,
                        Map<UUID,Set<UUID>> triggered,boolean formed){}
    private static final class Window {
        int level;
        long since;
        Window(int level,long since){this.level=level;this.since=since;}
    }
    private final Map<UUID,Map<String,Integer>> active=new HashMap<>();
    private final Map<UUID,Map<String,Window>> pending=new HashMap<>();
    private final Map<UUID,Contact> contacts=new HashMap<>();
    private final Map<UUID,Long> lost=new HashMap<>();
    private final Map<UUID,Set<UUID>> triggered=new HashMap<>();
    private final Runnable changed;
    private int warnings=-1,critical;

    // Multiple Sensors can observe the same assembly. Count the incident once,
    // including during the interval between their individual polling ticks.
    public int count(Severity severity){
        if(warnings<0){
            record Incident(Object source,String key){}
            var incidents=new HashMap<Incident,Integer>();
            active.forEach((device,states)->{
                var contact=contacts.get(device);
                Object source=contact!=null && contact.assembly!=null?contact.assembly:device;
                states.forEach((key,level)->incidents.merge(new Incident(source,key),level,Math::max));
            });
            warnings=critical=0;
            for(var level:incidents.values())if(level>=2)critical++;else if(level==1)warnings++;
        }
        return severity==Severity.WARNING?warnings:severity==Severity.CRITICAL?critical:0;
    }
    private boolean formed;
    public FaultTracker(Runnable changed){this.changed=changed;}
    public Saved save(){return new Saved(active,contacts,triggered,formed);}
    public void restore(Saved saved){
        warnings=-1;active.clear();contacts.clear();triggered.clear();lost.clear();pending.clear();formed=false;
        if(saved==null)return;
        if(saved.active.size()>4097+ProgramBook.MAX_PROGRAMS || saved.contacts.size()>4096 || saved.triggered.size()>ProgramBook.MAX_PROGRAMS)
            throw new IllegalArgumentException("Invalid monitoring data");
        saved.active.forEach((id,values)->active.put(id,new HashMap<>(values)));
        saved.triggered.forEach((id,values)->triggered.put(id,new HashSet<>(values)));
        contacts.putAll(saved.contacts);formed=saved.formed;
    }
    public boolean formed(){return formed;}
    public void commissioned(){if(!formed){formed=true;changed.run();}}
    public void contact(UUID id,String role,String name){
        contact(id,role,name,null);
    }
    private void contact(UUID id,String role,String name,String assembly){
        lost.remove(id);
        var old=contacts.get(id);
        boolean same=old!=null && old.kind.equals(role) && Objects.equals(old.assembly,assembly);
        if(same && old.name.equals(name))return;
        if(old!=null && !same){
            warnings=-1;active.remove(id);
            pending.remove(id);
        }
        if(old==null && contacts.size()>=4096)return;
        contacts.put(id,new Contact(role,name,same && old.armed,assembly));changed.run();
    }
    public void sensor(UUID id,String name,StarterRule.Input input,StarterRule.Reading sample,long now,Consumer<Event> report){
        sensor(id,name,input,sample,now,report,null);
    }
    public void sensor(UUID id,String name,StarterRule.Input input,StarterRule.Reading sample,long now,Consumer<Event> report,String assembly){
        String role=input==null?"sensor":"sensor."+input.name();
        var before=contacts.get(id);
        // A temporarily broken formation cannot identify itself. Keep its incident
        // until the same measurement returns or a different machine is confirmed.
        if(before!=null && before.kind.equals(role) && assembly==null && (sample==null || !sample.available()))
            assembly=before.assembly;
        contact(id,role,name,assembly);
        var observation=inspect(id,name,now,report);
        if(input!=null && (sample==null || !sample.available())){
            // Loss of visibility gives no evidence that a fuel or flow fault has cleared.
            var windows=pending.get(id);
            if(windows!=null)windows.keySet().removeIf(key->!key.equals("SENSOR"));
            observation.warn(Issue.SENSOR);
            return;
        }
        try(var frame=observation){
            if(input==null || input.automaticFault()==null)return;
            if(input.automaticFault()==Issue.CONDENSING){
                if(sample.value()>0)frame.warn(Issue.CONDENSING);
            }else if(sample.value()>0){
                var contact=contacts.get(id);
                if(contact!=null && !contact.armed){contacts.put(id,new Contact(role,name,true,assembly));changed.run();}
            }else if(contacts.get(id)!=null && contacts.get(id).armed)frame.warn(input.automaticFault());
        }
    }
    // Each Sensor retains its own selection, navigation target and recovery timer.
    // Only the first confirmed report for an assembly and cause reaches the inbox.
    private boolean alreadyReported(UUID source,String key){
        var contact=contacts.get(source);
        if(contact==null || contact.assembly==null)return false;
        for(var entry:active.entrySet()){
            if(entry.getKey().equals(source) || !entry.getValue().containsKey(key))continue;
            var other=contacts.get(entry.getKey());
            if(other!=null && contact.assembly.equals(other.assembly))return true;
        }
        return false;
    }
    /** Only a previous, authorised contact can be lost. A whole network outage is one incident. */
    public void reconcile(Set<UUID> present,long now,Consumer<Event> report){
        int missing=0;
        Event first=null;
        for(var it=contacts.entrySet().iterator();it.hasNext();){
            var entry=it.next();var id=entry.getKey();
            if(present.contains(id)){lost.remove(id);continue;}
            pending.remove(id);
            if(now-lost.computeIfAbsent(id,k->now)<200)continue;
            if(first==null)first=new Event(id,"disconnected",Severity.WARNING,entry.getValue().name,"");
            missing++;
            warnings=-1;active.remove(id);lost.remove(id);it.remove();
        }
        if(first!=null){
            changed.run();
            report.accept(missing==1?first:new Event(null,"devices_lost",Severity.WARNING,"",Integer.toString(missing)));
        }
    }
    public boolean hasContacts(){return !contacts.isEmpty();}
    public void interrupted(UUID computer,boolean powered){
        if(!powered)pending.clear();
        else pending.keySet().removeIf(id->!id.equals(computer));
        lost.clear();
    }
    public Frame inspect(UUID source,String name,long now,Consumer<Event> report){
        return new Frame(source,name,now,report);
    }
    public final class Frame implements AutoCloseable {
        private final UUID source;
        private final String name;
        private final long now;
        private final Consumer<Event> report;
        private final Set<String> seen=new HashSet<>();
        private Frame(UUID source,String name,long now,Consumer<Event> report){
            this.source=source;this.name=name;this.now=now;this.report=report;
        }
        public void warn(Issue issue){warn(issue,"");}
        public void warn(Issue issue,String detail){observe(issue.name(),issue.name(),1,issue.delay,detail);}
        public void critical(Issue issue,String code){observe(issue.name(),code,2,0,"");}
        public void observe(String key,String code,int level,int delay,String detail){
            if(!seen.add(key))return;
            var states=active.get(source);
            int prior=states==null?0:states.getOrDefault(key,0);
            var windows=pending.get(source);
            if(level==prior || prior>level && level>0){
                if(windows!=null)windows.remove(key);
                return;
            }
            if(delay>0){
                if(windows==null){windows=new HashMap<>();pending.put(source,windows);}
                var w=windows.get(key);
                if(w==null || w.level!=level || now<w.since){windows.put(key,new Window(level,now));return;}
                if(now-w.since<delay)return;
            }
            if(windows!=null)windows.remove(key);
            warnings=-1;
            if(level==0){
                states.remove(key);
                if(states.isEmpty())active.remove(source);
                if(prior>=2 && (key.equals("CPU_HEAT") || key.equals("POWER") || key.startsWith("gpu:") || key.equals("ASSEMBLY")))
                    report.accept(new Event(source,"recovered",Severity.INFORMATION,name,key.startsWith("gpu:")?"GPU_HEAT":key));
            }else{
                active.computeIfAbsent(source,k->new HashMap<>()).put(key,level);
                if(!alreadyReported(source,key))
                    report.accept(new Event(source,code.toLowerCase(Locale.ROOT),level>=2?Severity.CRITICAL:Severity.WARNING,name,detail));
            }
            changed.run();
        }
        public void battery(long stored,long capacity,boolean discharging){
            if(capacity<=0)return;
            double percent=100.0*stored/capacity;
            if(!discharging){
                if(percent<25 && active.getOrDefault(source,Map.of()).containsKey("BATTERY"))warn(Issue.BATTERY);
                return;
            }
            if(stored==0)observe("BATTERY","depleted",3,0,"");
            else if(percent<=5)observe("BATTERY","critical_battery",2,20,"");
            else if(percent<=20)warn(Issue.BATTERY);
            else if(percent<25 && active.getOrDefault(source,Map.of()).containsKey("BATTERY"))warn(Issue.BATTERY);
        }
        public void close(){
            var windows=pending.get(source);
            if(windows!=null){
                windows.entrySet().removeIf(e->e.getValue().level>0 && !seen.contains(e.getKey()));
                if(windows.isEmpty())pending.remove(source);
            }
            var states=active.get(source);
            if(states!=null)for(String key:List.copyOf(states.keySet()))
                if(!seen.contains(key))observe(key,"",0,80,"");
        }
    }
    /** Called only for completed live scheduler evaluations. Unknown inputs never rearm an alarm. */
    public void evaluated(LogicProgram program,LogicProgram.Evaluation result,Consumer<LogicProgram.Notification> post){
        if(!program.enabled())return;
        var held=triggered.get(program.id());
        for(var node:program.nodes()){
            var alert=node.notification();
            if(alert==null)continue;
            var signal=result.signals().getOrDefault(node.id(),Signal.UNKNOWN);
            if(signal==Signal.ON){
                if(held==null)held=triggered.computeIfAbsent(program.id(),key->new HashSet<>());
                if(held.add(alert.id())){changed.run();post.accept(alert);}
            }else if(signal==Signal.OFF && held!=null && held.contains(alert.id())){
                // A restarted on-delay can be counting an already reported True input again.
                if(program.pendingDelay(node,result))continue;
                held.remove(alert.id());changed.run();
            }
        }
        if(held!=null && held.isEmpty())triggered.remove(program.id());
    }
    public void retain(ProgramBook book){
        if(active.entrySet().removeIf(entry->{
            if(!entry.getValue().containsKey("admission"))return false;
            var program=book.get(entry.getKey());
            return program==null || program.enabled();
        })){warnings=-1;changed.run();}
        for(var it=triggered.entrySet().iterator();it.hasNext();){
            var entry=it.next();
            var graph=book.get(entry.getKey());
            var ids=new HashSet<UUID>();
            if(graph!=null)for(var node:graph.nodes())if(node.notification()!=null)ids.add(node.notification().id());
            if(entry.getValue().retainAll(ids))changed.run();
            if(entry.getValue().isEmpty())it.remove();
        }
    }

    public static Issue manufacturing(String state){
        if(state==null)return null;
        return switch(state){
            case "Output full","output_full" -> Issue.OUTPUT;
            case "Missing input" -> Issue.INPUT;
            case "Waiting for reagent","reagent" -> Issue.REAGENT;
            case "calibration" -> Issue.CALIBRATION;
            case "Waiting for attachments","attachments","incompatible","Incompatible mode" -> Issue.ATTACHMENT;
            case "field_power" -> Issue.FIELD;
            case "Recipe unavailable" -> Issue.RECIPE;
            case "Waiting for RAM","ram" -> Issue.RAM;
            case "gpu_card","gpu_processor" -> Issue.GRAPHICS;
            case "gpu_capacity","gpu_memory" -> Issue.VRAM;
            case "access" -> Issue.ACCESS;
            case "no_storage" -> Issue.STORAGE;
            case "no_data" -> Issue.SIGNATURE;
            default -> state.startsWith("Requires ")?Issue.PROCESSOR:null;
        };
    }
}
