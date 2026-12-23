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
import net.sprocketgames.mainframe.runtime.GpuWork;
import net.sprocketgames.mainframe.terminal.ProductionView;

/** Server-owned mining checkpoints and requests for the shared GPU scheduler. */
public final class MiningService {
    static final int MAX_TARGETS=256;
    private static final Job COORDINATOR=new Job(Service.MINING,"Mining");
    static final int COORDINATOR_RAM_MB=4;
    private static final class Target {
        final String id;
        String card="",state="Waiting for GPU";
        boolean enabled=true,conflict;
        Pos assigned;
        long reservation;
        int priority=5,cap=100,stockLimit,progress,windowWork,lastWindowWork;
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
    private record Context(Target target,MiningCatalogue.Resource resource){}
    private final LinkedHashMap<String,Target> jobs=new LinkedHashMap<>();
    private int cursor,paid,reserved,allocated;
    private long sampled=-1,coordinateUntil=Long.MIN_VALUE;
    private byte[] unreadable;
    private byte[] oldCheckpoint;
    private List<MiningUpgrade.Note> upgradeNotes=List.of();
    private boolean upgraded;
    public static boolean allowed(CpuEntity cpu,UUID actor){
        if(actor==null || cpu==null || cpu.isRemoved() || cpu.formation()==null || !AccessPolicy.canUse(cpu.ownerId(),actor)
                || !CpuLifecycle.structureAllowed(cpu,actor))return false;
        try (var automated=AccessPolicy.automation()) {
            return CpuLifecycle.structureAllowed(cpu,cpu.ownerId());
        }
    }
    public static MiningCatalogue.Resource resource(String id){return MiningCatalogue.resources().get(id);}
    public static MiningCatalogue.Resource synthesis(String id){return MiningCatalogue.synthesis().get(id);}
    public record UpgradeEntry(String family,String oldTarget,boolean enabled,int priority,String gpu,int cap,int paidWork,boolean conflict){}
    public record UpgradeReport(boolean familyMining,List<UpgradeEntry> entries){}
    public static UpgradeReport upgradeReport(CpuEntity cpu,UUID actor){
        if(!allowed(cpu,actor))return new UpgradeReport(false,List.of());
        return new UpgradeReport(cpu.mining.upgraded,cpu.mining.upgradeNotes.stream().map(note->new UpgradeEntry(
                note.family(),note.old().item(),note.old().enabled(),note.old().priority(),note.old().card(),note.old().cap(),
                note.work(),note.conflict())).toList());
    }
    private static MaterialDataStorage.Signature family(String id){
        return new MaterialDataStorage.Signature(MaterialDataStorage.Kind.FAMILY,id);
    }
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
        boolean fresh=job==null && resource(id)!=null && jobs.size()<MAX_TARGETS;
        if(fresh && !action.equals("add")){job=new Target(id);job.enabled=false;}
        if(action.equals("add")){
            if(job!=null || jobs.size()>=MAX_TARGETS || resource(id)==null || !resource(id).mineable())return false;
            jobs.put(id,new Target(id));
        }else{
            if(job==null)return false;
            try{
                switch(action){
                    case "enabled" -> {
                        if(!value.equals("true") && !value.equals("false"))return false;
                        if(value.equals("true") && job.conflict)return false;
                        job.enabled=Boolean.parseBoolean(value);
                        if(!job.enabled)job.release(cpu,true);
                    }
                    case "priority" -> {int n=Integer.parseInt(value);if(n<1 || n>9)return false;job.priority=n;}
                    case "stock" -> {int n=Integer.parseInt(value);if(n<0 || n>1_000_000)return false;job.stockLimit=n;}
                    case "cap" -> {int n=Integer.parseInt(value);if(n<1 || n>100)return false;job.cap=n;}
                    case "card" -> {
                        if(!value.isEmpty() && cpu.formation().graphicsControllers().keySet().stream().noneMatch(p->key(p).equals(value)))return false;
                        if(!job.card.equals(value))job.release(cpu,true);
                        job.card=value;
                        job.conflict=false;
                    }
                    case "remove" -> jobs.remove(id);
                    default -> {return false;}
                }
            }catch(NumberFormatException invalid){return false;}
        }
        if(fresh && !action.equals("add") && !action.equals("remove"))jobs.put(id,job);
        cpu.setChanged();return true;
    }
    public static ProductionView.PlatterPage platters(CpuEntity cpu,UUID actor,int offset,UUID selection){
        if(!allowed(cpu,actor))return new ProductionView.PlatterPage(List.of(),0,0,null,null);
        var disks=orderedPlatters(cpu,cpu.mounts.mounted(actor));
        int start=Math.clamp(offset,0,Math.max(0,disks.size()-ProductionView.Choices.LIMIT));
        var rows=disks.subList(start,Math.min(start+ProductionView.Choices.LIMIT,disks.size())).stream()
                .map(disk->platter(cpu,disk)).toList();
        var selected=disks.stream().filter(disk->disk.identity().equals(selection)).findFirst()
                .map(disk->platter(cpu,disk)).orElse(null);
        return new ProductionView.PlatterPage(rows,start,disks.size(),selected,StorageSnapshot.read(cpu,actor,false).total());
    }
    static List<DriveEntity> orderedPlatters(CpuEntity cpu,List<DriveEntity> disks){
        var numbers=new HashMap<UUID,Integer>();
        for(var disk:disks)numbers.put(disk.identity(),AssemblyIdentity.number(cpu,"platter",disk.identity()));
        return disks.stream().sorted(Comparator.comparingInt(disk->numbers.get(disk.identity()))).toList();
    }

    private static ProductionView.Platter platter(CpuEntity cpu,DriveEntity disk){
        return new ProductionView.Platter(disk.identity(),disk.displayName(cpu),disk.getBlockPos().asLong(),
                disk.assignment(),disk.partitionUsedMb(),SignaturePlatter.CAPACITY-disk.software().size());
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
            boolean changed = action.equals("clear") ? disk.partition(disk.mining(),disk.biological(),true)
                    : assignment != null && switch (assignment) {
                        case REPORTING -> disk.partition(false,false);
                        case MINING -> disk.partition(true,false);
                        case BIOLOGICAL -> disk.partition(false,true,false);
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
        var r=synthesis(item);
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
                if(n.shape().rated()==0 || n.shape().vram()==0)continue;
                rated+=n.shape().rated();vram+=n.shape().vram();
                if(online && n.effective()>0){cards++;available+=n.effective();}
                pools.put(p,n.shape().vram());
            }
        }
        var m=cpu.mining;
        var plan=m.planVram(pools);
        boolean recent=online && m.sampled>=0 && world.getGameTime()-m.sampled<=1;
        var listed=new LinkedHashMap<>(m.jobs);
        for(String id:MiningCatalogue.resources().keySet())if(!listed.containsKey(id)){
            var row=new Target(id);row.enabled=false;listed.put(id,row);
        }
        var familiesFirst=Comparator.comparing(ProductionView.Target::id,MaterialCatalogue::compareFamilies);
        int start=Math.clamp(offset,0,Math.max(0,listed.size()-ProductionView.Choices.LIMIT));
        Comparator<ProductionView.Target> order=switch(sort){
            case "signature" -> familiesFirst;
            case "enabled" -> Comparator.comparing(ProductionView.Target::enabled);
            case "priority" -> Comparator.comparingInt(ProductionView.Target::priority);
            case "card" -> Comparator.comparing(ProductionView.Target::cardName);
            case "gpu_cap" -> Comparator.comparingInt(ProductionView.Target::cap);
            case "stock_limit" -> Comparator.comparingInt(ProductionView.Target::stockLimit);
            case "progress" -> Comparator.comparingDouble(j->j.goal()>0?(double)j.progress()/j.goal():0);
            case "stored" -> Comparator.comparingLong(ProductionView.Target::stored);
            case "vram" -> Comparator.comparingInt(ProductionView.Target::vramMb);
            case "rate" -> Comparator.comparingDouble(ProductionView.Target::rate);
            case "status" -> Comparator.comparing(ProductionView.Target::status);
            default -> familiesFirst;
        };
        boolean inspect=listed.containsKey(inspected);
        for(var job:listed.values()){
            if(inspect){if(!job.id.equals(inspected))continue;}
            var r=resource(job.id);int goal=r==null?0:r.miningSteps();
            var definition=MaterialCatalogue.families().get(job.id);
            var signature=family(job.id);
            String state=job.conflict?"Conflicting 0.2 mining settings"
                    :r==null || !r.available()?"Resource unavailable":!job.enabled?"Paused":!online?"Offline":job.state;
            rows.add(new ProductionView.Target(job.id,job.enabled,job.priority,job.progress,goal,r==null?0:r.vramMb(),r==null?0:r.signatureSizeMb(),
                    disks.stream().filter(DriveEntity::mining).mapToInt(disk->disk.signatures().count(signature)).sum(),
                    recent && job.reservation>0 && goal>0?60.0*job.lastWindowWork/goal:0,state,
                    job.card,assignedCardName(cpu,job.card),job.cap,plan.shortfall().getOrDefault(job,0),
                    definition==null?job.id:definition.name(),definition==null?"":definition.icon(),job.stockLimit));
        }
        if(!inspect){
            rows.sort((descending?order.reversed():order).thenComparing(familiesFirst));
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
        return new ProductionView.Mining(rows,start,listed.size(),cards,rated,available,recent?m.allocated:0,recent?m.paid:0,recent?m.reserved:0,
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
    public static boolean missingProcessor(CpuEntity cpu){
        for(var job:cpu.mining.jobs.values())if(job.enabled && (job.state.equals("Waiting for assigned card")
                || job.state.equals("Needs a Graphics Processor or a Matrix Processor")))return true;
        return false;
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
    public static void collect(AdvancedNetwork network,long now){
        var cpu=network.cpu();
        var mining=cpu.mining;
        if(mining.jobs.isEmpty()){
            if(mining.sampled>=0){network.workloads().forget(COORDINATOR);mining.sampled=-1;}
            return;
        }
        mining.paid=0;mining.reserved=0;mining.allocated=0;mining.sampled=now;
        var world=(ServerLevel)cpu.getLevel();
        if(!PowerSystem.canRun(world,cpu.getBlockPos())){
            for(var job:mining.jobs.values())job.release(cpu,false);
            mining.coordinateUntil=Long.MIN_VALUE;
            network.workloads().reserve(COORDINATOR,0,Wait.POWER);
            return;
        }
        UUID actor=cpu.ownerId();
        boolean partition=cpu.mounts.online(actor) && cpu.mounts.miningPartition();
        var ready=new ArrayList<Context>();
        boolean enabled=false,configured=false;
        for(var job:mining.jobs.values()){
            long window=now/20;
            if(job.window!=window){
                job.lastWindowWork=job.window==window-1?job.windowWork:0;
                job.windowWork=0;
                job.window=window;
            }
            var resource=resource(job.id);
            enabled|=job.enabled;
            configured|=job.enabled && resource!=null && resource.mineable();
            if(!job.enabled)job.state="Paused";
            else if(resource==null || !resource.mineable())job.state="Resource unavailable";
            else if(resource.signatureSizeMb()>SignaturePlatter.CAPACITY)job.state="Signature exceeds platter capacity";
            else if(!partition)job.state="Needs a Mining platter";
            else if(atStockLimit(cpu,actor,job))job.state="Stock limit reached";
            else if(MaterialData.miningDestination(cpu,actor,resource.signatureSizeMb())==null)job.state="Mining storage full";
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

        // The collector submits only jobs that can coordinate work and access an output platter.
        var miningCards=new ArrayList<GraphicsNode>();
        for(var position:cpu.formation().graphicsControllers().keySet()){
            var card=GraphicsNode.at(world,position);
            if(card!=null && card.shape()!=null && card.shape().valid() && card.permitted(actor)
                    && card.effective()>0 && card.shape().vram()>0)miningCards.add(card);
        }
        boolean runnable=ready.stream().anyMatch(context->context.target().progress>=context.resource().miningSteps()
                || miningCards.stream().anyMatch(card->context.resource().vramMb()<=card.shape().vram()
                    && (context.target().card.isEmpty() || context.target().card.equals(key(card.shape().controller())))));
        boolean memory=!runnable || network.reserveProduction(COORDINATOR,COORDINATOR_RAM_MB);
        if(!runnable)network.workloads().reserve(COORDINATOR,0,Wait.TURN);
        if(!memory || runnable && now>=mining.coordinateUntil && network.productionWork(COORDINATOR,1)==0){
            for(var context:ready){
                context.target().state=memory?"Waiting for CPU":"Waiting for RAM";
                context.target().release(cpu,false);
            }
            mining.coordinateUntil=Long.MIN_VALUE;
            return;
        }
        if(runnable && now>=mining.coordinateUntil)mining.coordinateUntil=now+20;
        for(var context:ready){
            var job=context.target();
            var resource=context.resource();
            if(job.progress>=resource.miningSteps()){
                mining.finish(network,context);
                job.release(cpu,false);
                continue;
            }
            var request=new GpuScheduler.Request(new GpuScheduler.Key(GpuScheduler.Kind.MINING,job.id),position(job.card),
                    job.assigned,job.priority-1,job.cap,resource.vramMb(),resource.miningSteps()-job.progress);
            network.gpu().mining(network,request,()->job.enabled && cpu.mounts.online(actor)
                    && !atStockLimit(cpu,actor,job) && MaterialData.miningDestination(cpu,actor,resource.signatureSizeMb())!=null,
                    result->mining.applyDispatch(network,context,result,now));
        }
    }

    private static Pos position(String card){
        if(card.isEmpty())return null;
        String[] xyz=card.split(",");
        return new Pos(Integer.parseInt(xyz[0]),Integer.parseInt(xyz[1]),Integer.parseInt(xyz[2]));
    }

    private void applyDispatch(AdvancedNetwork network,Context context,GpuWork.Result result,long now){
        var cpu=network.cpu();
        var job=context.target();
        var resource=context.resource();
        allocated+=result.granted().units();
        int work=result.paid().units();
        if(result.state()!=GpuWork.State.GRANTED){
            job.state=switch(result.state()){
                case PROCESSOR -> "Needs a Graphics Processor or a Matrix Processor";
                case CAPACITY -> "Needs "+ComputingResources.memory(resource.vramMb())+" VRAM on one card";
                case MEMORY -> "Waiting for "+ComputingResources.memory(resource.vramMb())+" of free VRAM on one card";
                case THERMAL -> "Waiting for GPU cooling";
                case POWER -> "Waiting for power";
                case BLOCKED -> atStockLimit(cpu,cpu.ownerId(),job)?"Stock limit reached":
                        MaterialData.miningDestination(cpu,cpu.ownerId(),resource.signatureSizeMb())==null
                                ?"Mining storage full":"Waiting for GPU";
                default -> job.card.isEmpty()?"Waiting for GPU":"Waiting for assigned card";
            };
            job.release(cpu,false);
            return;
        }
        job.assigned=result.card().pos();
        job.reservation=1;
        reserved+=resource.vramMb();
        if(work>0){
            paid+=work;job.progress+=work;job.windowWork+=work;
            network.workloads().gpuWork(COORDINATOR,result.paid().energyQuarters(),now);
            cpu.setChanged();
        }
        if(job.progress>=resource.miningSteps()){finish(network,context);return;}
        job.state=work>0?"Working":"Waiting for GPU processing capacity";
    }

    private void finish(AdvancedNetwork network,Context context){
        var cpu=network.cpu();
        var job=context.target();
        var resource=context.resource();
        if(atStockLimit(cpu,cpu.ownerId(),job)){job.state="Stock limit reached";return;}
        var disk=MaterialData.miningDestination(cpu,cpu.ownerId(),resource.signatureSizeMb());
        if(disk==null){job.state="Mining storage full";return;}
        if(network.productionWork(COORDINATOR,1)==0){job.state="Waiting for disk write";return;}
        if(disk.signatures().add(family(job.id),resource.signatureSizeMb())){
            disk.signaturesChanged();
            net.sprocketgames.mainframe.hardware.MainframeMilestones.award((ServerLevel)cpu.getLevel(),cpu.ownerId(),net.sprocketgames.mainframe.hardware.MainframeMilestones.NUMBER_CRUNCHER);
            cpu.mounts.signatureChanged(disk,null);
            job.progress=0;job.state="Working";
            cpu.setChanged();
        }
    }

    private static boolean atStockLimit(CpuEntity cpu,UUID actor,Target job){
        return job.stockLimit>0 && MaterialData.count(cpu,actor,family(job.id))>=job.stockLimit;
    }


    record Setting(String item,boolean enabled,int priority,String card,int cap,boolean conflict,int stockLimit){
        Setting(String item,boolean enabled,int priority,String card,int cap,boolean conflict){
            this(item,enabled,priority,card,cap,conflict,0);
        }
    }

    List<Setting> settings(){
        if(unreadable!=null)throw new IllegalArgumentException("Unreadable mining settings");
        return jobs.values().stream().map(MiningService::setting).toList();
    }

    private static Setting setting(Target job){
        return new Setting(job.id,job.enabled,job.priority,job.card,job.cap,job.conflict,job.stockLimit);
    }

    List<MiningUpgrade.Note> upgradeNotes(){return upgradeNotes;}
    boolean upgraded(){return upgraded;}

    static MiningService configured(List<Setting> settings,List<MiningUpgrade.Note> notes,boolean legacy){
        if(settings.size()>MAX_TARGETS)throw new IllegalArgumentException("Too many mining targets");
        var mining=new MiningService();
        settings.forEach(mining::add);
        if(legacy)mining.applyUpgrade();
        else mining.upgradeNotes=notes;
        return mining;
    }

    static void validate(Setting setting){
        if(setting.item().length()>256 || !MiningPlatform.id(setting.item()).toString().equals(setting.item())
                || setting.priority()<1 || setting.priority()>9 || setting.cap()<1 || setting.cap()>100
                || setting.enabled() && setting.conflict() || setting.stockLimit()<0 || setting.stockLimit()>1_000_000)
            throw new IllegalArgumentException("Invalid mining target");
        if(!setting.card().isEmpty()){
            String[] xyz=setting.card().split(",",-1);
            if(xyz.length!=3 || setting.card().length()>64)throw new IllegalArgumentException("Invalid card binding");
            for(String coordinate:xyz)Integer.parseInt(coordinate);
        }
    }

    private Target add(Setting setting){
        validate(setting);
        var job=new Target(setting.item());
        job.enabled=setting.enabled();job.priority=setting.priority();job.card=setting.card();
        job.cap=setting.cap();job.conflict=setting.conflict();job.stockLimit=setting.stockLimit();
        if(jobs.putIfAbsent(job.id,job)!=null)throw new IllegalArgumentException("Repeated mining target");
        return job;
    }

    private void applyUpgrade(){
        var migration=MiningUpgrade.migrate(jobs.values().stream()
                .map(job->new MiningUpgrade.Note("",setting(job),job.progress,false)).toList());
        jobs.clear();
        migration.settings().forEach(this::add);
        upgradeNotes=migration.notes();
        upgraded=true;
    }

    void upgrade(CpuEntity cpu){
        if(oldCheckpoint==null)return;
        applyUpgrade();
        oldCheckpoint=null;
        cpu.setChanged();
    }

    void retainWorldState(MiningService previous){
        upgraded|=previous.upgraded;
        var notes=new LinkedHashSet<>(previous.upgradeNotes);
        for(var note:upgradeNotes){
            if(notes.size()>=MiningUpgrade.MAX_NOTES)break;
            if(note.work()==0 && notes.stream().anyMatch(old->old.family().equals(note.family())
                    && old.old().equals(note.old()) && old.conflict()==note.conflict()))continue;
            notes.add(note);
        }
        upgradeNotes=List.copyOf(notes);
        for(var target:jobs.values()){
            var old=previous.jobs.get(target.id);
            if(old!=null)target.progress=old.progress;
        }
    }

    byte[] save(){
        if(unreadable!=null)return unreadable;
        if(oldCheckpoint!=null)return oldCheckpoint;
        try{
            var bytes=new ByteArrayOutputStream();
            try(var out=new DataOutputStream(bytes)){
                out.writeInt(5);out.writeInt(cursor);out.writeInt(jobs.size());
                for(var j:jobs.values()){
                    out.writeUTF(j.id);out.writeBoolean(j.enabled);out.writeByte(j.priority);out.writeInt(j.progress);
                    out.writeUTF(j.card);out.writeByte(j.cap);out.writeBoolean(j.assigned!=null);
                    if(j.assigned!=null){
                        out.writeInt(j.assigned.x());out.writeInt(j.assigned.y());out.writeInt(j.assigned.z());out.writeLong(j.reservation);
                    }
                    out.writeBoolean(j.conflict);out.writeInt(j.stockLimit);
                }
                out.writeBoolean(upgraded);
                MiningUpgrade.writeNotes(out,upgradeNotes,false);
            }
            return bytes.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }

    void load(byte[] bytes){
        jobs.clear();unreadable=null;oldCheckpoint=null;upgraded=false;upgradeNotes=List.of();
        if(bytes.length==0)return;
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            int version=in.readInt();
            if(version<1 || version>5)throw new IOException("Unknown mining checkpoint version");
            cursor=in.readInt();int n=in.readInt();
            if(n<0 || n>MAX_TARGETS)throw new IOException("Invalid mining job count");
            for(int i=0;i<n;i++){
                String id=in.readUTF();
                boolean enabled=in.readBoolean();
                int priority=MiningUpgrade.readPriority(in,version<5),progress=in.readInt();
                String card=in.readUTF();
                int cap=in.readUnsignedByte();
                Pos assigned=null;
                long reservation=0;
                if(version>=2 && in.readBoolean()){
                    assigned=new Pos(in.readInt(),in.readInt(),in.readInt());
                    reservation=in.readLong();
                }
                var job=add(new Setting(id,enabled,priority,card,cap,version>=3 && in.readBoolean(),version>=4?in.readInt():0));
                if(progress<0 || reservation<0 || reservation==Long.MAX_VALUE)throw new IOException("Invalid mining progress");
                job.progress=progress;
                if(version>=3){
                    job.assigned=assigned;
                }
            }
            if(version>=3){
                upgraded=in.readBoolean();
                upgradeNotes=MiningUpgrade.readNotes(in,false,version<5);
            }
            if(in.available()!=0)throw new IOException("Unexpected trailing mining checkpoint");
            if(version<3)oldCheckpoint=bytes;
        }catch(IOException | RuntimeException e){
            jobs.clear();unreadable=bytes;
            com.mojang.logging.LogUtils.getLogger().error("Unreadable mining checkpoints",e);
        }
    }
}
