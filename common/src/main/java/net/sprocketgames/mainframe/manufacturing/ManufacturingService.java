package net.sprocketgames.mainframe.manufacturing;

import net.sprocketgames.mainframe.hardware.MaterialCatalogue;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.runtime.*;
import net.sprocketgames.mainframe.terminal.ProductionView;

public final class ManufacturingService {
    private static int catalogueRevision;
    private static final Map<String,String> displayNames=new HashMap<>();
    private static String itemName(String id){
        return id.isEmpty()?"":displayNames.computeIfAbsent(id,key->{
            var s=NativeMachine.itemStack(key);
            return s.isEmpty()?"":s.getHoverName().getString().toLowerCase(Locale.ROOT);
        });
    }

    public record Target(UUID machine,String key,String item,boolean available,boolean permitted){}
    static Target target(MachineEntity m,UUID binding,String key,String item,boolean available){
        return new Target(binding,key,item,available,!m.monitor.paused() && !m.monitor.recipePaused(key));
    }
    /** Only the open editor requests options. Never enumerate the recipe catalogue while executing a graph. */
    public static void targets(MachineEntity m,UUID binding,UUID actor,Set<String> wanted,List<Target> result){
        var host=AdvancedNetwork.manufacturingHost(m,actor);
        if(host==null || host.cpu()==null || !m.canAct(actor))return;
        var world=(ServerLevel)m.getLevel();
        if(m.synthesiser!=null){
            m.synthesiser.recipeTargets(world,host,binding,actor,wanted,result);
            return;
        }
        var recipes=m.furnace?m.prepareFurnace(world):null;
        var mode=m.furnace?RecoveryRecipes.assembly(m,actor).mode():"";
        for(var job:m.settings.jobs){
            if(job==null || job.primary!=null)continue;
            var key=job.selection();
            if(wanted!=null && !wanted.contains(key))continue;
            if(m.furnace){
                if(MaterialCatalogue.concealed(world,actor,key))continue;
                result.add(target(m,binding,key,key,!recipes.previewInput(world,key,mode).isEmpty()));
            }else{
                var recipe=FabricationRecipes.get(world,m.type(),key);
                if(recipe!=null && MaterialCatalogue.concealed(world,actor,recipe.output()))continue;
                result.add(target(m,binding,key,recipe==null?"":recipe.output(),recipe!=null));
            }
        }
    }
    private ManufacturingService() {}
    public static void clearRecipes(){ProductionCatalogue.reset();FurnaceRecipes.clear();RecoveryRecipes.clear();FabricationRecipes.clear();displayNames.clear();catalogueRevision++;}
    public static int catalogueRevision(){return catalogueRevision;}
    private static MachineEntity nearby(ServerPlayer p,BlockPos pos){
        if(pos==null || !pos.closerToCenterThan(p.position(),8) || !(p.level() instanceof ServerLevel w))return null;
        return LoadedWorld.blockEntity(w,pos) instanceof MachineEntity m && m.allowed(p.getUUID())?m:null;
    }
    private static MachineEntity remote(CpuEntity cpu,UUID id,UUID actor){
        var network=cpu==null?null:AdvancedNetwork.forCpu(cpu);
        return network==null || id==null?null:network.machine(id,actor);
    }
    private static ProductionView.Machine summary(CpuEntity cpu,MachineEntity m){
        String name=m.displayName(cpu);
        String status=m.connected()?m.host:"Disconnected";
        var states=m.productionStates();
        String operation=!m.connected()?"disconnected":m.monitor.paused()?m.monitor.manualPause()?"manual_hold":"automation_paused":states.contains("Working")?"working":
                states.stream().anyMatch(state->state.startsWith("Waiting") || state.equals("Output full") ||
                        state.equals("Missing input"))?"waiting":
                states.isEmpty()?"no_recipes":states.equals(Set.of("Paused"))?"paused":
                states.contains("Recipe paused")?"recipe_paused":"idle";
        return new ProductionView.Machine(m.deviceId(),name,m.type(),m.getBlockPos().asLong(),
                net.sprocketgames.mainframe.terminal.StationPlatform.dimension((ServerLevel)m.getLevel()),status,operation);
    }
    public static ProductionView.MachineDirectory list(CpuEntity cpu,UUID actor,int offset,String query){
        var network=cpu==null?null:AdvancedNetwork.forCpu(cpu);
        var machines=network==null?List.<ProductionView.Machine>of():network.machineIds().stream()
                .map(id->network.machine(id,actor)).filter(Objects::nonNull).map(m->summary(cpu,m)).toList();
        return ProductionView.MachineDirectory.page(query,offset,machines);
    }
    public static MachineInventory inventory(ServerPlayer player,BlockPos pos){
        var machine=nearby(player,pos);
        return machine==null?null:new MachineInventory(machine,player);
    }
    public static List<MachineInventory.Row> buffers(CpuEntity cpu,ServerPlayer player,BlockPos local,ProductionView.MachineDetail detail){
        var id=detail.machine().id();
        var machine=local==null?remote(cpu,id,player.getUUID()):nearby(player,local);
        return machine!=null && machine.deviceId().equals(id)
                ?MachineInventory.contents(machine,detail.synthesis()!=null?detail.synthesis().rows().stream().map(ProductionView.SynthesisRow::id).toList():
                        detail.jobs().stream().map(ProductionView.Job::id).toList(),player.getUUID()):List.of();
    }
    public static ProductionView.MachineDetail local(ServerPlayer p,BlockPos pos){
        var machine=nearby(p,pos);
        return machine==null?null:detail(AdvancedNetwork.manufacturingHost(machine,p.getUUID()),machine,p.getUUID());
    }
    public static ProductionView.MachineDetail view(CpuEntity cpu,ServerPlayer p,UUID id){
        return detail(cpu==null?null:AdvancedNetwork.forCpu(cpu),remote(cpu,id,p.getUUID()),p.getUUID());
    }
    private static ProductionView.MachineDetail detail(AdvancedNetwork host,MachineEntity m,UUID viewer){
        if(m==null)return null;
        var level=(ServerLevel)m.getLevel();
        var recipes=m.furnace?m.prepareFurnace(level):null;
        var assembly=m.furnace?RecoveryRecipes.assembly(m,m.ownerId()):null;
        var jobs=m.synthesiser!=null?List.<ProductionView.Job>of():m.settings.jobs.stream().filter(j->j!=null && j.primary==null).map(j->{
            String item=j.id,input="",reagent="",mode=""; long goal=0;
            int batchInput=0,batchOutput=0,reagentCount=0;
            boolean sameProcess=true;
            int inputCount=j.input.getCount()+j.second.getCount()+j.third.getCount(),outputCount=j.output.getCount();
            List<ProductionView.Ingredient> ingredients=List.of();
            MachineEntity.Job reading=j;
            long now=level.getGameTime();
            double outputRate=j.itemsPerSecond(now);
            if(m.furnace){
                item=j.selection();
                for(var buffer:m.settings.jobs)if(buffer!=null && buffer.primary==j){
                    inputCount+=buffer.input.getCount();
                    outputCount+=buffer.output.getCount();
                    outputRate+=buffer.itemsPerSecond(now);
                    if(!buffer.input.isEmpty() && (reading.input.isEmpty() || buffer.lastWork>reading.lastWork))reading=buffer;
                }
                var ingredient=reading.input.isEmpty()?recipes.previewInput(level,item,assembly.mode()):reading.input;
                if(!ingredient.isEmpty()){
                    input=MachineEntity.item(ingredient);
                    var variant=recipes.match(level,item,ingredient);
                    if(variant!=null){
                        var process=RecoveryRecipes.process(level,variant,ingredient,assembly,reading);
                        if(process!=null){
                            if(!reading.input.isEmpty())goal=process.work();
                            sameProcess=process.matches(reading.activeRecipe);
                            mode=process.mode();
                            batchInput=process.inputs();batchOutput=process.output().getCount();
                            reagent=process.reagent();reagentCount=process.amount();
                        }
                    }
                }
            }else if(m.kind.fabrication()){
                var definition=FabricationRecipes.get(level,m.type(),j.id);
                if(definition!=null){
                    item=definition.output();
                    goal=definition.work();
                    if(definition.minMips()>0 && (host==null || host.cpu()==null
                            || host.cpu().formation()==null || host.cpu().formation().processing()<definition.minMips()))
                        reading.status="Requires "+definition.minMips()+" MIPS";
                    batchOutput=definition.count();
                    ingredients=recipeIngredients(definition,j);
                    sameProcess=definition.fingerprint().equals(j.activeRecipe);
                }
            }
            if(MaterialCatalogue.concealed(level,viewer,item) || MaterialCatalogue.concealed(level,viewer,input)
                    || MaterialCatalogue.concealed(level,viewer,reagent)
                    || ingredients.stream().anyMatch(i->MaterialCatalogue.concealed(level,viewer,i.item())))return null;
            return new ProductionView.Job(j.selection(),item,input,j.enabled,j.priority,goal==0 || !sameProcess?0:reading.progress,goal,
                    inputCount,outputCount,j.batch,j.produced,m.state(reading),batchInput,batchOutput,reagent,reagentCount,
                    outputRate,ingredients,0,mode);
        }).filter(java.util.Objects::nonNull).toList();
        var faces=Arrays.stream(MachineEntity.Face.values()).map(f->new ProductionView.Face(f.name(),m.mode(f).name(),m.mode(f)!=m.defaultMode(),
                List.copyOf(m.settings.filters.getOrDefault(f,Set.of())))).toList();
        return new ProductionView.MachineDetail(summary(host==null?null:host.cpu(),m),jobs,faces,m.settings.cpuLimited,m.settings.cpuPercent,
                host==null?-1:host.manufacturingCapacity(),m.settings.export,
                assembly==null?"":assembly.mode(), assembly==null?List.of():attachments(level,m),
                recipes==null?List.of():recipes.acceptedInputs(level,assembly.mode()).stream().filter(id->!MaterialCatalogue.concealed(level,viewer,id)).toList(),
                m.synthesiser==null?null:m.synthesiser.view(level,host,viewer));
    }
    private static List<String> attachments(ServerLevel level,MachineEntity machine){
        var pos=machine.getBlockPos();
        var actor=machine.ownerId();
        var names=new ArrayList<String>();
        MachineAttachment.modules(level,pos,actor).keySet().stream().sorted().map(Enum::name).forEach(names::add);
        return List.copyOf(names);
    }
    private static boolean matchesItem(String item,String needle){return item.contains(needle) || itemName(item).contains(needle);}
    private static List<ProductionView.Ingredient> recipeIngredients(FabricationRecipes.Recipe recipe,MachineEntity.Job job){
        var ingredients=new ArrayList<ProductionView.Ingredient>();
        for(int slot=0;slot<recipe.ingredients().size();slot++){
            var ingredient=recipe.ingredients().get(slot);
            var stack=job==null?ItemStack.EMPTY:job.ingredient(slot);
            boolean match=ingredient.accepts(stack);
            ingredients.add(new ProductionView.Ingredient(match?MachineEntity.item(stack):ingredient.items().getFirst(),
                    ingredient.count(),Math.max(0,ingredient.count()-(match?stack.getCount():0))));
        }
        return List.copyOf(ingredients);
    }
    public static ProductionView.Choices fabricationChoices(ServerLevel world,UUID viewer,String machine,String search,int offset){
        String term=search.toLowerCase(Locale.ROOT).strip();
        var matches=FabricationRecipes.all(world).values().stream().filter(r->r.machine().equals(machine))
                .filter(r->!MaterialCatalogue.concealed(world,viewer,r.output()) && r.ingredients().stream()
                        .noneMatch(i->i.items().stream().anyMatch(item->MaterialCatalogue.concealed(world,viewer,item))))
                .filter(r->r.id().contains(term) || matchesItem(r.output(),term)
                        || r.ingredients().stream().anyMatch(i->i.items().stream().anyMatch(name->matchesItem(name,term)))).toList();
        int from=Math.clamp(offset,0,matches.size());
        var rows=matches.subList(from,Math.min(from+ProductionView.Choices.LIMIT,matches.size())).stream()
                .map(r->new ProductionView.Choice(r.id(),r.output(),"",r.count(),r.work(),recipeIngredients(r,null))).toList();
        return new ProductionView.Choices(search,from,matches.size(),rows);
    }
    public static boolean edit(CpuEntity cpu,ServerPlayer p,UUID id,BlockPos local,String key,String op,String value){
        var machine=local==null?remote(cpu,id,p.getUUID()):nearby(p,local);
        if(machine==null || !machine.deviceId().equals(id))return false;
        if(op.equals("rename"))return machine.rename(value);
        if(op.equals("attachment_input") && local==null)return false;
        if(machine.synthesiser!=null && !Set.of("cpu_mode","cpu_percent","export","face","filter","unfilter").contains(op))
            return machine.synthesiser.edit((ServerLevel)machine.getLevel(),p.getUUID(),key,op,value);
        var s=machine.settings;
        var recipes=machine.furnace?machine.prepareFurnace((ServerLevel)machine.getLevel()):null;
        var job=s.jobs.stream().filter(j->j!=null && j.primary==null && j.selection().equals(key)).findFirst().orElse(null);
        try {
            switch(op){
                case "add" -> {
                    if(machine.kind.fabrication() && job!=null)return true;
                    if(machine.furnace || job!=null || s.jobs.stream().filter(j->j!=null && j.primary==null).count()>=NetworkConfig.MACHINE_RECIPES.get())return false;
                    if(machine.kind.fabrication()){
                        if(FabricationRecipes.get((ServerLevel)machine.getLevel(),machine.type(),key)==null)return false;
                    }else return false;
                    int vacant=s.jobs.indexOf(null);var added=new MachineEntity.Job(key);
                    added.operator=p.getUUID();
                    if(vacant<0){
                        if(s.jobs.size()>=256)return false;
                        s.jobs.add(added);
                    }else s.jobs.set(vacant,added);
                    machine.jobsChanged();
                }
                case "cpu_mode" -> {
                    if(!value.equals("automatic") && !value.equals("limited"))return false;
                    s.cpuLimited=value.equals("limited");machine.resetAllocation();
                }
                case "cpu_percent" -> {
                    int n=Integer.parseInt(value);if(!s.cpuLimited || n<1 || n>100)return false;
                    s.cpuPercent=n;machine.resetAllocation();
                }
                case "export" -> {if(!value.equals("true") && !value.equals("false"))return false;s.export=Boolean.parseBoolean(value);}
                case "face" -> {
                    var face=MachineEntity.Face.valueOf(key.toUpperCase(Locale.ROOT));var mode=MachineEntity.Mode.valueOf(value.toUpperCase(Locale.ROOT));
                    if(!machine.kind.hasInputs() && mode!=MachineEntity.Mode.OUTPUT && mode!=MachineEntity.Mode.DISABLED)return false;
                    s.modes.put(face,mode);
                }
                case "filter" -> {
                    var face=MachineEntity.Face.valueOf(key.toUpperCase(Locale.ROOT));
                    if(value.isEmpty())s.filters.remove(face);
                    else {
                        var stack=NativeMachine.itemStack(value);
                        if(stack.isEmpty())return false;
                        String idToAdd=MachineEntity.item(stack);
                        var items=s.filters.computeIfAbsent(face,unused->new LinkedHashSet<>());
                        if(items.size()>=ProductionView.Face.MAX_FILTER_ITEMS && !items.contains(idToAdd))return false;
                        items.add(idToAdd);
                    }
                }
                case "unfilter" -> {
                    var face=MachineEntity.Face.valueOf(key.toUpperCase(Locale.ROOT));
                    var items=s.filters.get(face);
                    if(items!=null){
                        items.remove(value);
                        if(items.isEmpty())s.filters.remove(face);
                    }
                }
                default -> {
                    if(job==null)return false;
                    switch(op){
                        case "enabled" -> {if(!value.equals("true") && !value.equals("false"))return false;boolean enabled=Boolean.parseBoolean(value);if(enabled && !job.enabled)job.operator=p.getUUID();job.enabled=enabled;}
                        case "priority" -> {int n=Integer.parseInt(value);if(n<0 || n>2)return false;job.priority=n;}
                        case "batch" -> {
                            long n=Long.parseLong(value);
                            if(n<0)return false;
                            job.batch=roundFabricationBatch(machine,job,n);
                        }
                        case "batch_mode","start_batch" -> {
                            var batch=batchEdit(job.batch,job.produced,op,value);
                            if(batch==null)return false;
                            job.batch=roundFabricationBatch(machine,job,batch.target());
                            job.produced=batch.completed();
                        }
                        case "reset" -> job.produced=0;
                        case "remove" -> {
                            if(s.jobs.stream().anyMatch(buffer->inJob(buffer,job) && buffer.buffered()))return false;
                            for(int i=0;i<s.jobs.size();i++)if(inJob(s.jobs.get(i),job))s.jobs.set(i,null);
                            machine.jobsChanged();
                        }
                        default -> {return false;}
                    }
                }
            }
        }catch(IllegalArgumentException | ArithmeticException invalid){return false;}
        machine.setChanged();return true;
    }
    record BatchEdit(long target,long completed) {}

    static long roundFabricationBatch(MachineEntity machine,MachineEntity.Job job,long target){
        if(!machine.kind.fabrication() || target==0)return target;
        var recipe=FabricationRecipes.get((ServerLevel)machine.getLevel(),machine.type(),job.id);
        if(recipe==null)throw new IllegalArgumentException("Unavailable fabrication recipe");
        return recipe.batchTarget(target);
    }

    static BatchEdit batchEdit(long previous,long completed,String op,String value){
        if(op.equals("batch_mode") && value.equals("unlimited"))return new BatchEdit(0,completed);
        long target;
        if(op.equals("batch_mode") && value.equals("fixed") && previous==0)target=1;
        else if(op.equals("start_batch")){
            try{target=Long.parseLong(value);}
            catch(NumberFormatException invalid){return null;}
        }else return null;
        return target<1?null:new BatchEdit(target,0);
    }
    private static boolean inJob(MachineEntity.Job buffer,MachineEntity.Job job){
        return buffer!=null && buffer.configuration()==job;
    }
}
