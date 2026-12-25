package net.sprocketgames.mainframe.manufacturing;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.sprocketgames.mainframe.core.OrderPlan;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.terminal.StationRoom;
import net.sprocketgames.mainframe.wear.OrderPins;

/** Computer-owned instructions. Physical machines own inventory, paid work and completion receipts. */
public final class Orders {
    public static final String DEFAULT_PAGE="new";
    public record Command(String action,String id,String value,int number){}
    public record Frame(List<Entry> entries,int total,int offset,Detail detail,int categories,int activeCount,int catalogueFingerprint){
        public Frame(List<Entry> entries,int total,int offset,Detail detail,int categories,int activeCount){
            this(entries,total,offset,detail,categories,activeCount,0);
        }
    }
    public record CpuRequirement(String item,int required,int installed){}
    public record Entry(String id,String item,String machine,int quantity,int percent,String status,CpuRequirement cpu,long number){
        Entry(String id,String item,String machine,int quantity,int percent,String status,CpuRequirement cpu){
            this(id,item,machine,quantity,percent,status,cpu,0);
        }
    }
    public record Detail(String id,String item,int quantity,int completed,int percent,String status,int seconds,
                         List<Job> jobs,boolean paused,boolean pinned,long number){
        public Detail(String id,String item,int quantity,int completed,int percent,String status,int seconds,
                      List<Job> jobs,boolean paused,boolean pinned){
            this(id,item,quantity,completed,percent,status,seconds,jobs,paused,pinned,0);
        }
        public CpuRequirement cpu(){
            return jobs.stream().map(Job::cpu).filter(Objects::nonNull)
                    .max(Comparator.comparingInt(CpuRequirement::required)).orElse(null);
        }
    }
    public record Job(String item,String recipe,String machine,String name,long pos,int required,int produced,int completed,
                      int work,String status,List<String> attachments,List<Need> needs,List<Option> routes,List<Option> machines,
                      String dimension,boolean remembered,CpuRequirement cpu){}
    public record Need(String item,int required,String source,String from,List<String> alternatives){}
    public record Option(String id,String label,String hint,int inputs,int outputs,boolean manualOnly){
        public Option(String id,String label,String hint){this(id,label,hint,0,0,false);}
    }

    public static final class Session {
        String page=DEFAULT_PAGE,id="",filter="",search="";
        ProductFilter products=ProductFilter.ALL;
        int quantity=1,offset;
        final Map<String,String> machines=new HashMap<>(),routes=new HashMap<>();
        private List<ProductionCatalogue.Row> last;
        private Set<ProductionCatalogue.Row> allowed;
        private Ticket preview;
        Set<ProductionCatalogue.Row> visible(List<ProductionCatalogue.Row> rows){
            if(last!=rows){
                last=rows;
                allowed=rows.stream().filter(r->MachineKind.isFabrication(r.machine())).collect(java.util.stream.Collectors.toUnmodifiableSet());
            }
            return allowed;
        }
        void select(String target){
            machines.clear();routes.clear();
            quantity=1;id=target;preview=null;
        }
    }

    private static final Gson JSON=new Gson();
    private static final int MAX_JOBS=512;
    private static final class Part {
        UUID job=UUID.randomUUID(),signature;
        String item,key,machine;
        List<String> inputs;
        Set<String> dependencies;
        int required,total,done;
        boolean issued;
        transient String status;
        transient List<MachineOrders.Need> supplies;
        List<MachineOrders.Need> supplies(OrderFactory.Recipe recipe){
            // Only called after signature validation. Quantities never depend on live stock.
            if(supplies==null){
                var row=recipe.row();
                int batches=total/row.outputs();
                var needs=new ArrayList<MachineOrders.Need>(inputs.size());
                for(int i=0;i<inputs.size();i++)needs.add(new MachineOrders.Need(inputs.get(i),
                        Math.multiplyExact(row.ingredients().get(i).count(),batches)));
                supplies=List.copyOf(needs);
            }
            return supplies;
        }
        Part(OrderPlan.Step step,OrderFactory.Recipe recipe){
            item=step.item;key=recipe.key();signature=recipe.signature();
            inputs=step.route.inputs().stream().map(OrderPlan.Input::item).toList();
            machine=step.route.machine();dependencies=step.dependencies;
            required=step.requested;total=step.total;
        }
        boolean complete(){return done>=total;}
    }
    private static final class Ticket {
        long number;
        UUID id=UUID.randomUUID(),creator;
        String item;
        int quantity;
        List<Part> parts=new ArrayList<>();
        boolean paused;
        Part part(String item){
            for(var part:parts)if(part.item.equals(item))return part;
            return null;
        }
        int percent(){
            if(parts.isEmpty())return 0;
            double steps=0;
            for(var part:parts){
                if(part.complete())steps++;
                else if(part.total>0)steps+=(double)part.done/part.total;
            }
            return (int)Math.floor(100*steps/parts.size());
        }
        boolean same(Ticket other){
            if(other==null || !item.equals(other.item) || quantity!=other.quantity || parts.size()!=other.parts.size())return false;
            for(int i=0;i<parts.size();i++){
                var a=parts.get(i);var b=other.parts.get(i);
                if(!a.signature.equals(b.signature) || !a.machine.equals(b.machine) || a.required!=b.required ||
                        !a.inputs.equals(b.inputs) || !a.dependencies.equals(b.dependencies))return false;
            }
            return true;
        }
        String status(){
            if(paused)return "paused";
            String result="complete";
            for(var part:parts)if(!part.complete()){
                String s=part.status==null?"queued":part.status;
                if(s.equals("processing"))return s;
                if(result.equals("complete") || result.equals("queued"))result=s;
            }
            return result;
        }
    }
    private record State(List<Ticket> pending,List<Ticket> history,Map<String,String> preferences,long lastNumber){
        State(List<Ticket> pending,List<Ticket> history){this(pending,history,new HashMap<>(),0);}
        State{if(preferences==null)preferences=new HashMap<>();}
    }
    String preference(String item){return state.preferences.get(item);}
    private State state=new State(new ArrayList<>(),new ArrayList<>());
    private byte[] unreadable;
    private final Set<UUID> assigned=new LinkedHashSet<>();
    public boolean empty(){return unreadable==null && state.pending.isEmpty() && state.history.isEmpty() && state.preferences.isEmpty();}
    public byte[] save(){return unreadable!=null?unreadable:JSON.toJson(state).getBytes(StandardCharsets.UTF_8);}
    public void load(byte[] bytes){
        unreadable=null;
        state=new State(new ArrayList<>(),new ArrayList<>());
        assigned.clear();
        if(bytes.length==0)return;
        try{
            var loaded=JSON.fromJson(new String(bytes,StandardCharsets.UTF_8),State.class);
            if(loaded.pending.size()>MAX_JOBS || loaded.history.size()>10)throw new IllegalArgumentException();
            var ids=new HashSet<UUID>();
            for(var ticket:loaded.pending){
                if(ticket.parts.isEmpty() || ticket.part(ticket.item)==null)throw new IllegalArgumentException();
                for(var part:ticket.parts){
                    UUID.fromString(part.machine);
                    if(part.job==null || !ids.add(part.job) || ids.size()>MAX_JOBS || part.done<0 || part.done>part.total ||
                            part.required<=0 || part.total<part.required || part.signature==null || part.inputs==null ||
                            part.dependencies==null)throw new IllegalArgumentException();
                }
            }
            // Old processing routes have distinct stage prefixes. Never replan them as
            // a different recipe, and leave unrelated tickets and paid work intact.
            loaded.pending.removeIf(Orders::retireProcessing);
            loaded.preferences.values().removeIf(Orders::processingRoute);
            long last=loaded.lastNumber;
            var tickets=new ArrayList<>(loaded.history.reversed());
            tickets.addAll(loaded.pending);
            for(var ticket:tickets)last=Math.max(last,ticket.number);
            for(var ticket:tickets)if(ticket.number<=0)ticket.number=++last;
            state=new State(loaded.pending,loaded.history,loaded.preferences,last);
            index();
        }catch(RuntimeException invalid){
            unreadable=bytes;
            LogUtils.getLogger().error("Cannot read manufacturing orders. Preserving the saved orders.",invalid);
        }
    }
    private static boolean processingRoute(String key){
        return key!=null && (key.startsWith("standard|") || key.startsWith("precision|") || key.startsWith("assisted|"));
    }
    private static boolean retireProcessing(Ticket ticket){
        if(processingRoute(ticket.part(ticket.item).key))return true;
        if(!ticket.parts.removeIf(part->processingRoute(part.key)))return false;
        // A former intermediate is now supplied by the player. Retain its ingredient
        // count on the consuming job, but no longer point at a producing machine.
        var remaining=new HashSet<String>();
        for(var part:ticket.parts)remaining.add(part.item);
        for(var part:ticket.parts)part.dependencies.retainAll(remaining);
        return false;
    }
    private void index(){
        assigned.clear();
        for(var ticket:state.pending)for(var part:ticket.parts)if(!part.complete())assigned.add(UUID.fromString(part.machine));
    }
    private Ticket find(String id,boolean history){
        for(var ticket:history?state.history:state.pending)if(ticket.id.toString().equals(id))return ticket;
        return null;
    }
    public void checkHost(CpuEntity cpu,MachineEntity machine){
        if(machine.kind.fabrication() && !assigned.contains(machine.deviceId()) && unreadable==null)machine.orders.sync(cpu.computerId(),List.of());
    }
    public static void tick(AdvancedNetwork network,long now){
        var cpu=network.cpu();
        if(cpu==null || cpu.orders.assigned.isEmpty() || now%5!=0 || !network.orderAccess(cpu.ownerId()))return;
        cpu.orders.dispatch(network);
    }
    private void dispatch(AdvancedNetwork network){
        var cpu=network.cpu();
        var factory=new OrderFactory(network,null,null,assigned);
        boolean dirty=false;
        for(var iterator=state.pending.iterator();iterator.hasNext();){
            var ticket=iterator.next();
            boolean complete=true;
            for(var part:ticket.parts){
                if(part.complete())continue;
                var machine=factory.machines.get(part.machine);
                if(machine==null){complete=false;continue;}
                long receipt=machine.orders.produced(part.job);
                if(receipt>part.done && receipt<=part.total){
                    part.done=(int)receipt;
                    dirty=true;
                }
                if(!part.complete())complete=false;
            }
            if(complete){
                iterator.remove();
                state.history.add(0,ticket);
                if(state.history.size()>10)state.history.remove(10);
                dirty=true;
            }
        }
        Map<String,List<MachineOrders.Request>> requests=new LinkedHashMap<>();
        for(var ticket:state.pending){
            for(var part:ticket.parts){
                if(part.complete())continue;
                var recipe=factory.lookup(part.key);
                part.status=status(factory,ticket,part,recipe);
                if(!factory.visible(recipe) || !recipe.signature().equals(part.signature) || !factory.machines.containsKey(part.machine))continue;
                var row=recipe.row();
                var needs=part.supplies(recipe);
                boolean run=switch(part.status){
                    case "queued","awaiting_materials","output_full","processing" -> true;
                    default -> false;
                };
                if(run && !part.issued){part.issued=true;dirty=true;}
                requests.computeIfAbsent(part.machine,k->new ArrayList<>()).add(new MachineOrders.Request(
                        part.job,ticket.id,recipe.nativeId(),part.item,row.outputs(),part.total,run,
                        part.status,needs,ticket.item,ticket.number));
            }
        }
        factory.machines.forEach((id,m)->m.orders.sync(cpu.computerId(),requests.getOrDefault(id,List.of())));
        if(dirty){index();cpu.setChanged();}
    }

    private static String status(OrderFactory f,Ticket ticket,Part part,OrderFactory.Recipe recipe){
        if(part.complete())return "complete";
        if(!f.visible(recipe) || !recipe.signature().equals(part.signature))return "recipe_changed";
        if(ticket.paused)return "paused";
        String check=f.check(recipe,part.machine);
        if(!check.equals("ready"))return check;
        var machine=f.machines.get(part.machine);
        if(machine.orders.produced(part.job)<part.done)return "recipe_changed";
        if(machine.productionPaused())return "paused";
        var lane=machine.orders.lane(part.job);
        if(lane==null)return "queued";
        return switch(machine.state(lane)){
            case "Output full" -> "output_full";
            case "Working" -> "processing";
            case "Missing input" -> "awaiting_materials";
            case "Paused","Recipe paused","Automation paused" -> "paused";
            default -> "queued";
        };
    }

    private static List<Need> inputs(OrderFactory f,Ticket ticket,Part part,OrderFactory.Recipe recipe){
        var row=recipe.row();
        int batches=Math.ceilDiv(part.complete()?part.total:part.total-part.done,row.outputs());
        List<Need> inputs=new ArrayList<>();
        for(int i=0;i<part.inputs.size();i++){
            String item=part.inputs.get(i);
            var ingredient=row.ingredients().get(i);
            int per=ingredient.count();
            var source=part.dependencies.contains(item)?ticket.part(item):null;
            String id=source==null?"":source.machine.isEmpty()?"unassigned":source.machine;
            var origin=f.machines.get(id);
            inputs.add(new Need(item,Math.multiplyExact(per,batches),id,origin==null?"":origin.displayName(f.cpu),
                    ingredient.items().size()>1?ingredient.items():List.of()));
        }
        return inputs;
    }

    private Ticket preview(OrderFactory f){
        var s=f.session;
        var order=new Ticket();
        order.creator=f.actor;order.item=s.id;order.quantity=s.quantity;
        for(var row:OrderPlan.plan(s.id,s.quantity,f))order.parts.add(new Part(row,f.lookup(row.route.id())));
        return order;
    }
    private static boolean canChange(OrderFactory f,Part p){
        if(p.complete() || p.done!=0)return false;
        var m=f.machines.get(p.machine);
        if(m==null)return !p.issued;
        var line=m.orders.lane(p.job);
        return m.orders.produced(p.job)==0 && (line==null || !line.buffered() && line.progress==0);
    }
    private static List<Option> options(OrderFactory f,OrderFactory.Recipe recipe){
        var result=new ArrayList<Option>();
        for(var entry:f.machines.entrySet()){
            if(!f.check(recipe,entry.getKey()).equals("ready"))continue;
            var m=entry.getValue();
            result.add(new Option(entry.getKey(),m.displayName(f.cpu),m.getBlockPos().toShortString()));
        }
        var seen=new HashSet<String>();
        if(result.stream().anyMatch(opt->!seen.add(opt.label())))
            result.replaceAll(opt->new Option(opt.id(),opt.label()+" ("+opt.hint()+")",opt.hint()));
        return result;
    }
    private static boolean valid(Ticket order,OrderFactory f){
        for(var part:order.parts){
            var r=f.lookup(part.key);
            if(r==null || f.needsChoice(r) || !r.signature().equals(part.signature) || !"ready".equals(f.check(r,part.machine)))return false;
        }
        return !order.parts.isEmpty();
    }
    private static OrderFactory context(AdvancedNetwork network,ServerPlayer player,Session s){
        return new OrderFactory(network,player.getUUID(),s,network.machineIds());
    }

    private static Detail details(OrderFactory f,ServerPlayer player,Ticket order,boolean preview,boolean history,boolean compact){
        List<Job> jobs=new ArrayList<>();
        String status=preview?"ready":order.status();
        long work=0;
        int capacity=f.network.manufacturingCapacity();
        boolean timed=capacity>0 && !history && !order.paused;
        for(var part:order.parts){
            var machine=f.machines.get(part.machine);
            var recipe=f.lookup(part.key);
            boolean known=f.visible(recipe) && recipe.signature().equals(part.signature);
            var row=known?recipe.row():null;
            var routes=preview?f.routes(part.item).stream()
                    .filter(r->!part.item.equals(order.item) || f.session.filter.isEmpty() || r.row().machine().equals(f.session.filter))
                    .map(r->r.option(f.manualOnly(r))).toList():List.<Option>of();
            if(preview && known && f.needsChoice(recipe)){
                jobs.add(new Job(part.item,"","","",0,part.required,part.required,0,0,"select_route",List.of(),List.of(),
                        routes,List.of(),"",false,null));
                status="select_route";
                timed=false;
                continue;
            }
            String reason=preview?f.check(recipe,part.machine):status(f,order,part,recipe);
            if(preview && !reason.equals("ready"))status=reason;
            if(!part.complete()){
                if(!reason.equals("ready") && !reason.equals("processing")
                        || machine==null || machine.productionPaused() || !machine.orders.running(part.job)
                        && !machine.orders.available(recipe.nativeId()))timed=false;
                if(row!=null){
                    long cost=(long)row.work()*Math.ceilDiv(part.total-part.done,row.outputs());
                    if(machine!=null && machine.settings.cpuLimited)cost=Math.ceilDiv(cost*100,Math.max(1,machine.settings.cpuPercent));
                    work+=cost;
                }
            }
            var choices=known && !history && !compact && (preview || canChange(f,part))?options(f,recipe):List.<Option>of();
            jobs.add(new Job(part.item,known?part.key:"",part.machine,machine==null?"":machine.displayName(f.cpu),
                    machine==null?0:machine.getBlockPos().asLong(),part.required,part.total,part.done,row==null?0:row.work(),reason,
                    row==null?List.of():row.attachments(),known?inputs(f,order,part,recipe):List.of(),routes,choices,
                    machine==null?"":StationPlatform.dimension((ServerLevel)machine.getLevel()),part.key.equals(f.cpu.orders.preference(part.item)),
                    reason.equals("missing_cpu")?f.requirement(recipe):null));
        }
        var target=order.part(order.item);
        int seconds=timed?(int)Math.min(Integer.MAX_VALUE,Math.ceilDiv(work,20L*capacity)):-1;
        String id=preview?order.item:order.id.toString();
        return new Detail(id,order.item,order.quantity,target==null?0:target.done,order.percent(),status,seconds,jobs,order.paused,
                !preview && !history && !compact && OrderPins.pinned(player,f.cpu,id),order.number);
    }
    private static boolean inspectable(Ticket order,OrderFactory f){
        for(var part:order.parts){
            if(processingRoute(part.key))return false;
            var recipe=f.lookup(part.key);
            if(recipe!=null && !f.visible(recipe))return false;
            if(!f.machines.containsKey(part.machine) && f.network.machineIds().contains(UUID.fromString(part.machine)))return false;
        }
        return true;
    }
    public static boolean finished(CpuEntity cpu,String order){return cpu.orders.find(order,false)==null;}
    public static Detail active(CpuEntity cpu,ServerPlayer player,String order){
        return active(cpu,player,order,new Session());
    }
    public static Detail active(CpuEntity cpu,ServerPlayer player,String order,Session session){
        var network=AdvancedNetwork.forViewer(cpu,player.getUUID());
        if(network==null || !network.orderAccess(player.getUUID()))return null;
        var ticket=cpu.orders.find(order,false);
        if(ticket==null)return null;
        var devices=new LinkedHashSet<>(cpu.orders.assigned);
        addTicketMachines(devices,ticket);
        var f=new OrderFactory(network,player.getUUID(),session,devices);
        if(!inspectable(ticket,f))return null;
        return details(f,player,ticket,false,false,true);
    }
    public record Tracking(Detail pinned,Detail displayed,String machine,boolean restricted){}

    private static void addTicketMachines(Set<UUID> devices,Ticket ticket){
        for(var part:ticket.parts)devices.add(UUID.fromString(part.machine));
    }

    /** Resolve the earliest earlier reservation at each hop. Only expose inspected tickets. */
    public static Tracking tracking(CpuEntity cpu,ServerPlayer player,String order,Session session){
        var network=AdvancedNetwork.forViewer(cpu,player.getUUID());
        if(network==null || !network.orderAccess(player.getUUID()))return null;
        var book=cpu.orders;
        var ticket=book.find(order,false);
        if(ticket==null)return null;
        // Active assignments omit completed rows. Inspection still checks those
        // machines, both for the selected ticket and for any earlier blocker.
        var devices=new LinkedHashSet<>(book.assigned);
        for(var candidate:book.state.pending){
            addTicketMachines(devices,candidate);
            if(candidate==ticket)break;
        }
        var factory=new OrderFactory(network,player.getUUID(),session,devices);
        if(!inspectable(ticket,factory))return null;
        var pinned=details(factory,player,ticket,false,false,true);
        var pending=book.state.pending;
        var queue=pending.stream().map(t->t.id).toList();
        var result=followReservations(queue,ticket.id,id->{
            var next=book.find(id.toString(),false);
            if(next.paused)return List.of();
            var reservations=new ArrayList<Reservation>();
            for(var part:next.parts){
                if(part.complete())continue;
                var machine=factory.machines.get(part.machine);
                if(machine==null)continue;
                for(var owner:machine.orders.blockers(cpu.computerId(),part.job))
                    reservations.add(new Reservation(owner,machine.displayName(cpu)));
            }
            return reservations;
        },id->inspectable(book.find(id.toString(),false),factory));
        if(result==null)return new Tracking(pinned,null,"",true);
        var displayed=result.owner().equals(ticket.id)?pinned:
                details(factory,player,book.find(result.owner().toString(),false),false,false,true);
        return new Tracking(pinned,displayed,result.machine(),false);
    }

    record Reservation(UUID owner,String machine){}

    static Reservation followReservations(List<UUID> queue,UUID start,
            java.util.function.Function<UUID,List<Reservation>> blockers,java.util.function.Predicate<UUID> visible){
        var priority=new HashMap<UUID,Integer>();
        for(int i=0;i<queue.size();i++)priority.put(queue.get(i),i);
        var current=new Reservation(start,"");
        while(true){
            var earliest=current;
            for(var candidate:blockers.apply(current.owner())){
                if(priority.getOrDefault(candidate.owner(),Integer.MAX_VALUE)<priority.get(earliest.owner()))
                    earliest=candidate;
            }
            if(earliest==current)return current;
            if(!visible.test(earliest.owner()))return null;
            current=earliest;
        }
    }
    public static Frame view(CpuEntity cpu,ServerPlayer player,Session s){
        var network=AdvancedNetwork.forViewer(cpu,player.getUUID());
        if(network==null || !network.orderAccess(player.getUUID()) || cpu.orders.unreadable!=null)
            return new Frame(List.of(),0,0,null,0,0);
        var book=cpu.orders;
        boolean preview=s.page.equals("new"),history=s.page.equals("history");
        List<Entry> entries;
        Detail detail=null;
        int categories=0;
        int activeCount;
        var factory=context(network,player,s);
        if(preview){
            activeCount=activeCount(book,factory);
            categories=factory.categories(s.filter);
            if((categories&s.products.bit())==0)s.products=ProductFilter.ALL;
            entries=factory.catalogue(s.search,s.filter);
            if(entries.stream().noneMatch(e->e.id.equals(s.id)))s.select(entries.isEmpty()?"":entries.getFirst().id);
            if(!s.id.isEmpty()){
                try{
                    s.preview=book.preview(factory);
                    detail=details(factory,player,s.preview,true,false,false);
                }catch(ArithmeticException tooLarge){
                    s.preview=null;
                    detail=new Detail(s.id,s.id,s.quantity,0,0,"too_large",-1,List.of(),false,false);
                }
            }
        }else{
            var list=(history?book.state.history:book.state.pending).stream().filter(t->inspectable(t,factory)).toList();
            activeCount=history?activeCount(book,factory):list.size();
            entries=list.stream().map(t->new Entry(t.id.toString(),t.item,"",t.quantity,t.percent(),t.status(),null,t.number)).toList();
            var ticket=list.stream().filter(t->t.id.toString().equals(s.id)).findFirst().orElse(null);
            if(ticket==null && !list.isEmpty()){ticket=list.getFirst();s.id=ticket.id.toString();}
            if(ticket!=null){
                detail=details(factory,player,ticket,false,history,false);
            }
        }
        int start=Math.clamp(s.offset,0,Math.max(0,entries.size()-64));
        return new Frame(entries.subList(start,Math.min(entries.size(),start+64)),entries.size(),start,detail,categories,activeCount,
                preview?entries.hashCode():0);
    }
    private static int activeCount(Orders book,OrderFactory factory){
        return (int)book.state.pending.stream().filter(ticket->inspectable(ticket,factory)).count();
    }
    public static String edit(CpuEntity cpu,ServerPlayer player,Session s,Command cmd){
        var network=AdvancedNetwork.forViewer(cpu,player.getUUID());
        if(network==null || !network.orderAccess(player.getUUID()) || cpu.orders.unreadable!=null)return "unavailable";
        if(cmd==null || cmd.id==null || cmd.action==null || cmd.value==null || cmd.value.length()>1024)return "invalid";
        var book=cpu.orders;
        boolean preview=s.page.equals("new");
        switch(cmd.action){
            case "new","history","active" -> {
                if(!cmd.action.equals(s.page) || !cmd.id.equals(s.id))s.select(cmd.id);
                s.page=cmd.action;s.search=cmd.value;s.offset=Math.max(0,cmd.number);
                return "";
            }
            case "filter" -> {
                if(!preview || !cmd.id.isEmpty() && !MachineKind.isFabrication(cmd.id))return "invalid";
                if(cmd.number<0 || cmd.number>=ProductFilter.OPTIONS.size())return "invalid";
                s.filter=cmd.id;s.search=cmd.value;s.products=ProductFilter.OPTIONS.get(cmd.number);
                s.offset=0;s.select("");return "";
            }
            case "quantity" -> {
                if(!preview || cmd.number<1)return "invalid";
                s.quantity=cmd.number;return "";
            }
            case "remember" -> {
                if(!preview || s.preview==null)return "invalid";
                var part=s.preview.part(cmd.id);
                if(part==null)return "invalid";
                if(cmd.value.equals("1")){
                    var f=context(network,player,s);
                    var recipe=f.lookup(part.key);
                    if(!f.visible(recipe) || f.manualOnly(recipe))return "select_route";
                    book.state.preferences.put(part.item,part.key);
                }else if(cmd.value.equals("0"))book.state.preferences.remove(part.item,part.key);
                else return "invalid";
                cpu.setChanged();
                return "";
            }
            case "route","machine" -> {
                if(!preview || s.preview==null || s.preview.part(cmd.id)==null)return "invalid";
                var f=context(network,player,s);
                if(cmd.action.equals("route")){
                    if(!cmd.value.isEmpty() && f.routes(cmd.id).stream().noneMatch(r->r.key().equals(cmd.value)))return "invalid";
                    s.machines.remove(cmd.id);
                    if(cmd.value.isEmpty())s.routes.remove(cmd.id);else s.routes.put(cmd.id,cmd.value);
                }else{
                    if(cmd.value.isEmpty())s.machines.remove(cmd.id);
                    else if(f.machines.containsKey(cmd.value))s.machines.put(cmd.id,cmd.value);
                    else return "unavailable";
                }
                return "";
            }
            case "create" -> {
                if(!preview || !s.id.equals(cmd.id) || s.preview==null)return "invalid";
                var f=context(network,player,s);
                Ticket ticket;
                try{ticket=book.preview(f);}catch(ArithmeticException invalid){return "too_large";}
                if(!ticket.same(s.preview))return "changed";
                if(!valid(ticket,f))return "unavailable";
                if(book.state.pending.stream().mapToInt(t->t.parts.size()).sum()+ticket.parts.size()>MAX_JOBS)return "too_large";
                ticket.number=book.state.lastNumber+1;
                book.state=new State(book.state.pending,book.state.history,book.state.preferences,ticket.number);
                book.state.pending.add(ticket);
                s.page="active";s.select(ticket.id.toString());s.offset=0;s.filter=s.search="";
            }
            case "repeat" -> {
                var ticket=book.find(cmd.id,true);
                if(ticket==null || !s.page.equals("history") || !s.id.equals(cmd.id))return "invalid";
                var f=context(network,player,s);
                if(f.routes(ticket.item).isEmpty())return "recipe_changed";
                s.page="new";s.select(ticket.item);s.quantity=ticket.quantity;s.offset=0;s.filter=s.search="";s.products=ProductFilter.ALL;
                return "";
            }
            default -> {
                if(!s.page.equals("active"))return "invalid";
                boolean move=cmd.action.startsWith("machine/");
                String id=move?cmd.action.substring(8):cmd.id;
                var ticket=book.find(id,false);
                if(ticket==null || !s.id.equals(id))return "changed";
                var f=context(network,player,s);
                if(!inspectable(ticket,f))return "unavailable";
                if(move){
                    var part=ticket.part(cmd.id);
                    if(part==null || !canChange(f,part) || !f.check(f.lookup(part.key),cmd.value).equals("ready"))return "unavailable";
                    if(part.machine.equals(cmd.value))return "";
                    var previous=f.machines.get(part.machine);
                    part.machine=cmd.value;part.issued=false;part.job=UUID.randomUUID();
                    book.index();
                    if(previous!=null)book.checkHost(cpu,previous);
                }else switch(cmd.action){
                    case "pause" -> ticket.paused=true;
                    case "resume" -> ticket.paused=false;
                    case "pin" -> {
                        return OrderPins.pin(player,cpu,id,"");
                    }
                    case "locate" -> {
                        var machine=f.machines.get(cmd.value);
                        if(ticket.parts.stream().noneMatch(p->p.machine.equals(cmd.value)))return "unavailable";
                        boolean pinned=machine!=null && OrderPins.pinned(player,cpu,id)
                                && OrderPins.pin(player,cpu,id,cmd.value).isEmpty();
                        StationRoom.locateOrderMachine(player,network,pinned?id:"",machine);
                        return "";
                    }
                    case "cancel" -> {
                        book.state.pending.remove(ticket);
                        book.index();
                        for(var p:ticket.parts){
                            var old=f.machines.get(p.machine);
                            if(old!=null)book.checkHost(cpu,old);
                        }
                    }
                    default -> {return "invalid";}
                }
            }
        }
        book.index();
        cpu.setChanged();
        book.dispatch(network);
        return "";
    }
}
