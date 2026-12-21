package net.sprocketgames.mainframe.terminal;

import net.sprocketgames.mainframe.manufacturing.ManufacturingService.Target;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongFunction;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.core.HistoryLog;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.core.LogicProgram.Kind;
import net.sprocketgames.mainframe.core.LogicProgram.Node;
import net.sprocketgames.mainframe.core.LogicProgram.Signal;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.hardware.ControlRoomLibrary;

/** Read-only descriptions of the draft and, when it matches, its last server evaluation. */
final class AutomationPresentation {
    record Value(String label,String text,Signal signal){}
    record Line(String text,DesktopResource icon,List<Value> values){
        Line(String text,DesktopResource icon){this(text,icon,List.of());}
        Line(String text){this(text,null);}
        Line(List<Value> values){
            this(String.join("   ",values.stream().map(v->v.label()+"  "+v.text()).toList()),null,values);
        }
        Line(String key,String value,Signal signal){this(List.of(new Value(ui(key),value,signal)));}
    }
    record Issue(int id,String message,boolean warning){}
    private final StationView view;
    private final Map<Integer,StationView.Device> bindings=new HashMap<>();
    private final Function<StationView.Device,String> name;
    private final Function<StationView.Device,DesktopResource> icon;
    private final LongFunction<String> duration;
    final AutomationGraph graph;
    final boolean live;
    final Map<Integer,List<Line>> cards=new LinkedHashMap<>();
    final Map<Integer,Issue> issues=new LinkedHashMap<>();

    AutomationPresentation(LogicProgram program,StationView view,Collection<StationView.Device> devices,
            Function<StationView.Device,String> name,Function<StationView.Device,DesktopResource> icon,
            LongFunction<String> duration,boolean live,java.util.Set<Integer> bottomOnly){
        this.view=view;this.name=name;this.icon=icon;this.duration=duration;this.live=live;
        graph=new AutomationGraph(program.nodes(),bottomOnly);
        var sensors=new HashMap<UUID,StationView.Device>();
        var outputs=new HashMap<UUID,StationView.Device>();
        for(var d:devices){
            if(d.controllable())outputs.put(d.id(),d);
            if(!d.inputs().isEmpty())sensors.put(d.id(),d);
        }
        var fault=program.validation();
        if(fault.fault()!=LogicProgram.Fault.NONE)
            issues.put(fault.node(),new Issue(fault.node(),fault(fault.fault()),false));
        for(var n:program.nodes()){
            if(n.device()!=null)bindings.put(n.id(),(n.kind()==Kind.ACTION?outputs:sensors).get(n.device()));
            if(n.kind()==Kind.SENSOR || n.kind()==Kind.TREND || n.kind()==Kind.ACTION){
                var d=bindings.get(n.id());
                if(n.device()==null)issues.put(n.id(),new Issue(n.id(),tr("bind"),false));
                else if(d==null || !d.connected())warn(n,"device_missing");
                else if(n.kind()!=Kind.ACTION && !d.inputs().contains(n.input()))warn(n,"unsupported");
                else if(n.profiles() && (d.profileSupport()==0 || d.profileSupport()<2 && filtered(n)))warn(n,"profile_missing");
                else if(n.kind()==Kind.ACTION && !n.resource().isEmpty()){
                    var target=recipe(n);
                    if(target==null || !target.available())warn(n,"recipe_missing");
                }
                else if(!n.resource().isEmpty() && missing(filter(n)))warn(n,"missing_filter");
                else if(n.profiles() && java.util.stream.Stream.concat(n.onProfile().items().stream(),n.offProfile().items().stream())
                        .anyMatch(id->missing(DesktopResource.lookup("item",id))))warn(n,"missing_filter");
            }
            if(n.sources().size()!=n.sockets())issues.putIfAbsent(n.id(),new Issue(n.id(),fault(LogicProgram.Fault.MISSING_INPUT),false));
            if(live && view.signals().get(n.id())==Signal.UNKNOWN)warn(n,"unknown");
            cards.put(n.id(),lines(n));
        }
    }
    static boolean filtered(Node n){
        return n.profiles() && (n.onProfile().mode()!=net.sprocketgames.mainframe.core.TransferProfile.Mode.ANY
                || n.offProfile().mode()!=net.sprocketgames.mainframe.core.TransferProfile.Mode.ANY);
    }
    private void warn(Node n,String message){issues.putIfAbsent(n.id(),new Issue(n.id(),ui(message),true));}
    static String tr(String key,Object... args){return Component.translatable("mainframe.station."+key,args).getString();}
    static String ui(String key,Object... args){return tr("graph."+key,args);}
    static String fault(LogicProgram.Fault fault){return tr("fault."+fault.name().toLowerCase(Locale.ROOT));}
    static String condition(StarterRule.Comparison op){return Component.translatable("gui.mainframe.comparison."+op.ordinal()).getString();}
    static String measurement(StarterRule.Input input){
        // The editor puts units on readings and thresholds. Other apps share the full labels.
        if(input==StarterRule.Input.ITEM_FLOW || input==StarterRule.Input.FLUID_FLOW
                || input==StarterRule.Input.ENERGY_FLOW || input==StarterRule.Input.MEKANISM_CHEMICAL_FLOW)
            return ui(input.name().toLowerCase(Locale.ROOT));
        String label=Component.translatable("gui.mainframe.input."+input.ordinal()).getString();
        int suffix=label.lastIndexOf(" (");
        if(suffix>0 && label.endsWith(")"))label=label.substring(0,suffix);
        return label;
    }
    static boolean missing(DesktopResource resource){return resource==null || resource.id().equals(resource.name());}
    static String resourceName(DesktopResource resource){return missing(resource)?ui("missing_filter"):resource.name();}
    static String title(Kind kind){return tr("node."+kind.name().toLowerCase(Locale.ROOT));}
    static String type(Node n){
        return ui(n.type()==LogicProgram.Type.OUTPUT?"action":n.type()==LogicProgram.Type.BOOLEAN || AutomationGraph.binary(n)?"boolean":"numeric");
    }
    private DesktopResource filter(Node n){return DesktopResource.lookup(DesktopResource.family(n.input()),n.resource());}
    private Target recipe(Node n){
        if(n.resource().isEmpty() || view==null)return null;
        for(var row:view.recipeTargets())if(row.machine().equals(n.device()) && row.key().equals(n.resource()))return row;
        return null;
    }
    static String targetName(Target option){
        if(option==null)return ui("recipe_unavailable");
        if(option.key().isEmpty())return ui("whole_machine");
        var item=DesktopResource.lookup("item",option.item());
        return missing(item)?ui("recipe_unavailable"):item.label();
    }
    private String device(Node n){
        var d=bindings.get(n.id());
        return d!=null?name.apply(d):n.device()==null?tr("bind"):n.bindingName().isBlank()?ui("device_missing"):tr("rebind",n.bindingName());
    }
    private Node source(Node n){return n.sources().isEmpty()?null:graph.nodes.get(n.sources().getFirst());}
    static String units(Node sensor){return units(sensor,0);}
    private static String units(Node sensor,long value){
        if(sensor==null || sensor.device()==null || sensor.input().percentage())return "";
        String unit=ControlRoomLibrary.units(new HistoryLog.Channel(sensor.device(),sensor.input(),sensor.resource()));
        return unit.equals(sensor.input().name()) || unit.isBlank()?"":" "+net.sprocketgames.mainframe.core.NumberText.unit(unit,value);
    }
    private String setting(Node source,long value){
        return source==null?Long.toString(value):source.input().formatSetting(value)+units(source,value);
    }
    String comparison(Node n){
        return condition(n.comparison())+" "+setting(source(n),n.value());
    }
    private String resetPoint(Node n){
        boolean up=n.comparison()==StarterRule.Comparison.AT_LEAST;
        if(n.band()>0 && (up?n.value()<Long.MIN_VALUE+n.band():n.value()>Long.MAX_VALUE-n.band()))return null;
        return setting(source(n),up?n.value()-n.band():n.value()+n.band());
    }
    String reset(Node n){
        boolean up=n.comparison()==StarterRule.Comparison.AT_LEAST;
        String point=resetPoint(n);
        return point==null?ui("held"):ui(n.band()==0?(up?"below":"above"):(up?"at_most":"at_least"),point);
    }
    private String action(Node node,boolean on){
        var d=bindings.get(node.id());
        if(node.profiles()){
            var profile=on?node.onProfile():node.offProfile();
            String gate=tr(profile.open()?"gate_open":"gate_closed");
            return !profile.open() || profile.mode()==net.sprocketgames.mainframe.core.TransferProfile.Mode.ANY?gate:
                    gate+" · "+tr("filter_"+profile.mode().name().toLowerCase(Locale.ROOT))+" ("+profile.items().size()+")";
        }
        if(d==null)return ui("unavailable");
        if(d.machine())return ui(node.resource().isEmpty()?(on?"permit":"pause"):(on?"permit_recipe":"pause_recipe"));
        if(d.group())return ui(on?"group_on":"group_off");
        if(d.hasPort())return tr(on?"gate_open":"gate_closed");
        return ui(on?"on":"off");
    }
    Signal signal(int id){return live?view.signals().getOrDefault(id,Signal.UNKNOWN):Signal.UNKNOWN;}
    private String state(int id){
        if(!live)return ui("no_sample");
        return switch(signal(id)){case ON->ui("true");case OFF->ui("false");case UNKNOWN->ui("unavailable");};
    }
    private String reading(Node n){
        if(!live)return ui("no_sample");
        Long sample=view.readings().get(n.id());
        if(sample==null || signal(n.id())==Signal.UNKNOWN)return ui("unavailable");
        if(AutomationGraph.binary(n))return ui(sample>0?"yes":"no");
        return n.input().format(sample)+units(n,sample);
    }
    private Line inputs(Node n){
        var list=new ArrayList<Value>();
        for(int i=0;i<n.sockets();i++){
            int id=graph.sourceAt(n,i);
            String value=id<0?ui("empty"):state(id);
            list.add(new Value(i==0?"A":"B",value,signal(id)));
        }
        return new Line(list);
    }
    static boolean unbound(Node n){
        return n.device()==null && (n.kind()==Kind.SENSOR || n.kind()==Kind.TREND || n.kind()==Kind.ACTION);
    }
    private List<Line> lines(Node n){
        var lines=new ArrayList<Line>();
        var d=bindings.get(n.id());
        if(n.kind()==Kind.SENSOR || n.kind()==Kind.TREND || n.kind()==Kind.ACTION){
            lines.add(new Line(device(n),d==null?null:icon.apply(d)));
            if(n.device()==null)return lines;
        }
        switch(n.kind()){
            case SENSOR,TREND->{
                lines.add(new Line(measurement(n.input())));
                if(!n.resource().isEmpty()){
                    var r=filter(n);
                    lines.add(new Line(resourceName(r),missing(r)?null:r));
                }else if(n.input().selectable())lines.add(new Line(tr("any_resource")));
                if(n.kind()==Kind.TREND)lines.add(new Line(ui("window",duration.apply(n.value()))));
                lines.add(new Line(n.kind()==Kind.TREND?"change":"reading",reading(n),AutomationGraph.binary(n)?signal(n.id()):null));
            }
            case THRESHOLD->{
                lines.add(new Line(comparison(n)));
                lines.add(new Line(reset(n)));
                lines.add(new Line("result",state(n.id()),signal(n.id())));
            }
            case AND,OR,NOT->{
                lines.add(new Line(ui("op_"+n.kind().name().toLowerCase(Locale.ROOT))));
                lines.add(inputs(n));
                lines.add(new Line("result",state(n.id()),signal(n.id())));
            }
            case DELAY,CLOCK->{
                if(n.kind()==Kind.CLOCK){
                    lines.add(new Line("cycle",duration.apply(n.value()),null));
                    lines.add(new Line("pulse",duration.apply(n.band()),null));
                }else{
                    lines.add(new Line(tr(n.delayOff()?"off_after":"on_after",duration.apply(n.value()))));
                    lines.add(inputs(n));
                }
                Long left=live?view.remaining().get(n.id()):null;
                String result=state(n.id());
                if(left!=null)result=ui("left",state(n.id()),duration.apply(left));
                else if(n.kind()==Kind.DELAY && signal(n.id())!=Signal.UNKNOWN)
                    result=state(n.id())+" · "+ui((signal(n.id())==Signal.ON)!=n.delayOff()?"elapsed":"inactive");
                lines.add(new Line("result",result,signal(n.id())));
            }
            case NOTIFICATION->{
                lines.add(new Line(notificationTitle(n)));
                lines.add(new Line("trigger",state(n.id()),signal(n.id())));
            }
            case ACTION->{
                var target=recipe(n);
                if(n.resource().isEmpty()){
                    lines.add(new Line("true",action(n,true),null));
                    lines.add(new Line("false",action(n,false),null));
                }else lines.add(new Line(targetName(target),target==null?null:DesktopResource.lookup("item",target.item())));
                Signal command=signal(n.id());
                boolean observed=d!=null && d.connected() && d.available() && (n.resource().isEmpty() || target!=null && target.available());
                boolean on=command==Signal.ON;
                boolean active=observed && (target==null?d.live()>0:target.permitted());
                String actual=!observed?ui("unavailable"):target!=null?ui(active?"recipe_allowed":"recipe_paused"):
                        d.hasPort()?ui(active?"gate_open":"gate_closed"):action(n,active);
                var profile=on?n.onProfile():n.offProfile();
                // A gate reports its open state, but cannot confirm which item filter was applied.
                boolean matches=observed && command!=Signal.UNKNOWN && (profile==null?on==active:
                        d.hasPort() && profile.open()==active && (!active || profile.mode()==net.sprocketgames.mainframe.core.TransferProfile.Mode.ANY));
                Signal observedState=!observed?Signal.UNKNOWN:active?Signal.ON:Signal.OFF;
                if(matches)lines.add(new Line("state",actual,observedState));
                else{
                    Signal requested=command==Signal.UNKNOWN || profile==null?command:profile.open()?Signal.ON:Signal.OFF;
                    lines.add(new Line("request",command==Signal.UNKNOWN?state(n.id()):action(n,on),requested));
                    lines.add(new Line("actual",actual,observedState));
                }
            }
        }
        return lines;
    }
    static String severity(LogicProgram.Severity level){return tr("severity."+level.name().toLowerCase(Locale.ROOT));}
    static String notificationTitle(Node n){return n.notification().title().isBlank()?ui("default_title"):n.notification().title();}
    String detail(Node n){
        if(n.notification()!=null)return title(n.kind())+" · "+severity(n.notification().severity())+"\n"+notificationTitle(n)
                +(n.notification().message().isBlank()?"":"\n"+n.notification().message())+"\n"+cards.get(n.id()).getLast().text();
        return title(n.kind())+" · "+type(n)+"\n"+
                String.join("\n",cards.get(n.id()).stream().map(Line::text).toList());
    }
    private String readingLabel(Node n){
        String label=measurement(n.input());
        if(!n.resource().isEmpty())label+=" · "+resourceName(filter(n));
        if(n.kind()==Kind.TREND)label+=" · "+ui("window",duration.apply(n.value()));
        return label;
    }
    String label(int id){
        var n=graph.nodes.get(id);
        if(n==null)return ui("unavailable");
        var lines=cards.get(id);
        String description=switch(n.kind()){
            case SENSOR,TREND->n.device()==null?tr("bind"):device(n)+" · "+readingLabel(n);
            case THRESHOLD->{
                var sensor=source(n);
                yield sensor==null || sensor.device()==null?comparison(n):device(sensor)+" · "+readingLabel(sensor)+" · "+comparison(n);
            }
            case CLOCK->lines.getFirst().text()+" · "+lines.get(1).text();
            default->lines.getFirst().text();
        };
        return title(n.kind())+" · "+description;
    }
    private static String sentencePart(String text){
        if(text.length()<2 || Character.isUpperCase(text.charAt(1)))return text;
        return Character.toLowerCase(text.charAt(0))+text.substring(1);
    }
    private String testDescription(Node test){
        if(test==null || unbound(test))return null;
        if(AutomationGraph.binary(test))
            return ui("when_"+test.input().name().toLowerCase(Locale.ROOT),device(test));
        if(test.kind()!=Kind.THRESHOLD)return null;
        var sensor=source(test);
        if(sensor==null || unbound(sensor) || !test.accepts(sensor))return null;
        String reading=sentencePart(measurement(sensor.input()));
        if(!sensor.resource().isEmpty())reading=ui("filtered_reading",reading,resourceName(filter(sensor)));
        boolean up=test.comparison()==StarterRule.Comparison.AT_LEAST;
        boolean count=switch(sensor.input()){
            case UNREAD_NOTIFICATIONS,UNREAD_INFORMATION,UNREAD_WARNINGS,UNREAD_CRITICAL_ALERTS,ACTIVE_WARNINGS,ACTIVE_CRITICAL_FAULTS,
                    PLAYER_NEARBY,CPU_FREE_ADDRESSES,ACTIVE_CELLS,MANUFACTURING_WORKING,MANUFACTURING_CONFIGURED,
                    MANUFACTURING_PAUSED,MANUFACTURING_INPUT,MANUFACTURING_OUTPUT,SUPPLY_ITEM_COUNT->true;
            default->false;
        };
        if(count && sensor.kind()==Kind.SENSOR)return ui(up?"count_high":"count_low",reading,device(sensor),test.value());
        if(sensor.input()==StarterRule.Input.MINING_STORAGE)reading=ui("signature_storage");
        if(sensor.kind()==Kind.TREND)reading=ui("reading_change",reading,duration.apply(sensor.value()));
        return ui(up?"reading_high":"reading_low",reading,device(sensor),setting(sensor,test.value()));
    }
    private String instruction(Node output,boolean on){
        var target=bindings.get(output.id());
        if(target.machine() && !output.resource().isEmpty())
            return ui(on?"allow_recipe_on":"pause_recipe_on",targetName(recipe(output)),device(output));
        if(target.machine())return on?ui("allow_jobs",device(output)):ui("pause");
        if(target.hasPort() || output.profiles()){
            var profile=on?output.onProfile():output.offProfile();
            String key=profile==null?(on?"allow":"stop"):!profile.open()?"stop":switch(profile.mode()){
                case ANY->"allow";
                case ALLOW->"allow_only";
                case BLOCK->"block_selected";
            };
            return ui("transfer_"+key,device(output));
        }
        return on?ui("activate",device(output)):ui("switch_off");
    }
    // Fold only a single logic step. Nested conditions and independent reset margins
    // keep their wiring summary so the order of evaluation stays unambiguous.
    private String logicDescription(Node trigger){
        if(trigger.sources().size()!=trigger.sockets())return null;
        var conditions=new ArrayList<String>();
        for(int id:trigger.sources()){
            var node=graph.nodes.get(id);
            if(node==null || !trigger.accepts(node) || node.kind()==Kind.THRESHOLD && node.band()>0)return null;
            String condition=testDescription(node);
            if(condition==null)return null;
            conditions.add(condition);
        }
        return ui("logic_"+trigger.kind().name().toLowerCase(Locale.ROOT),conditions.toArray());
    }
    private String simpleRule(Node output,Node trigger){
        if(output.notification()!=null){
            String verb=ui("notify_"+output.notification().severity().name().toLowerCase(Locale.ROOT),notificationTitle(output));
            if(trigger.kind()==Kind.DELAY && !trigger.delayOff()){
                var input=source(trigger);
                String description=input==null?null:testDescription(input);
                if(description!=null)return ui("notify_delayed",verb,description,duration.apply(trigger.value()));
            }
            String condition=switch(trigger.kind()){
                case AND,OR,NOT->logicDescription(trigger);
                case CLOCK->ui("timer_condition",duration.apply(trigger.value()));
                case DELAY->ui("delay_condition",duration.apply(trigger.value()),trigger.delayOff()?ui("delay_release"):ui("delay_start"));
                default->testDescription(trigger);
            };
            return ui("rule",verb,condition==null?ui("trigger_true"):condition);
        }
        if(bindings.get(output.id())==null)return null;
        String on=instruction(output,true),off=instruction(output,false);
        if(trigger.kind()==Kind.DELAY){
            var input=source(trigger);
            if(input==null || input.kind()==Kind.THRESHOLD && input.band()>0)return null;
            String test=testDescription(input);
            if(test==null)return null;
            String wait=duration.apply(trigger.value());
            return trigger.delayOff()?ui("delayed_off",on,test,wait,sentencePart(off)):
                    ui("delayed_on",test,wait,sentencePart(on),sentencePart(off));
        }
        if(trigger.kind()==Kind.CLOCK){
            if(trigger.band()<1 || trigger.band()>trigger.value())return null;
            if(trigger.band()==trigger.value())return ui("always",on);
            return ui("timed_rule",on,duration.apply(trigger.band()),duration.apply(trigger.value()),sentencePart(off));
        }
        String condition=switch(trigger.kind()){
            case AND,OR,NOT->logicDescription(trigger);
            default->testDescription(trigger);
        };
        if(condition==null)return null;
        String start=ui("rule",on,condition);
        if(trigger.kind()==Kind.THRESHOLD && trigger.band()>0){
            String point=resetPoint(trigger);
            return start+" "+(point==null?ui("held"):ui("release_point",off,point));
        }
        return start+" "+ui("otherwise",sentencePart(off));
    }
    List<String> overview(){
        var list=new ArrayList<String>();
        boolean structured=false;
        for(var n:graph.nodes.values())if(n.type()==LogicProgram.Type.OUTPUT){
            var trigger=source(n);
            if(trigger==null || unbound(n) || !n.accepts(trigger) || unbound(trigger))continue;
            if(trigger.kind()==Kind.THRESHOLD){
                var reading=source(trigger);
                if(reading==null || unbound(reading) || !trigger.accepts(reading))continue;
            }
            String rule=simpleRule(n,trigger);
            if(rule!=null)list.add(rule);
            else{
                structured=true;
                list.add(ui("route",label(trigger.id()),device(n),action(n,true),action(n,false)));
            }
        }
        if(structured)for(var n:graph.nodes.values()){
            if(n.type()==LogicProgram.Type.OUTPUT || n.kind()==Kind.THRESHOLD || n.sources().isEmpty())continue;
            String sources=String.join(", ",n.sources().stream().map(this::label).toList());
            list.add(label(n.id())+" ← "+sources);
        }
        return list;
    }
}
