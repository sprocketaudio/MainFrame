package net.sprocketgames.mainframe.hardware;

import java.io.*;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.WorkloadScheduler.*;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.terminal.ProductionView;

/** Server-owned checkpoints and stable per-card VRAM reservations for active targets. */
public final class MiningService {
    private static final int PAGE=8;
    static final int MAX_TARGETS=256;
    private static final Job COORDINATOR=new Job(Service.MINING,"Mining");
    private static final class Target {
        final String id;
        String card="",state="Waiting for GPU";
        boolean enabled=true;
        Pos assigned;
        long reservation;
        int priority=1,cap=100,progress,windowWork,lastWindowWork;
        long window=-1;
        Target(String id){this.id=id;}
        void pause(){
            windowWork=lastWindowWork=0;
        }
        void release(CpuEntity cpu,boolean forgetCard){
            if(reservation!=0 || forgetCard && assigned!=null)cpu.setChanged();
            reservation=0;
            if(forgetCard)assigned=null;
            pause();
        }
    }
    private record Context(Target target,MiningCatalogue.Resource resource){
        int weight(){return 1<<target.priority;}
        boolean accepts(Card card){return target.card.isEmpty() || target.card.equals(card.id);}
    }
    private static final class Card {
        final Pos pos;
        final String id;
        final GraphicsNode node;
        final int capacity;
        final List<Context> contexts=new ArrayList<>();
        int free;
        Card(Pos pos,GraphicsNode node){
            this.pos=pos;this.node=node;id=key(pos);capacity=node.effective();free=node.shape().vram();
        }
        boolean fits(Context context){return free>=context.resource().vramMb();}
        void bind(Context context){
            free-=context.resource().vramMb();
            contexts.add(context);
        }
    }
    private final LinkedHashMap<String,Target> jobs=new LinkedHashMap<>();
    private int cursor,paid,reserved,allocated,sampledCapacity;
    private long sampled=-1,coordinateUntil=Long.MIN_VALUE;
    private long reservationSequence;
    private byte[] unreadable;
    public static boolean allowed(CpuEntity cpu,UUID actor){
        return actor!=null && cpu!=null && !cpu.isRemoved() && cpu.formation()!=null && AccessPolicy.teammate(cpu.ownerId(),actor)
                && CpuLifecycle.structureAllowed(cpu,actor) && CpuLifecycle.structureAllowed(cpu,cpu.ownerId());
    }
    public static MiningCatalogue.Resource resource(String id){return MiningCatalogue.resources().get(id);}
    public static boolean targetConfigured(CpuEntity cpu,String id){return cpu.mining.jobs.containsKey(id);}
    private static String key(Pos p){return p.x()+","+p.y()+","+p.z();}
    private static String assignedCardName(CpuEntity cpu,String key){
        if(key.isEmpty())return "";
        var xyz=key.split(",",-1);
        if(xyz.length!=3)return "";
        try{
            var pos=new net.minecraft.core.BlockPos(Integer.parseInt(xyz[0]),Integer.parseInt(xyz[1]),Integer.parseInt(xyz[2]));
            return AssemblyIdentity.name(cpu,"graphics",pos);
        }catch(NumberFormatException invalid){return "";}
    }
    public static boolean edit(CpuEntity cpu,UUID actor,String id,String action,String value){
        if(!allowed(cpu,actor) || cpu.mining.unreadable!=null || id==null || id.length()>256)return false;
        var jobs=cpu.mining.jobs;
        var job=jobs.get(id);
        if(action.equals("add")){
            if(job!=null || jobs.size()>=MAX_TARGETS || resource(id)==null || !resource(id).mineable())return false;
            jobs.put(id,new Target(id));
        }else{
            if(job==null)return false;
            try{
                switch(action){
                    case "enabled" -> {
                        if(!value.equals("true") && !value.equals("false"))return false;
                        job.enabled=Boolean.parseBoolean(value);
                        if(!job.enabled)job.release(cpu,true);
                    }
                    case "priority" -> {int n=Integer.parseInt(value);if(n<0 || n>2)return false;job.priority=n;}
                    case "cap" -> {int n=Integer.parseInt(value);if(n<1 || n>100)return false;job.cap=n;}
                    case "card" -> {
                        if(!value.isEmpty() && cpu.formation().graphicsControllers().keySet().stream().noneMatch(p->key(p).equals(value)))return false;
                        if(!job.card.equals(value))job.release(cpu,true);
                        job.card=value;
                    }
                    case "remove" -> jobs.remove(id);
                    default -> {return false;}
                }
            }catch(NumberFormatException invalid){return false;}
        }
        cpu.setChanged();return true;
    }
    public static ProductionView.PlatterPage platters(CpuEntity cpu,UUID actor,int offset,UUID selection){
        if(!allowed(cpu,actor))return new ProductionView.PlatterPage(List.of(),0,0,null,null);
        var disks=cpu.mounts.mounted(actor);
        int start=Math.clamp(offset,0,Math.max(0,disks.size()-ProductionView.Choices.LIMIT));
        var rows=disks.subList(start,Math.min(start+ProductionView.Choices.LIMIT,disks.size())).stream()
                .map(disk->platter(cpu,disk)).toList();
        var selected=disks.stream().filter(disk->disk.identity().equals(selection)).findFirst()
                .map(disk->platter(cpu,disk)).orElse(null);
        return new ProductionView.PlatterPage(rows,start,disks.size(),selected,StorageSnapshot.read(cpu,actor,false).total());
    }
    private static ProductionView.Platter platter(CpuEntity cpu,DriveEntity disk){
        return new ProductionView.Platter(disk.identity(),disk.displayName(cpu),disk.getBlockPos().asLong(),
                disk.assignment(),disk.usedMb(),SignaturePlatter.CAPACITY);
    }
    public static int occupiedMb(CpuEntity cpu,UUID actor){
        return cpu.mounts.mounted(actor).stream().filter(DriveEntity::mining).mapToInt(DriveEntity::usedMb).sum();
    }
    public static net.minecraft.core.BlockPos locate(CpuEntity cpu,UUID actor,UUID id){
        if(!allowed(cpu,actor))return null;
        for(var disk:cpu.mounts.mounted(actor))if(disk.identity().equals(id))return disk.getBlockPos();
        return null;
    }
    public static boolean partition(CpuEntity cpu,UUID actor,UUID id,String action){
        if(!allowed(cpu,actor))return false;
        for(var disk:cpu.mounts.mounted(actor))if(disk.identity().equals(id)){
            var assignment = net.sprocketgames.mainframe.core.StorageUsage.Assignment.byId(action);
            boolean changed = action.equals("clear") ? disk.partition(disk.mining(),true)
                    : assignment != null && switch (assignment) {
                        case REPORTING -> disk.partition(false,false);
                        case MINING -> disk.partition(true,false);
                    };
            if(changed)cpu.mounts.repartition();
            return changed;
        }
        return false;
    }
    public static int count(CpuEntity cpu,UUID actor,String item){
        return allowed(cpu,actor)?count(cpu.mounts.mounted(actor),item):0;
    }
    public static java.util.function.ToLongFunction<String> availableSignatures(CpuEntity cpu,UUID actor,UUID owner){
        if(!allowed(cpu,actor) || !allowed(cpu,owner))return item->-1;
        if(cpu.formation().platters().isEmpty())return item->0;
        var mounted=cpu.mounts.mounted(owner);
        if(mounted.isEmpty() || cpu.mounts.mounted(actor).isEmpty())return item->-1;
        return item->count(mounted,item);
    }
    private static int count(List<DriveEntity> mounted,String id){
        int n=0;
        for(var disk:mounted)if(disk.mining())n+=disk.signatures().count(id);
        return n;
    }
    public static boolean has(CpuEntity cpu,UUID actor,String item){
        return cpu!=null && cpu.mounts.online(actor) && cpu.mounts.source(actor,item)!=null;
    }
    public static boolean consume(CpuEntity cpu,UUID actor,String item){
        var r=resource(item);
        if (cpu==null || r==null || !r.available() || !cpu.mounts.online(actor)) return false;
        var disk=cpu.mounts.source(actor,item);
        if (disk==null || !disk.signatures().take(item)) return false;
        disk.signaturesChanged();
        cpu.mounts.signatureChanged(disk,item);
        return true;
    }
    public static int largestCardVram(CpuEntity cpu,UUID actor){
        if(!allowed(cpu,actor))return 0;
        var world=(ServerLevel)cpu.getLevel();
        int largest=0;
        for(var pos:cpu.formation().graphicsControllers().keySet()){
            var node=GraphicsNode.at(world,pos);
            if(node!=null && node.shape()!=null && node.shape().valid() && node.shape().rated()>0 && node.permitted(actor))
                largest=Math.max(largest,node.shape().vram());
        }
        return largest;
    }

    public static ProductionView.Mining view(CpuEntity cpu,UUID actor,int offset){
        return view(cpu,actor,offset,"",false,"");
    }
    public static ProductionView.Mining view(CpuEntity cpu,UUID actor,int offset,String sort,boolean descending,String inspected){
        var rows=new ArrayList<ProductionView.Target>();
        int cards=0,rated=0,available=0,vram=0,capacity=0,used=0;
        if(!allowed(cpu,actor))return new ProductionView.Mining(rows,0,0,0,0,0,0,0,0,0,0,0,0,0,0,ProductionView.MiningStorage.UNAVAILABLE);
        var disks=cpu.mounts.mounted(actor);
        for(var d:disks)if(d.mining()){capacity+=SignaturePlatter.CAPACITY;used+=d.usedMb();}
        var world=(ServerLevel)cpu.getLevel();
        boolean online=PowerSystem.canRun(world,cpu.getBlockPos());
        var pools=new LinkedHashMap<Pos,Integer>();
        for(var p:cpu.formation().graphicsControllers().keySet()){
            var n=GraphicsNode.at(world,p);
            if(n!=null && n.shape()!=null && n.shape().valid() && n.permitted(actor)){
                rated+=n.shape().rated();vram+=n.shape().vram();if(online && n.effective()>0){cards++;available+=n.effective();}
                if(n.shape().rated()>0)pools.put(p,n.shape().vram());
            }
        }
        var m=cpu.mining;
        var plan=m.planVram(pools);
        boolean recent=online && m.sampled>=0 && world.getGameTime()-m.sampled<=1;
        int start=Math.clamp(offset,0,Math.max(0,m.jobs.size()-ProductionView.Choices.LIMIT));
        Comparator<ProductionView.Target> order=switch(sort){
            case "signature" -> Comparator.comparing(j->MiningCatalogue.displayName(j.id()));
            case "enabled" -> Comparator.comparing(ProductionView.Target::enabled);
            case "priority" -> Comparator.comparingInt(ProductionView.Target::priority);
            case "progress" -> Comparator.comparingDouble(j->j.goal()>0?(double)j.progress()/j.goal():0);
            case "stored" -> Comparator.comparingLong(ProductionView.Target::stored);
            case "vram" -> Comparator.comparingInt(ProductionView.Target::vramMb);
            case "rate" -> Comparator.comparingDouble(ProductionView.Target::rate);
            case "status" -> Comparator.comparing(ProductionView.Target::status);
            default -> null;
        };
        int skip=order==null?start:0;
        boolean inspect=m.jobs.containsKey(inspected);
        for(var job:m.jobs.values()){
            if(inspect){if(!job.id.equals(inspected))continue;}
            else if(skip-->0)continue;
            if(order==null && rows.size()==ProductionView.Choices.LIMIT)break;
            var r=resource(job.id);int goal=r==null?0:r.miningSteps();
            String state=!job.enabled || r!=null && r.legacy()?"Paused":r==null || !r.available()?"Resource unavailable":!online?"Offline":job.state;
            rows.add(new ProductionView.Target(job.id,job.enabled,job.priority,job.progress,goal,r==null?0:r.vramMb(),r==null?0:r.signatureSizeMb(),
                    count(disks,job.id),recent && job.reservation>0 && goal>0?60.0*job.lastWindowWork/goal:0,state,
                    job.card,assignedCardName(cpu,job.card),job.cap,plan.shortfall().getOrDefault(job,0)));
        }
        if(!inspect && order!=null){
            rows.sort(descending?order.reversed():order);
            rows=new ArrayList<>(rows.subList(start,Math.min(start+ProductionView.Choices.LIMIT,rows.size())));
        }
        boolean mounted=cpu.storageAccessible(actor);
        boolean targetCannotFit=mounted && capacity>0 && m.jobs.values().stream().anyMatch(job->{
            var resource=resource(job.id);
            return job.enabled && resource!=null && resource.mineable()
                    && resource.signatureSizeMb()<=SignaturePlatter.CAPACITY
                    && cpu.mounts.destination(actor,resource.signatureSizeMb())==null;
        });
        var storage=ProductionView.MiningStorage.state(!cpu.formation().drives().isEmpty(),mounted,used,capacity,targetCannotFit);
        int workCapacity=recent && m.paid>0?m.sampledCapacity:available;
        return new ProductionView.Mining(rows,start,m.jobs.size(),cards,rated,workCapacity,recent?m.allocated:0,recent?m.paid:0,recent?m.reserved:0,
                vram,used,capacity,plan.required(),plan.additional(),plan.unplaced(),storage);
    }

    private record VramPlan(long required,long additional,int unplaced,Map<Target,Integer> shortfall){}
    private VramPlan planVram(Map<Pos,Integer> free){
        long required=0,additional=0;
        int unplaced=0;
        var waiting=new ArrayList<Context>();
        for(var job:jobs.values()){
            var resource=resource(job.id);
            if(!job.enabled || resource==null || !resource.mineable())continue;
            required+=resource.vramMb();
            if(job.reservation>0 && free.containsKey(job.assigned)){
                free.computeIfPresent(job.assigned,(pos,remaining)->Math.max(0,remaining-resource.vramMb()));
            }else waiting.add(new Context(job,resource));
        }
        // Place fixed bindings first and pack larger signatures first when choosing an upgrade estimate.
        waiting.sort(Comparator.<Context,Boolean>comparing(context->context.target().card.isEmpty())
                .thenComparingInt(context->-context.resource().vramMb()));
        var shortfall=new HashMap<Target,Integer>();
        var projected=new LinkedHashMap<>(free);
        for(var context:waiting){
            var job=context.target();
            int size=context.resource().vramMb();
            int mostFree=-1,bestExtra=Integer.MAX_VALUE,bestRemainder=Integer.MAX_VALUE;
            Pos best=null;
            for(var entry:projected.entrySet()){
                Pos pos=entry.getKey();
                if(!job.card.isEmpty() && !job.card.equals(key(pos)) || job.reservation>0 && !pos.equals(job.assigned))continue;
                mostFree=Math.max(mostFree,free.get(pos));
                int remaining=entry.getValue()-size,extra=Math.max(0,-remaining);
                if(extra<bestExtra || extra==bestExtra && remaining<bestRemainder){
                    best=pos;bestExtra=extra;bestRemainder=remaining;
                }
            }
            shortfall.put(job,mostFree<0?-1:Math.max(0,size-mostFree));
            if(best==null)unplaced++;
            else{
                additional+=bestExtra;
                projected.put(best,Math.max(0,bestRemainder));
            }
        }
        return new VramPlan(required,additional,unplaced,shortfall);
    }
    public static int performed(CpuEntity cpu,long now){
        var mining=cpu.mining;
        return mining.sampled>=0 && now>=mining.sampled && now-mining.sampled<=1?mining.paid:0;
    }
    public record ResourceWait(boolean vram,boolean storage){}
    public static ResourceWait resourceWait(CpuEntity cpu,long now){
        var mining=cpu.mining;
        if(mining.sampled<0 || now-mining.sampled>1)return new ResourceWait(false,false);
        boolean vram=false,storage=false;
        for(var job:mining.jobs.values()){
            if(!job.enabled)continue;
            vram|=job.state.endsWith("VRAM on one card");
            storage|=job.state.equals("Mining storage full") || job.state.equals("Needs a Mining platter");
        }
        return new ResourceWait(vram,storage);
    }
    public static void tick(AdvancedNetwork network,long now){
        var cpu=network.cpu();var m=cpu.mining;
        if(m.jobs.isEmpty()){
            if(m.sampled>=0){network.workloads().forget(COORDINATOR);m.sampled=-1;}
            return;
        }
        m.paid=0;m.reserved=0;m.allocated=0;m.sampledCapacity=0;m.sampled=now;
        var world=(ServerLevel)cpu.getLevel();
        if(!PowerSystem.canRun(world,cpu.getBlockPos())){
            m.jobs.values().forEach(Target::pause);
            m.coordinateUntil=Long.MIN_VALUE;
            network.workloads().reserve(COORDINATOR,0,Wait.POWER);
            return;
        }
        UUID actor=cpu.ownerId();
        boolean partition=cpu.mounts.online(actor) && cpu.mounts.miningPartition();
        var ready=new ArrayList<Context>();
        boolean enabled=false,configured=false;
        for(var job:m.jobs.values()){
            long window=now/20;
            if(job.window!=window){
                job.lastWindowWork=job.window==window-1?job.windowWork:0;
                job.windowWork=0;
                job.window=window;
            }
            var resource=resource(job.id);
            enabled|=job.enabled && (resource==null || !resource.legacy());
            configured|=job.enabled && resource!=null && resource.mineable();
            if(!job.enabled)job.state="Paused";
            else if(resource==null || !resource.mineable())job.state="Resource unavailable";
            else if(resource.signatureSizeMb()>SignaturePlatter.CAPACITY)job.state="Signature exceeds platter capacity";
            else if(!partition)job.state="Needs a Mining platter";
            else if(cpu.mounts.destination(actor,resource.signatureSizeMb())==null)job.state="Mining storage full";
            else{
                ready.add(new Context(job,resource));
                continue;
            }
            job.release(cpu,false);
        }
        if(ready.isEmpty()){
            network.workloads().reserve(COORDINATOR,0,!enabled?Wait.DISABLED:!configured?Wait.INPUT:Wait.STORAGE);
            return;
        }

        var cards=new LinkedHashMap<Pos,Card>();
        var positions=cpu.formation().graphicsControllers().keySet().stream()
                .sorted(Comparator.comparingInt(Pos::x).thenComparingInt(Pos::y).thenComparingInt(Pos::z)).toList();
        for(var pos:positions){
            var node=GraphicsNode.at(world,pos);
            if(node==null || node.shape()==null || !node.shape().valid() || !node.permitted(actor))continue;
            var card=new Card(pos,node);
            cards.put(pos,card);
            m.sampledCapacity+=card.capacity;
        }
        // Renew oldest reservations first so shrinking a card only displaces targets that no longer fit.
        var incumbent=ready.stream().filter(context->context.target().reservation>0)
                .sorted(Comparator.comparingLong(context->context.target().reservation)).toList();
        for(var context:incumbent){
            var job=context.target();
            var card=cards.get(job.assigned);
            if(card!=null && context.accepts(card) && card.fits(context)){
                card.bind(context);
                if(card.capacity==0){
                    job.state="Waiting for assigned card";
                    job.pause();
                }
            }else if(card==null && rebuildingCard(world,job.assigned,actor)){
                job.state="Waiting for assigned card";
                job.pause();
            }else job.release(cpu,true);
        }
        // Fixed card choices have no alternative pool. Preserve incumbents in either mode.
        for(var context:ready)if(!context.target().card.isEmpty())m.admit(cpu,context,cards);
        for(var context:ready)if(context.target().card.isEmpty())m.admit(cpu,context,cards);

        if(cards.values().stream().noneMatch(card->card.capacity>0 && !card.contexts.isEmpty())){
            network.workloads().reserve(COORDINATOR,0,Wait.TURN);
            return;
        }
        boolean memory=network.reserveProduction(COORDINATOR,4);
        if(!memory || now>=m.coordinateUntil && network.productionWork(COORDINATOR,1)==0){
            for(var context:ready){
                var job=context.target();
                var card=cards.get(job.assigned);
                if(job.reservation==0 || card==null || card.capacity==0)continue;
                job.state=memory?"Waiting for CPU":"Waiting for RAM";
                job.pause();
            }
            m.coordinateUntil=Long.MIN_VALUE;
            return;
        }
        if(now>=m.coordinateUntil)m.coordinateUntil=now+20;
        for(var card:cards.values())if(card.capacity>0 && !card.contexts.isEmpty())m.dispatch(network,card,now,world.getServer().getTickCount());
        if(m.paid>0)network.workloads().gpuWork(COORDINATOR,m.paid,now);
        m.cursor++;
    }

    private static boolean rebuildingCard(ServerLevel world,Pos pos,UUID actor){
        var block=new net.minecraft.core.BlockPos(pos.x(),pos.y(),pos.z());
        if(!LoadedWorld.loaded(world,block))return true;
        var node=GraphicsNode.at(world,pos);
        return node!=null && node.permitted(actor) && (node.shape()==null || !node.shape().valid());
    }

    private void admit(CpuEntity cpu,Context context,Map<Pos,Card> cards){
        var job=context.target();
        if(job.reservation>0)return;
        var preferred=cards.get(job.assigned);
        Card choice=null;
        boolean foundCard=false,hasCapacity=false,hasOnlineCapacity=false;
        int required=context.resource().vramMb();
        for(var card:cards.values()){
            if(!context.accepts(card))continue;
            foundCard=true;
            if(required>card.node.shape().vram())continue;
            hasCapacity=true;
            if(card.capacity<=0)continue;
            hasOnlineCapacity=true;
            if(card.fits(context)){
                if(card==preferred){choice=card;break;}
                if(choice==null || betterCard(card,choice))choice=card;
            }
        }
        if(choice!=null){
            job.assigned=choice.pos;
            job.reservation=++reservationSequence;
            choice.bind(context);
            cpu.setChanged();
        }
        else if(hasOnlineCapacity)job.state="Waiting for "+ComputingResources.memory(required)+" of free VRAM on one card";
        else if(foundCard && !hasCapacity)job.state="Needs "+ComputingResources.memory(required)+" VRAM on one card";
        else job.state=job.card.isEmpty()?"Waiting for GPU":"Waiting for assigned card";
    }

    private static boolean betterCard(Card card,Card other){
        int throughput=card.capacity*(other.contexts.size()+1);
        int otherThroughput=other.capacity*(card.contexts.size()+1);
        return throughput>otherThroughput || throughput==otherThroughput && card.free>other.free;
    }

    private void dispatch(AdvancedNetwork network,Card card,long now,long tick){
        var cpu=network.cpu();
        var contexts=card.contexts;
        int totalWeight=contexts.stream().mapToInt(Context::weight).sum();
        int offset=Math.floorMod(cursor,totalWeight),slot=offset,first=0;
        while(slot>=contexts.get(first).weight())slot-=contexts.get(first++).weight();
        int budget=card.capacity,unallocated=budget,weights=totalWeight,cardReserved=0;
        boolean scarce=budget<contexts.size();
        for(int i=0;i<contexts.size();i++){
            var context=contexts.get(scarce?i:(first+i)%contexts.size());
            var job=context.target();
            var resource=context.resource();
            int weight=context.weight();
            // At very low clocks, rotate integer rounding without rotating the VRAM reservations.
            int share=scarce?((totalWeight-weights+weight)*card.capacity+offset)/totalWeight
                    -((totalWeight-weights)*card.capacity+offset)/totalWeight
                    :Math.clamp(budget*weight/weights,1,budget-(contexts.size()-i-1));
            weights-=weight;
            var disk=cpu.mounts.destination(cpu.ownerId(),resource.signatureSizeMb());
            if(disk==null){
                job.state="Mining storage full";
                job.release(cpu,false);
                continue;
            }
            int perHundred=card.node.shape().rated()*job.cap;
            int phase=(int)(now%100);
            int cap=((phase+1)*perHundred)/100-(phase*perHundred)/100;
            int wanted=Math.min(Math.min(cap,share),Math.max(0,resource.miningSteps()-job.progress));
            int assigned=Math.min(unallocated,wanted);
            allocated+=assigned;
            unallocated-=assigned;
            int work=wanted==0?0:PowerSystem.requestGpuWork(cpu,card.pos,wanted,0);
            budget-=work;
            job.progress+=work;job.windowWork+=work;paid+=work;
            if(work>0)cpu.setChanged();
            if(job.progress>=resource.miningSteps()){
                if(network.productionWork(COORDINATOR,1)==0){
                    job.state="Waiting for disk write";
                    job.pause();
                    continue;
                }
                if(disk.signatures().add(job.id,resource.signatureSizeMb())){
                    disk.signaturesChanged();
                    cpu.mounts.signatureChanged(disk,job.id);
                    job.progress=0;
                    cpu.setChanged();
                }
            }
            if(wanted>0 && work==0){
                job.state="Waiting for power";
                job.pause();
                continue;
            }
            cardReserved+=resource.vramMb();
            job.state=work>0?"Working":share==0?"Waiting for GPU processing capacity":"GPU usage limit";
        }
        if(cardReserved>0)card.node.reserveMiningMemory(tick,cardReserved);
        reserved+=cardReserved;
    }

    record Setting(String item,boolean enabled,int priority,String card,int cap){}
    List<Setting> settings(){
        if(unreadable!=null)throw new IllegalArgumentException("Unreadable mining settings");
        return jobs.values().stream().map(j->new Setting(j.id,j.enabled,j.priority,j.card,j.cap)).toList();
    }
    static MiningService configured(List<Setting> settings){
        if(settings.size()>MAX_TARGETS)throw new IllegalArgumentException("Too many mining targets");
        var mining=new MiningService();
        for(var setting:settings){
            if(setting.item()==null || setting.item().length()>256 || !MiningPlatform.id(setting.item()).toString().equals(setting.item()) || setting.card()==null || setting.priority()<0 || setting.priority()>2
                    || setting.cap()<1 || setting.cap()>100)throw new IllegalArgumentException("Invalid mining target");
            if(!setting.card().isEmpty()){
                String[] xyz=setting.card().split(",",-1);
                if(xyz.length!=3 || setting.card().length()>64)throw new IllegalArgumentException("Invalid card binding");
                for(String coordinate:xyz)Integer.parseInt(coordinate);
            }
            var job=new Target(setting.item());
            job.enabled=setting.enabled();job.priority=setting.priority();job.card=setting.card();job.cap=setting.cap();
            if(mining.jobs.putIfAbsent(job.id,job)!=null)throw new IllegalArgumentException("Repeated mining target");
        }
        return mining;
    }
    byte[] save(){
        if(unreadable!=null)return unreadable;
        try{
            var bytes=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(bytes)){
                out.writeInt(2);out.writeInt(cursor);out.writeInt(jobs.size());
                for(var j:jobs.values()){
                    out.writeUTF(j.id);out.writeBoolean(j.enabled);out.writeByte(j.priority);out.writeInt(j.progress);out.writeUTF(j.card);out.writeByte(j.cap);
                    out.writeBoolean(j.assigned!=null);
                    if(j.assigned!=null){
                        out.writeInt(j.assigned.x());out.writeInt(j.assigned.y());out.writeInt(j.assigned.z());out.writeLong(j.reservation);
                    }
                }
            }
            return bytes.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    void load(byte[] bytes){
        jobs.clear();unreadable=null;reservationSequence=0;
        if(bytes.length==0)return;
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            int version=in.readInt();
            if(version!=1 && version!=2)throw new IOException();
            cursor=in.readInt();int n=in.readInt();
            if(n<0 || n>MAX_TARGETS)throw new IOException();
            for(int i=0;i<n;i++){
                var j=new Target(in.readUTF());j.enabled=in.readBoolean();j.priority=in.readByte();j.progress=in.readInt();j.card=in.readUTF();j.cap=in.readByte();
                if(version==2 && in.readBoolean()){
                    j.assigned=new Pos(in.readInt(),in.readInt(),in.readInt());
                    j.reservation=in.readLong();
                    if(j.reservation<0 || j.reservation==Long.MAX_VALUE)throw new IOException();
                    reservationSequence=Math.max(reservationSequence,j.reservation);
                }
                if(j.id.length()>256 || j.card.length()>64 || j.priority<0 || j.priority>2 || j.progress<0 || j.cap<1 || j.cap>100 || jobs.put(j.id,j)!=null)throw new IOException();
            }
            if(in.available()!=0)throw new IOException();
        }catch(IOException e){jobs.clear();unreadable=bytes;com.mojang.logging.LogUtils.getLogger().error("Unreadable mining checkpoints",e);}
    }
}
