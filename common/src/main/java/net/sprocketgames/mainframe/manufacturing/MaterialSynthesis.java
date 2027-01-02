package net.sprocketgames.mainframe.manufacturing;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.MaterialDataStorage.Signature;
import net.sprocketgames.mainframe.core.ProductionMonitor.MinuteOutput;
import net.sprocketgames.mainframe.hardware.MaterialCatalogue;
import net.sprocketgames.mainframe.hardware.MaterialCatalogue.Material;
import net.sprocketgames.mainframe.hardware.BiologicalCatalogue;
import net.sprocketgames.mainframe.hardware.MaterialData;
import net.sprocketgames.mainframe.hardware.MaterialResearch;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.terminal.ProductionView;

/** Owns family-based production and CPU-only redemption in the same physical output buffers. */
final class MaterialSynthesis {
    private static final int MAX_CONFIGS=4096, MAX_BUFFERS=256;

    static final class Saved {
        Set<Kind> manualInputs=EnumSet.noneOf(Kind.class);
        Map<String,Run> runs=new TreeMap<>();
        Pos card;
        int turn;
        boolean imported;

        boolean valid(){
            return manualInputs!=null && manualInputs.stream().allMatch(kind->kind==Kind.DIMENSIONAL || kind==Kind.REAGENT)
                    && runs!=null && runs.size()<=MAX_CONFIGS && runs.entrySet().stream().allMatch(e->e.getKey().length()<=256
                    && e.getValue()!=null && e.getValue().valid());
        }
    }
    static final class Run {
        UUID operator;
        boolean enabled,matrixContributed;
        int priority=5,gpu,chamber;
        long cpu,batch,completed;
        String recipe;
        transient String status;
        transient long displayedGoal;
        transient boolean calibrationMissing;
        transient int blockedYield;
        transient MinuteOutput output;

        boolean valid(){
            return (!enabled || operator!=null) && priority>=1 && priority<=9
                    && cpu>=0 && gpu>=0 && batch>=0 && completed>=0 && (recipe==null || recipe.length()<=2048);
        }
        double rate(long now){
            return output==null?0:output.rate(now);
        }
        void produced(long now,int count){
            if(output==null)output=new MinuteOutput();
            output.completed(now,count);
        }
    }
    record ModuleSlot(String id,int index,InjectorEntity module,int slot) {}
    private record Setup(boolean known,boolean connector,Map<Kind,BlockPos> installed,Set<String> enabled,String calibration,
                         InjectorEntity field) {}
    record Legacy(String output,int work,Signature signature) {}
    private record Operation(Material material,Signature signature,int quantity,int initialCpu,int gpu,long finalCpu,int yield,String key) {
        long totalCpu(){return initialCpu+finalCpu;}
        int minMips(){return material==null?0:material.simulation().minMips();}
        boolean matches(String stored){
            if(key.equals(stored))return true;
            if(stored==null)return false;
            if(material==null)return previousCost(key,stored);
            // An earlier family key included VRAM between GPU work and yield.
            var fields=stored.split("\\|",-1);
            if(fields.length==11)stored=String.join("|",Arrays.copyOf(fields,8))+"|"+fields[9]+"|"+fields[10];
            return key.equals(stored) || previousCost(key,stored);
        }

        // The 0.4.1 routes only increase Work. Credit already paid Work without changing inputs or yields.
        private static boolean previousCost(String current,String saved){
            if(current.startsWith("legacy|")){
                return previousSuffix(current,saved,"|mainframe:material/palestone|840","|mainframe:material/palestone|560")
                        || previousSuffix(current,saved,"|mainframe:material/cinderstone|1930","|mainframe:material/cinderstone|1450")
                        || previousSuffix(current,saved,"|mainframe:material/null_quartz_ore|4900","|mainframe:material/null_quartz_ore|2950");
            }
            if(current.startsWith("family|mainframe:material/palestone|"))
                return previousSuffix(current,saved,"|3600|4|840","|3600|4|560");
            if(current.startsWith("family|mainframe:material/cinderstone|"))
                return previousSuffix(current,saved,"|19400|2|1930","|10800|2|1450");
            return current.startsWith("family|mainframe:material/null_quartz_ore|")
                    && previousSuffix(current,saved,"|48000|2|4900","|14800|2|2950");
        }

        private static boolean previousSuffix(String current,String saved,String revised,String original){
            return current.endsWith(revised) && saved.endsWith(original)
                    && current.length()-revised.length()==saved.length()-original.length()
                    && current.regionMatches(0,saved,0,current.length()-revised.length());
        }
    }
    private record OutputWrite(int index,ItemStack stack) {}
    private record Available(Material material,boolean compatible,boolean locked,List<Legacy> legacy,int familyCount,int legacyCount) {
        boolean active(){return compatible && !locked || !legacy.isEmpty();}
        boolean listed(){return compatible || !legacy.isEmpty();}
    }

    private final MachineEntity machine;
    private long lastPaid=Long.MIN_VALUE;
    MaterialSynthesis(MachineEntity machine){this.machine=machine;}
    private Saved saved(){return machine.settings.synthesis;}
    List<net.sprocketgames.mainframe.terminal.StationPacket.Work> workRows(){
        return saved().runs.entrySet().stream().limit(16).map(entry->{
            var run=entry.getValue();
            return new net.sprocketgames.mainframe.terminal.StationPacket.Work(entry.getKey(),run.cpu+run.gpu,
                    run.displayedGoal,run.completed,"working".equals(liveStatus(entry.getKey(),run)));
        }).toList();
    }
    boolean acceptsAutomation(Kind module){return !saved().manualInputs.contains(module);}
    boolean working(ServerLevel world){return lastPaid!=Long.MIN_VALUE && world.getGameTime()-lastPaid<=3;}
    int configuredJobs(){return saved().imported?saved().runs.size():(int)machine.settings.jobs.stream().filter(Objects::nonNull).count();}
    void recipeTargets(ServerLevel level,AdvancedNetwork host,UUID binding,UUID viewer,Set<String> wanted,List<ManufacturingService.Target> result){
        var lookup=workLookup(level,host,viewer,setup(level,viewer));
        saved().runs.forEach((output,run)->{
            if(MaterialCatalogue.concealed(level,viewer,output) || wanted!=null && !wanted.contains(output))return;
            boolean available=lookup.apply(output,run)!=null;
            result.add(ManufacturingService.target(machine,binding,output,output,available));
        });
    }
    private String liveStatus(String output,Run run){
        if("output_full".equals(run.status) && run.blockedYield>0 && planOutput(output,run.blockedYield)!=null)return "waiting";
        return run.status;
    }
    boolean outputsFull(){
        boolean blocked=false;
        for(var entry:saved().runs.entrySet()){
            var run=entry.getValue();
            if(!run.enabled || machine.monitor.recipePaused(entry.getKey()) || run.batch>0 && run.completed>=run.batch)continue;
            if(!"output_full".equals(liveStatus(entry.getKey(),run)))return false;
            blocked=true;
        }
        return blocked;
    }
    int condition(net.sprocketgames.mainframe.core.StarterRule.Input input){
        int paused=0;
        for(var entry:saved().runs.entrySet()){
            var run=entry.getValue();
            if(!run.enabled || machine.monitor.recipePaused(entry.getKey())){paused++;continue;}
            if((run.batch==0 || run.completed<run.batch) && net.sprocketgames.mainframe.core.ProductionMonitor.waiting(input,liveStatus(entry.getKey(),run)))return 1;
        }
        return input==net.sprocketgames.mainframe.core.StarterRule.Input.MANUFACTURING_PAUSED?paused:0;
    }
    void observeFaults(net.sprocketgames.mainframe.core.FaultTracker.Frame frame){
        for(var entry:saved().runs.entrySet()){
            var run=entry.getValue();
            if(!run.enabled || machine.monitor.recipePaused(entry.getKey()) || run.batch>0 && run.completed>=run.batch)continue;
            var issue=net.sprocketgames.mainframe.core.FaultTracker.manufacturing(
                    run.calibrationMissing && "incompatible".equals(run.status)?"calibration":liveStatus(entry.getKey(),run));
            if(issue!=null)frame.warn(issue);
        }
    }
    Set<String> statuses(){
        if(machine.getLevel() instanceof ServerLevel world && working(world))return Set.of("Working");
        if(machine.monitor.hasRecipeHolds()){
            boolean held=false;
            for(var entry:saved().runs.entrySet()){
                var run=entry.getValue();
                if(!run.enabled || run.batch>0 && run.completed>=run.batch)continue;
                if(!machine.monitor.recipePaused(entry.getKey()))return Set.of("Waiting for material synthesis");
                held=true;
            }
            if(held)return Set.of("Recipe paused");
        }
        return Set.of("Waiting for material synthesis");
    }

    static Legacy resolve(String id){
        var material=MaterialCatalogue.materials().get(id);
        if(material!=null && !material.pending())
            return new Legacy(material.output(),material.synthesisWork(),new Signature(
                    net.sprocketgames.mainframe.core.MaterialDataStorage.Kind.MATERIAL,id));
        var older=net.sprocketgames.mainframe.hardware.MiningCatalogue.synthesis().get(id);
        return older==null || !older.available()?null:new Legacy(older.item(),older.synthesisSteps(),new Signature(
                net.sprocketgames.mainframe.core.MaterialDataStorage.Kind.LEGACY,id));
    }

    private static Operation redemption(Legacy legacy){
        return new Operation(null,legacy.signature(),1,0,0,legacy.work(),1,
                "legacy|"+legacy.signature().kind()+"|"+legacy.signature().id()+"|"+legacy.work());
    }

    void importReleasedJobs(){
        if(saved().imported)return;
        saved().imported=true;
        for(var job:machine.settings.jobs){
            if(job==null)continue;
            var legacy=resolve(job.id);
            String output=!job.output.isEmpty()?MachineEntity.item(job.output):legacy==null?job.id:legacy.output();
            if(!saved().runs.containsKey(output)){
                var run=new Run();
                run.enabled=job.enabled && machine.ownerId()!=null;
                run.operator=machine.ownerId();
                run.priority=1+4*job.priority;
                run.batch=job.batch;
                run.completed=job.produced;
                if(legacy!=null && output.equals(legacy.output())){
                    run.recipe=redemption(legacy).key();
                    run.cpu=Math.min(legacy.work(),job.progress);
                }
                saved().runs.put(output,run);
            }
            job.id=output;
        }
        machine.setChanged();
    }

    int outputSlot(String output){
        for(int i=1;i<machine.size();i+=2){
            var job=machine.at(i);
            if(job!=null && job.id.equals(output) && !machine.stack(i).isEmpty())return i;
        }
        return -1;
    }

    private BiFunction<String,Run,Operation> workLookup(ServerLevel world,AdvancedNetwork host,UUID actor,Setup setup){
        if(machine.biological())return (output,run)->{
            var recipe=BiologicalCatalogue.unlocked(world,actor,output);
            if(recipe==null)return null;
            var route=BiologicalCatalogue.route(recipe);
            return matches(route,setup)?familyOperation(route):null;
        };
        var stock=MaterialData.redemptionStock(host.cpu(),actor);
        if(!stock.isEmpty()){
            var rows=available(world,actor,setup,stock);
            return (output,run)->{
                var row=rows.get(output);
                return row!=null && row.active()?operation(row,run):null;
            };
        }
        // Without a competing redemption, the pooled stock check decides actual availability.
        return (output,run)->{
            var material=MaterialCatalogue.routeForOutput(output);
            return material!=null && matches(material,setup) && MaterialResearch.unlocked(world,actor,material)
                    ?familyOperation(material):null;
        };
    }

    private Map<String,Available> available(ServerLevel world,AdvancedNetwork host,UUID actor,Setup setup){
        if(machine.biological()){
            var rows=new TreeMap<String,Available>();
            var stock=MaterialData.biologicalStock(host==null?null:host.cpu(),actor);
            for(var display:BiologicalCatalogue.visible(world,actor)){
                var route=BiologicalCatalogue.route(display.recipe());
                // Keep the same first discovered route that unlocked() uses for processing.
                var previous=rows.get(route.output());
                if(previous!=null && (!previous.locked() || !display.known()))continue;
                rows.put(route.output(),new Available(route,matches(route,setup),!display.known(),List.of(),
                        stock.getOrDefault(input(route),0),0));
            }
            return rows;
        }
        return available(world,actor,setup,MaterialData.stock(host==null?null:host.cpu(),actor));
    }

    private Map<String,Available> available(ServerLevel world,UUID actor,Setup setup,Map<Signature,Integer> stock){
        var legacy=new HashMap<String,List<Legacy>>();
        for(var entry:stock.entrySet()){
            if(entry.getKey().kind()==net.sprocketgames.mainframe.core.MaterialDataStorage.Kind.FAMILY || entry.getValue()<=0)continue;
            var key=entry.getKey();
            Legacy route;
            if(key.kind()==net.sprocketgames.mainframe.core.MaterialDataStorage.Kind.LEGACY){
                var definition=net.sprocketgames.mainframe.hardware.MiningCatalogue.synthesis().get(key.id());
                route=definition==null || !definition.available()?null:new Legacy(definition.item(),definition.synthesisSteps(),key);
            }else{
                var material=MaterialCatalogue.materials().get(key.id());
                route=material==null || material.pending()?null:new Legacy(material.output(),material.synthesisWork(),key);
            }
            if(route!=null)legacy.computeIfAbsent(route.output(),unused->new ArrayList<>()).add(route);
        }
        legacy.values().forEach(routes->routes.sort(Comparator.comparing(route->route.signature().id())));
        var rows=new TreeMap<String,Available>();
        for(var material:MaterialCatalogue.routesByFamily()){
            var routes=legacy.remove(material.output());
            rows.put(material.output(),new Available(material,matches(material,setup),!MaterialResearch.unlocked(world,actor,material),
                    routes==null?List.of():routes,stock.getOrDefault(input(material),0),legacyCount(routes,stock)));
        }
        legacy.forEach((output,routes)->rows.put(output,new Available(null,false,false,routes,0,legacyCount(routes,stock))));
        for(var job:machine.settings.jobs){
            if(job!=null && !job.output.isEmpty())rows.putIfAbsent(job.id,new Available(null,false,false,List.of(),0,0));
        }
        rows.keySet().removeIf(output->MaterialCatalogue.concealed(world,actor,output));
        return rows;
    }
    private static int legacyCount(List<Legacy> routes,Map<Signature,Integer> stock){
        return routes==null?0:routes.stream().mapToInt(route->stock.getOrDefault(route.signature(),0)).sum();
    }

    private static Signature input(Material material){
        return new Signature(net.sprocketgames.mainframe.core.MaterialDataStorage.Kind.FAMILY,material.simulation().family());
    }

    private static Operation familyOperation(Material material){
        var sim=material.simulation();
        return new Operation(material,input(material),sim.signatures(),sim.cpuWork(),sim.gpuWork(),
                (long)material.synthesisWork()*sim.yield(),sim.yield(),"family|"+material.id()+"|"+sim.family()+"|"+sim.signatures()
                +"|"+new TreeSet<>(sim.attachments())+"|"+sim.calibration()
                +"|"+sim.cpuWork()+"|"+sim.gpuWork()+"|"+sim.yield()+"|"+material.synthesisWork());
    }

    private static Operation operation(Available available,Run run){
        Operation family=null;
        if(available.compatible() && !available.locked()){
            family=familyOperation(available.material());
            if(family.matches(run.recipe) && available.familyCount()>=family.quantity())return family;
        }
        Operation first=null;
        for(var legacy:available.legacy()){
            var operation=redemption(legacy);
            if(operation.matches(run.recipe))return operation;
            if(first==null)first=operation;
        }
        return first==null?family:first;
    }
    private Setup setup(ServerLevel world,UUID actor){
        var topology=MachineAttachment.assembly(world,machine.getBlockPos(),actor);
        var modules=topology.modules();
        var active=modules.keySet().stream()
                .map(kind->kind.id).collect(Collectors.toUnmodifiableSet());
        var field=module(world,modules,Kind.FIELD);
        var transposer=module(world,modules,Kind.DIMENSIONAL);
        return new Setup(topology.known(),topology.connectorCount()>0,modules,active,transposer==null?"none":transposer.calibration(),field);
    }
    private InjectorEntity module(ServerLevel world,Map<Kind,BlockPos> modules,Kind kind){
        var pos=modules.get(kind);
        return pos==null?null:
                world.getBlockEntity(pos) instanceof InjectorEntity entity && entity.module==kind && !entity.isRemoved()?entity:null;
    }
    private static boolean matches(Material material,Setup setup){
        var route=material.simulation();
        return setup.known() && !material.pending() && setup.enabled().containsAll(route.attachments())
                && (route.calibration().equals("none") || route.calibration().equals(setup.calibration()));
    }
    private static String needs(Setup setup,Material material){
        if(material.simulation().attachments().contains(Kind.FIELD.id) && (setup.field()==null || !setup.field().powered()))return "field_power";
        return null;
    }
    private static String cardId(Pos card){return card==null?"":card.x()+","+card.y()+","+card.z();}
    private static Pos parseCard(String value){
        var parts=value.split(",",-1);
        if(parts.length!=3 || value.length()>40)throw new IllegalArgumentException("Invalid GPU position");
        return new Pos(Integer.parseInt(parts[0]),Integer.parseInt(parts[1]),Integer.parseInt(parts[2]));
    }

    List<ModuleSlot> slots(ServerLevel world,UUID actor){
        var topology=MachineAttachment.assembly(world,machine.getBlockPos(),actor);
        if(!topology.known())return List.of();
        var slots=new ArrayList<ModuleSlot>(1);
        var calibration=topology.modules().get(Kind.DIMENSIONAL);
        if(calibration!=null && world.getBlockEntity(calibration) instanceof InjectorEntity transposer){
            slots.add(new ModuleSlot(":calibration",1,transposer,0));
        }
        return slots;
    }


    private static boolean meetsMinimumMips(AdvancedNetwork host,Operation operation){
        var formation=host.cpu().formation();
        return operation.material()==null
                || operation.material().simulation().meetsMinimumMips(formation==null?0:formation.processing());
    }

    private static String mipsStatus(Operation operation){
        return "Requires "+operation.minMips()+" MIPS";
    }

    ProductionView.Synthesis view(ServerLevel world,AdvancedNetwork host,UUID viewer){
        importReleasedJobs();
        var setup=setup(world,viewer);
        var modules=new ArrayList<ProductionView.SynthesisModule>();
        if(setup.connector())modules.add(new ProductionView.SynthesisModule(Kind.CONNECTOR.id,false));
        setup.installed().keySet().stream().sorted().forEach(kind->
                modules.add(new ProductionView.SynthesisModule(kind.id,acceptsAutomation(kind))));
        var entries=available(world,host,viewer,setup);
        String status=!setup.known()?"attachments":setup.enabled().contains(Kind.DIMENSIONAL.id) && setup.calibration().equals("none")?"calibration":
                entries.values().stream().anyMatch(Available::listed)?"ready":"invalid_setup";
        List<ProductionView.SynthesisRow> rows=new ArrayList<>();
        var ordered=entries.entrySet().stream()
                .filter(entry->!entry.getValue().locked() || !entry.getValue().legacy().isEmpty())
                .sorted(Comparator.comparing(entry->!saved().runs.containsKey(entry.getKey()) && outputSlot(entry.getKey())<0)).limit(MAX_BUFFERS)
                .sorted(Map.Entry.comparingByKey()).toList();
        for(var entry:ordered){
            String output=entry.getKey();
            var available=entry.getValue();
            var run=saved().runs.getOrDefault(output,new Run());
            var operation=operation(available,run);
            var material=available.material();
            boolean same=operation!=null && operation.matches(run.recipe);
            boolean locked=available.compatible() && available.locked() && !available.active();
            String state=locked?"locked":!available.active()?"incompatible":
                    host!=null && host.cpu()!=null && operation!=null && !meetsMinimumMips(host,operation)?mipsStatus(operation):
                    !run.enabled?"paused":
                    run.batch>0 && run.completed>=run.batch?"batch_complete":
                    host==null || host.cpu()==null?"disconnected":host.manufacturingCapacity()==0?"cpu_power":
                    machine.monitor.paused()?machine.monitor.manualPause()?"manual_hold":"automation_paused":
                    machine.monitor.recipePaused(output)?"recipe_paused":
                    run.status==null || run.status.startsWith("Requires ") || !same && run.status.equals("working")?"waiting":liveStatus(output,run);
            rows.add(new ProductionView.SynthesisRow(output,material==null?"":material.id(),available.active(),locked,run.enabled,
                    run.priority,run.batch,run.completed,same?run.cpu:0,operation==null?0:operation.totalCpu(),
                    same?run.gpu:0,operation==null?0:operation.gpu(),available.familyCount(),available.legacyCount(),
                    operation!=null && operation.material()==null,run.rate(world.getGameTime()),state,run.chamber,run.enabled || run.chamber>0 || outputSlot(output)>=0 && !machine.stack(outputSlot(output)).isEmpty()));
        }
        var cpu=host==null?null:host.cpu();
        var cards=cpu==null || cpu.formation()==null?List.<ProductionView.SynthesisCard>of():
                cpu.formation().graphicsControllers().keySet().stream().sorted(Comparator.comparing(MaterialSynthesis::cardId))
                        .limit(32).map(pos->new ProductionView.SynthesisCard(cardId(pos),
                                net.sprocketgames.mainframe.hardware.AssemblyIdentity.name(cpu,"graphics",
                                        new BlockPos(pos.x(),pos.y(),pos.z())))).toList();
        boolean fieldPowered=setup.field()!=null && setup.field().powered();
        return new ProductionView.Synthesis(status,List.copyOf(modules),fieldPowered,rows,cards,cardId(saved().card));
    }

    boolean edit(ServerLevel world,UUID actor,String key,String op,String value){
        importReleasedJobs();
        var setup=setup(world,actor);
        if(op.equals("attachment_input")){
            var kind=setup.installed().keySet().stream().filter(candidate->candidate.id.equals(key)).findFirst().orElse(null);
            if(!setup.known() || kind==null || !value.equals("true") && !value.equals("false"))return false;
            if(kind!=Kind.DIMENSIONAL)return false;
            if(value.equals("true"))saved().manualInputs.remove(kind);else saved().manualInputs.add(kind);
            machine.setChanged();
            return true;
        }
        var host=AdvancedNetwork.manufacturingHost(machine,actor);
        if(op.equals("synthesis_card")){
            if(!value.isEmpty()){
                var cpu=host==null?null:host.cpu();
                if(cpu==null || cpu.formation()==null)return false;
                try{
                    var card=parseCard(value);
                    if(!cpu.formation().graphicsControllers().containsKey(card))return false;
                    saved().card=card;
                }catch(IllegalArgumentException invalid){return false;}
            }else saved().card=null;
            machine.setChanged();
            return true;
        }
        var available=available(world,host,actor,setup).get(key);
        if(available==null || available.locked() && available.legacy().isEmpty())return false;
        if(op.equals("chamber")){
            if(!value.matches("[0-4]"))return false;
            int slot=Integer.parseInt(value);
            var selected=saved().runs.getOrDefault(key,new Run());
            if(slot==0){
                selected.enabled=false;
            }else{
                if(!saved().runs.containsKey(key) && saved().runs.size()>=MAX_CONFIGS)return false;
                if(saved().runs.entrySet().stream().anyMatch(e->!e.getKey().equals(key) && e.getValue().chamber==slot))return false;
                if(!selected.enabled && saved().runs.values().stream().filter(r->r.enabled).count()>=4)return false;
                selected.operator=actor;
                selected.enabled=true;
            }
            selected.chamber=slot;
            selected.status=null;
            saved().runs.put(key,selected);
            machine.setChanged();
            return true;
        }
        if(!available.active() && !op.equals("enabled"))return false;
        var run=saved().runs.getOrDefault(key,new Run());
        if(!saved().runs.containsKey(key) && saved().runs.size()>=MAX_CONFIGS)return false;
        try{
            switch(op){
                case "enabled" -> {
                    if(!value.equals("true") && !value.equals("false"))return false;
                    if(value.equals("true") && !run.enabled && saved().runs.values().stream().filter(r->r.enabled).count()>=4)return false;
                    run.enabled=value.equals("true");
                    if(run.enabled)run.operator=actor;
                }
                case "priority" -> {int priority=Integer.parseInt(value);if(priority<1 || priority>9)return false;run.priority=priority;}
                case "batch" -> {
                    var operation=operation(available,run);
                    if(operation==null)return false;
                    run.batch=net.sprocketgames.mainframe.core.ProductionWork.batchTarget(Long.parseLong(value),operation.yield());
                    run.completed=0;
                }
                default -> {return false;}
            }
        }catch(IllegalArgumentException | ArithmeticException invalid){return false;}
        run.status=null;
        saved().runs.put(key,run);
        machine.setChanged();
        return true;
    }

    int visit(ServerLevel world,AdvancedNetwork host,int allowance,IntUnaryOperator fund,BooleanSupplier admit){
        if(host==null || host.cpu()==null)return 0;
        importReleasedJobs();
        var candidates=saved().runs.entrySet().stream().filter(entry->entry.getValue().enabled && !machine.monitor.recipePaused(entry.getKey()))
                .sorted(Comparator.<Map.Entry<String,Run>>comparingInt(entry->entry.getValue().priority).reversed()
                        .thenComparing(Map.Entry::getKey)).toList();
        if(candidates.isEmpty())return 0;
        int total=candidates.stream().mapToInt(entry->entry.getValue().priority).sum();
        int ticket=Math.floorMod(saved().turn++,total);
        int start=0;
        while(ticket>=candidates.get(start).getValue().priority)ticket-=candidates.get(start++).getValue().priority;
        var setups=new HashMap<UUID,Setup>();
        var lookups=new HashMap<UUID,BiFunction<String,Run,Operation>>();
        for(int offset=0;offset<candidates.size();offset++){
            var entry=candidates.get((start+offset)%candidates.size());
            var run=entry.getValue();
            String output=entry.getKey();
            if(run.batch>0 && run.completed>=run.batch){run.status="batch_complete";continue;}
            if(!machine.allowed(run.operator)){run.status="access";continue;}
            var setup=setups.computeIfAbsent(run.operator,actor->setup(world,actor));
            var operation=lookups.computeIfAbsent(run.operator,actor->workLookup(world,host,actor,setup)).apply(output,run);
            if(operation==null){
                run.calibrationMissing=setup.enabled().contains(Kind.DIMENSIONAL.id) && setup.calibration().equals("none");
                run.status="incompatible";continue;
            }
            if(!meetsMinimumMips(host,operation)){run.status=mipsStatus(operation);continue;}
            var material=operation.material();
            String missing=material==null?null:needs(setup,material);
            if(missing!=null){run.status=missing;continue;}
            if(planOutput(output,operation.yield())==null){run.blockedYield=operation.yield();run.status="output_full";continue;}
            if(machine.biological() && !ingredient(world,run.operator,output,false)){run.status="no_input";continue;}
            var shortage=MaterialData.shortage(host.cpu(),run.operator,operation.signature(),operation.quantity(),machine.biological());
            if(shortage!=null){run.status=shortage;continue;}
            return advance(world,host,allowance,fund,admit,run,output,operation,setup);
        }
        return 0;
    }

    private int advance(ServerLevel world,AdvancedNetwork host,int allowance,IntUnaryOperator fund,BooleanSupplier admit,
                        Run run,String output,Operation operation,Setup setup){
        if(!admit.getAsBoolean()){run.status="ram";return 0;}
        if(!operation.key().equals(run.recipe)){
            if(!operation.matches(run.recipe)){
                run.cpu=run.gpu=0;
                run.matrixContributed=false;
            }
            run.recipe=operation.key();
            machine.setChanged();
        }
        UUID actor=run.operator;
        Material material=operation.material();
        Pos card=saved().card;
        BooleanSupplier ready=()->!machine.monitor.paused() && !machine.monitor.recipePaused(output) && run.enabled && actor.equals(run.operator) && machine.allowed(actor)
                && (run.batch==0 || run.completed<run.batch) && MaterialData.shortage(host.cpu(),actor,operation.signature(),operation.quantity(),machine.biological())==null
                && AdvancedNetwork.manufacturingHost(machine,actor)==host && meetsMinimumMips(host,operation)
                && net.sprocketgames.mainframe.hardware.power.PowerSystem.canRun(world,host.cpu().getBlockPos())
                && planOutput(output,operation.yield())!=null
                && (material==null?legacyUnchanged(operation,output):Objects.equals(card,saved().card)
                && (machine.biological()?ingredient(world,actor,output,false)
                :MaterialCatalogue.materials().get(material.id())==material && MaterialResearch.unlocked(world,actor,material))
                && setup.equals(setup(world,actor)) && needs(setup,material)==null);
        if(!ready.getAsBoolean()){run.status="blocked";return 0;}
        long goal=run.gpu<operation.gpu()?operation.initialCpu():operation.totalCpu();
        run.displayedGoal=operation.totalCpu()+operation.gpu();
        int want=(int)Math.min(allowance,Math.max(0,goal-run.cpu));
        int paid=want>0?fund.applyAsInt(want):0;
        if(paid>0){
            machine.monitor.paid(world.getGameTime(),paid,0,true);
            run.cpu+=paid;
            productive(world,setup,operation);
        }
        if(run.gpu>=operation.gpu()){
            run.status=paid>0?"working":"cpu";
            if(run.cpu>=operation.totalCpu())finish(world,host,run,output,operation,setup,ready);
            return paid;
        }
        if(run.cpu<operation.initialCpu()){run.status=paid>0?"working":"cpu";return paid;}
        run.status="gpu_turn";
        host.gpu().synthesis(host,machine,output,card,run.priority-1,100,
                operation.gpu()-run.gpu,ready,result->{
                    int work=result.paid().units();
                    if(work==0){run.status="gpu_"+result.state().name().toLowerCase(Locale.ROOT);return;}
                    machine.monitor.paid(world.getGameTime(),0,work,paid==0);
                    run.gpu+=work;
                    if(result.paid().matrix()>0)run.matrixContributed=true;
                    productive(world,setup,operation);
                    run.status="working";
                });
        return paid;
    }

    private static boolean legacyUnchanged(Operation operation,String output){
        var signature=operation.signature();
        if(signature.kind()==net.sprocketgames.mainframe.core.MaterialDataStorage.Kind.MATERIAL){
            var material=MaterialCatalogue.materials().get(signature.id());
            return material!=null && !material.pending() && output.equals(material.output()) && operation.finalCpu()==material.synthesisWork();
        }
        var entry=net.sprocketgames.mainframe.hardware.MiningCatalogue.synthesis().get(signature.id());
        return entry!=null && entry.available() && output.equals(entry.item()) && operation.finalCpu()==entry.synthesisSteps();
    }

    private boolean ingredient(ServerLevel world,UUID actor,String output,boolean take){
        var recipe=BiologicalCatalogue.unlocked(world,actor,output);
        if(recipe==null)return false;
        if(recipe.input().isEmpty())return true;
        var item=ProductionCatalogue.stack(recipe.input(),1).getItem();
        int remaining=recipe.inputCount();
        for(var stack:machine.supply){
            if(!stack.is(item))continue;
            int count=Math.min(remaining,stack.getCount());
            remaining-=count;
            if(take)stack.shrink(count);
            if(remaining==0)return true;
        }
        return false;
    }

    private void finish(ServerLevel world,AdvancedNetwork host,Run run,String output,Operation operation,Setup setup,BooleanSupplier ready){
        if(!ready.getAsBoolean()){run.status="blocked";return;}
        var material=operation.material();
        // ready checks the field, including work already paid for this tick.
        var writes=planOutput(output,operation.yield());
        if(writes==null){run.blockedYield=operation.yield();run.status="output_full";return;}
        if(!MaterialData.consume(host.cpu(),run.operator,operation.signature(),operation.quantity(),machine.biological())){run.status="no_data";return;}
        if(machine.biological())ingredient(world,run.operator,output,true);
        for(var write:writes){
            var jobs=machine.settings.jobs;
            if(write.index()==jobs.size())jobs.add(new MachineEntity.Job(output));
            var job=jobs.get(write.index());
            if(job==null){job=new MachineEntity.Job(output);jobs.set(write.index(),job);}
            job.id=output;
            job.output=write.stack();
        }
        run.cpu=run.gpu=0;
        machine.monitor.completed(world.getGameTime(),operation.yield());
        run.completed=Math.min(Long.MAX_VALUE-operation.yield(),run.completed)+operation.yield();
        run.produced(world.getGameTime(),operation.yield());
        productive(world,setup,operation);
        if(!machine.biological()){
        net.sprocketgames.mainframe.hardware.MainframeMilestones.award(world,run.operator,net.sprocketgames.mainframe.hardware.MainframeMilestones.MATTER_OF_FACT);
        if(output.equals("minecraft:diamond_ore"))
            net.sprocketgames.mainframe.hardware.MainframeMilestones.award(world,run.operator,net.sprocketgames.mainframe.hardware.MainframeMilestones.DIAMONDS_FROM_DATA);
        if(material!=null && run.matrixContributed)
            net.sprocketgames.mainframe.hardware.MainframeMilestones.award(world,run.operator,net.sprocketgames.mainframe.hardware.MainframeMilestones.BEYOND_GRAPHICS);
        if(material!=null && !material.simulation().calibration().equals("none"))
            net.sprocketgames.mainframe.hardware.MainframeMilestones.award(world,run.operator,net.sprocketgames.mainframe.hardware.MainframeMilestones.BEYOND_REALITY);
        run.matrixContributed=false;
        String produced=material==null?MaterialCatalogue.routesByFamily().stream().filter(route->route.output().equals(output))
                .map(Material::id).findFirst().orElse(null):material.id();
        if(produced!=null)MaterialResearch.completeSynthesis(world,run.operator,produced);
        }
        run.status="working";
        machine.setChanged();
        net.sprocketgames.mainframe.hardware.ProductionTracking.record(world,
                net.sprocketgames.mainframe.hardware.ProductionTracking.Metric.SYNTHESISED_ITEMS,
                run.operator,machine.ownerId(),output,operation.yield());
    }

    private List<OutputWrite> planOutput(String output,int quantity){
        ItemStack stack=NativeMachine.itemStack(output);
        if(stack.isEmpty())return null;
        int stackLimit=stack.getMaxStackSize();
        var jobs=machine.settings.jobs;
        int current=0;
        for(var job:jobs)if(job!=null && job.id.equals(output))current+=job.output.getCount();
        if(!net.sprocketgames.mainframe.core.ProductionMonitor.canBufferBatch(current,quantity,stackLimit))return null;
        var plan=new ArrayList<OutputWrite>();
        int remaining=quantity;
        for(int i=0;i<jobs.size() && remaining>0;i++){
            var job=jobs.get(i);
            if(job==null || !job.id.equals(output) || job.output.isEmpty())continue;
            int count=Math.min(remaining,MachineEntity.room(job.output,stack));
            if(count==0)continue;
            plan.add(new OutputWrite(i,stack.copyWithCount(job.output.getCount()+count)));
            remaining-=count;
        }
        for(int i=0;i<MAX_BUFFERS && remaining>0;i++){
            var job=i<jobs.size()?jobs.get(i):null;
            if(job!=null && job.buffered())continue;
            int count=Math.min(remaining,stackLimit);
            plan.add(new OutputWrite(i,stack.copyWithCount(count)));
            remaining-=count;
        }
        return remaining==0?plan:null;
    }

    private void productive(ServerLevel world,Setup setup,Operation operation){
        if(operation.material()!=null && setup.enabled().contains(Kind.RESONANCE.id))
            machine.resonate(world,setup.installed().get(Kind.RESONANCE));
        if(operation.material()!=null && operation.material().simulation().attachments().contains(Kind.FIELD.id) && setup.field()!=null)setup.field().spendPower();
        lastPaid=world.getGameTime();
        machine.markProductive(world);
        machine.setChanged();
    }
}
