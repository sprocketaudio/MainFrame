package net.sprocketgames.mainframe.manufacturing;

import com.google.gson.Gson;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.runtime.*;
import net.sprocketgames.mainframe.terminal.ProductionView;

public abstract class MachineEntity extends BlockEntity implements WiredDevice,ControlEndpoint {
    static final String MANUAL_INPUT=":manual_input";
    public enum Face { FRONT, LEFT, RIGHT, TOP, BOTTOM }
    public enum Mode { INPUT, OUTPUT, BOTH, DISABLED }
    static final class Job {
        UUID operator, orderJob, manualRow;
        boolean orderBuffer;
        boolean directRemainder;
        String id;
        boolean enabled=true;
        int priority=1;
        long batch, produced, progress;
        String smeltingOutput, activeRecipe;
        boolean oldBuffer, automaticRecipe, reuse;
        transient Job primary;
        transient long lastWork=Long.MIN_VALUE;
        transient long displayedGoal;
        transient WorkThroughput throughput;
        transient String throughputRecipe;
        transient FabricationRecipes.ManualMatch manualMatch;
        transient int manualRevision=-1;

        double itemsPerSecond(long now) {
            return throughput==null?0:throughput.itemsPerSecond(now);
        }
        void throughputFor(String recipe){
            if(!Objects.equals(throughputRecipe,recipe)){
                throughputRecipe=recipe;
                throughput=null;
            }
        }
        transient String status="Waiting for CPU";
        transient ItemStack blockedResult;
        void waiting(String reason,ItemStack expected){
            status=reason;
            if("Output full".equals(reason))blockedResult=expected;
        }
        transient ItemStack input=ItemStack.EMPTY,output=ItemStack.EMPTY;
        transient ItemStack second=ItemStack.EMPTY,third=ItemStack.EMPTY;
        ItemStack ingredient(int index){return switch(index){case 0 -> input;case 1 -> second;case 2 -> third;default -> ItemStack.EMPTY;};}
        void ingredient(int index,ItemStack stack){
            switch(index){case 0 -> input=stack;case 1 -> second=stack;case 2 -> third=stack;default -> throw new IllegalArgumentException();}
            manualRevision=-1;
        }
        boolean buffered(){return !input.isEmpty() || !second.isEmpty() || !third.isEmpty() || !output.isEmpty();}
        void restoreBuffers(List<ItemStack> stacks,int offset,int slots){
            // Gson restores configuration without running the transient field initialisers.
            input=stacks.get(offset);
            second=slots==4?stacks.get(offset+1):ItemStack.EMPTY;
            third=slots==4?stacks.get(offset+2):ItemStack.EMPTY;
            output=stacks.get(offset+slots-1);
            lastWork=Long.MIN_VALUE;
            status="Waiting for CPU";
            manualRevision=-1;
        }
        Job(String id){this.id=id;}
        Job configuration(){return primary==null?this:primary;}
        String selection(){return smeltingOutput==null?id:smeltingOutput;}
        String rowKey(){return manualRow==null?selection():":manual/"+manualRow;}
    }
    static final class Settings {
        UUID id=UUID.randomUUID(),owner;
        String lastName="";
        String customName;
        ArrayList<Job> jobs=new ArrayList<>();
        Map<Integer,ProductionView.LaneSettings> pendingLanes=new HashMap<>();
        EnumMap<Face,Mode> modes=new EnumMap<>(Face.class);
        EnumMap<Face,Set<String>> filters=new EnumMap<>(Face.class);
        boolean export;
        boolean rejectOrders,ordersPending;
        // Finite JEI batch preferences survive a save without pinning a lane.
        Map<String,Integer> transfers=new LinkedHashMap<>();
        LinkedHashMap<UUID,Long> receipts=new LinkedHashMap<>();
        Set<UUID> stockCredits=new HashSet<>();
        Set<String> finishedRecipes=new HashSet<>();
        // Serialized even when false, to distinguish pre-0.4 machines after their first load.
        boolean collectionPending;
        boolean cpuLimited;
        int cpuPercent=100;
        int turn,phase,exportCursor;
        MaterialSynthesis.Saved synthesis;
    }
    public record Snapshot(String config,List<ItemStack> stacks,List<ItemStack> supply){
        public Snapshot(String config,List<ItemStack> stacks){this(config,stacks,List.of());}
        static final Codec<Snapshot> CODEC=RecordCodecBuilder.create(i->i.group(
                Codec.STRING.fieldOf("config").forGetter(Snapshot::config),
                ItemStack.OPTIONAL_CODEC.listOf().fieldOf("stacks").forGetter(Snapshot::stacks),
                ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("supply",List.of()).forGetter(Snapshot::supply)).apply(i,Snapshot::new));
    }
    static final int SUPPLY_BASE=1024;
    static final int SUPPLY_SLOTS=16;
    final List<ItemStack> supply=new ArrayList<>(Collections.nCopies(SUPPLY_SLOTS,ItemStack.EMPTY));
    boolean biological(){return kind==MachineKind.BIO_SYNTHESISER;}
    boolean hasSupply(){return furnace || kind.fabrication() || biological();}
    boolean supplySlot(int slot){return hasSupply() && slot>=SUPPLY_BASE && slot<SUPPLY_BASE+SUPPLY_SLOTS;}
    static final Gson JSON=new Gson();
    Settings settings=new Settings();
    public final MachineOrders orders=new MachineOrders(this);
    private FurnaceRecipes.Index preparedRecipes;
    final boolean furnace;
    final boolean extractor;
    final MachineKind kind;
    final MaterialSynthesis synthesiser;
    CompoundTag unreadable;
    private final AddressBook book=new AddressBook();
    private final DeviceLinks links=new DeviceLinks();
    final ProductionMonitor monitor=new ProductionMonitor();
    private long lastVisit=Long.MIN_VALUE, lastService=Long.MIN_VALUE;
    private long lastProductive=Long.MIN_VALUE;
    private BlockPos activeResonator;
    private long lastResonance;
    String host="";
    protected MachineEntity(BlockEntityType<?> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        var block=(MachineBlock)state.getBlock();
        kind=block.kind;furnace=kind.recovery();extractor=kind==MachineKind.EXTRACTOR;
        synthesiser=kind.synthesis()?new MaterialSynthesis(this):null;
        if(synthesiser!=null)settings.synthesis=new MaterialSynthesis.Saved();
    }
    public UUID deviceId(){return settings.id;}
    public UUID ownerId(){return settings.owner;}
    public boolean readable(){return unreadable==null;}
    public AddressBook addressBook(){return book;}
    public DeviceLinks links(){return links;}
    public String type(){return kind.id;}
    public boolean supportsBasicComputer(){return kind.basic();}
    public String configuredName(){return settings.customName==null?"":settings.customName;}
    @Override public boolean inspectionVisible(UUID actor){return allowed(actor);}
    @Override public boolean canAct(UUID actor){return allowed(actor) && AdvancedNetwork.operating(this);}
    @Override public Set<StarterRule.Input> measurements(UUID actor){
        return allowed(actor)?ProductionMonitor.inputs(synthesiser!=null):Set.of();
    }
    @Override public StarterRule.Reading readMeasurement(UUID actor,StarterRule.Input input){
        return readMeasurement(actor,input,"");
    }
    @Override public StarterRule.Reading readMeasurement(UUID actor,StarterRule.Input input,String resource){
        if(input==StarterRule.Input.SUPPLY_ITEM_COUNT)return readSupply(actor,resource);
        if(!measurements(actor).contains(input) || !resource.isEmpty() && !input.selectable() ||
                !AdvancedNetwork.operating(this))return StarterRule.Reading.missing();
        long count=productionReading(input,resource,actor);
        return count<0?StarterRule.Reading.missing():StarterRule.Reading.of(count,level.getGameTime());
    }
    private record ControlLease(UUID host, UUID operator, boolean automatic) {}
    private ControlLease machineControl;
    private final Map<String, ControlLease> recipeControls = new HashMap<>();

    @Override public boolean controlOutput(UUID actor,UUID host,boolean enabled){
        return command(actor,host,enabled,false);
    }
    @Override public boolean manualOutput(UUID actor,UUID host,boolean enabled){
        return command(actor,host,enabled,true);
    }
    private boolean command(UUID actor,UUID id,boolean enabled,boolean manual){
        var host=AdvancedNetwork.manufacturingHost(this,actor);
        if(host==null || !host.supervises(this,id))return false;
        boolean changed = monitor.paused() == enabled;
        monitor.command(id,enabled,manual);
        machineControl = new ControlLease(id, actor, !manual);
        ProductionTracking.control((ServerLevel) level, deviceId(), "machine", Boolean.toString(enabled),
                changed, manual, actor, ownerId());
        return true;
    }
    public boolean controlRecipe(UUID actor,UUID id,String key,boolean permit){
        var host=AdvancedNetwork.manufacturingHost(this,actor);
        if(host==null || !host.supervises(this,id))return false;
        boolean paused = monitor.recipePaused(key);
        monitor.commandRecipe(id,key,permit);
        recipeControls.put(key, new ControlLease(id, actor, true));
        ProductionTracking.control((ServerLevel) level, deviceId(), "recipe/" + key, Boolean.toString(permit),
                paused != monitor.recipePaused(key), false, actor, ownerId());
        return true;
    }
    public void releaseRecipe(UUID host,String key){
        monitor.releaseRecipe(host,key);
        recipeControls.computeIfPresent(key, (recipe, lease) -> host.equals(lease.host()) ? null : lease);
    }
    @Override public int inspectionSignal(){return monitor.paused()?0:15;}
    @Override public void releaseOutput(UUID host){
        monitor.release(host);
        if (machineControl != null && host.equals(machineControl.host())) machineControl = null;
    }
    public boolean productionPaused(){return settings.collectionPending || monitor.paused();}
    String pauseState(){return settings.collectionPending?"Paused":monitor.manualPause()?"Manual hold":"Automation paused";}

    public int activeProductionJobs(){
        return level==null?0:(int)monitor.work(level.getGameTime(),StarterRule.Input.MANUFACTURING_WORKING);
    }
    public String displayName(CpuEntity cpu){
        if(settings.customName!=null)return settings.customName;
        String typeName=getBlockState().getBlock().getName().getString();
        if(cpu==null)return settings.lastName.isBlank()?typeName:settings.lastName;
        String label=AssemblyIdentity.deviceName(cpu,type(),deviceId(),typeName);
        if(!label.equals(settings.lastName)){
            settings.lastName=label;
            setChanged();
        }
        return label;
    }
    boolean rename(String name){
        String value=name.strip();
        if(!ProgramBook.validDeviceName(value))return false;
        settings.customName=value.isEmpty()?null:value;
        setChanged();
        return true;
    }
    public boolean allowed(UUID actor){
        return unreadable==null && level instanceof ServerLevel w && !isRemoved() && LoadedWorld.blockEntity(w,worldPosition)==this
                && AccessPolicy.canUse(ownerId(),actor) && AccessPolicy.allowed(w,worldPosition,actor)
                && AccessPolicy.automationAllowed(w,worldPosition,ownerId());
    }
    @Override public void onLoad(){
        super.onLoad();
        if (level instanceof ServerLevel) {
            AdvancedNetwork.seenRadio();
            net.sprocketgames.mainframe.hardware.SnowMelt.watch(this);
        }
    }
    @Override public void setRemoved() {
        orders.reset();
        monitor.reset();
        machineControl = null;
        recipeControls.clear();
        if (level instanceof ServerLevel) net.sprocketgames.mainframe.hardware.SnowMelt.forget(this);
        super.setRemoved();
    }
    @Override public void onChunkUnloaded() {
        orders.reset();
        if (level instanceof ServerLevel) net.sprocketgames.mainframe.hardware.SnowMelt.forget(this);
        super.onChunkUnloaded();
    }
    void placed(UUID actor,ItemStack stack){
        settings.owner=actor;
        var custom=stack.get(DataComponents.CUSTOM_DATA);
        if(custom!=null){
            var data=custom.copyTag();
            if(data.get("machine") instanceof CompoundTag saved){
                decode(saved,level.registryAccess());
                var inherited=collectComponents();
                if(inherited.has(DataComponents.CUSTOM_DATA)){
                    data.remove("machine");
                    var clean=net.minecraft.core.component.DataComponentMap.builder().addAll(inherited)
                            .set(DataComponents.MAX_STACK_SIZE,null).set(DataComponents.CUSTOM_DATA,
                                    data.isEmpty()?null:CustomData.of(data));
                    setComponents(clean.build());
                }
            }
        }
        setChanged();
    }
    CompoundTag encode(HolderLookup.Provider lookup){
        if(unreadable!=null)return unreadable.copy();
        return (CompoundTag)Snapshot.CODEC.encodeStart(lookup.createSerializationContext(NbtOps.INSTANCE),snapshot()).getOrThrow();
    }
    void decode(CompoundTag tag,HolderLookup.Provider lookup){
        try{
            restore(Snapshot.CODEC.parse(lookup.createSerializationContext(NbtOps.INSTANCE),tag).getOrThrow());
            unreadable=null;
        }catch(RuntimeException invalid){
            unreadable=tag.copy();
            com.mojang.logging.LogUtils.getLogger().error("Cannot read manufacturing inventory at {}. Retaining its original data.",worldPosition,invalid);
        }
    }
    Snapshot snapshot(){
        var stacks=new ArrayList<ItemStack>(size());
        for(int slot=0;slot<size();slot++)stacks.add(stack(slot));
        return new Snapshot(JSON.toJson(settings),stacks,hasSupply()?supply.stream().map(ItemStack::copy).toList():List.of());
    }
    void restore(Snapshot saved){
        var config=com.google.gson.JsonParser.parseString(saved.config).getAsJsonObject();
        // Cabling and network ownership still need the endpoint identity if its production data fails to load.
        UUID id=UUID.fromString(config.get("id").getAsString());
        UUID owner=config.has("owner")?UUID.fromString(config.get("owner").getAsString()):null;
        settings.id=id;
        settings.owner=owner;
        Settings loaded=JSON.fromJson(config,Settings.class);
        if(loaded!=null && synthesiser!=null){
            if(loaded.synthesis==null)loaded.synthesis=new MaterialSynthesis.Saved();
            if(!loaded.synthesis.valid())throw new IllegalArgumentException("Invalid synthesis settings");
        }
        if(loaded==null || loaded.id==null || loaded.jobs==null || loaded.jobs.size()>256 || (loaded.cpuPercent<1 || loaded.cpuPercent>100) ||
                loaded.modes==null || loaded.filters==null || saved.stacks.size()!=loaded.jobs.size()*slotsPerRow())
            throw new IllegalArgumentException("Invalid manufacturing inventory");
        loaded.filters.replaceAll((face,items)->items.size()<=ProductionView.Face.MAX_FILTER_ITEMS?items:
                new LinkedHashSet<>(items.stream().limit(ProductionView.Face.MAX_FILTER_ITEMS).toList()));
        for(int i=0;i<loaded.jobs.size();i++){
            var j=loaded.jobs.get(i);
            if(j==null){
                for(int slot=0;slot<slotsPerRow();slot++)
                    if(!saved.stacks.get(i*slotsPerRow()+slot).isEmpty())
                        throw new IllegalArgumentException("Stored item without a manufacturing row");
                continue;
            }
            if(j.id==null || j.id.isEmpty() || j.priority<0 || j.priority>2 || j.batch<0 || j.produced<0 || j.progress<0)
                throw new IllegalArgumentException("Invalid manufacturing job");
            j.restoreBuffers(saved.stacks,i*slotsPerRow(),slotsPerRow());
        }
        if(!saved.supply().isEmpty() && (!hasSupply() || saved.supply().size()!=SUPPLY_SLOTS))
            throw new IllegalArgumentException("Invalid supply inventory");
        for(int i=0;i<SUPPLY_SLOTS;i++)supply.set(i,saved.supply().isEmpty()?ItemStack.EMPTY:saved.supply().get(i).copy());
        // Older development saves could assign orders to processing machines. Keep the
        // physical rows, their paid progress and every stack in place as normal recipes.
        if(kind.recovery()){
            loaded.ordersPending=false;
            loaded.rejectOrders=false;
            loaded.finishedRecipes.clear();
            loaded.receipts.clear();
            loaded.stockCredits.clear();
            for(var job:loaded.jobs)if(job!=null){
                job.orderJob=null;
                job.orderBuffer=false;
            }
        }
        settings=loaded;
        orders.reset();
        jobsChanged();
        if(!config.has("collectionPending") && !biological() && !hasLaneSettings(config)){
            settings.collectionPending=true;
        }
        // Leave stacks in their original slots. The menu uses those same slot IDs until the
        // last withdrawal, even when another player takes a stack or the list scrolls.
        if(settings.collectionPending){
            var slots=new ArrayList<Integer>();
            for(int slot=0;slot<size();slot++)if(!stack(slot).isEmpty())slots.add(slot);
            collectionSlots=List.copyOf(slots);
            if(collectionSlots.isEmpty())finishCollection();
        }else collectionSlots=List.of();
    }
    // Early 0.4 development saves predate the explicit marker, but already use lanes or chambers.
    private static boolean hasLaneSettings(com.google.gson.JsonObject config){
        for(var job:config.getAsJsonArray("jobs"))
            if(job.isJsonObject() && job.getAsJsonObject().has("automaticRecipe"))return true;
        var synthesis=config.getAsJsonObject("synthesis");
        if(synthesis!=null && synthesis.has("runs"))
            for(var run:synthesis.getAsJsonObject("runs").entrySet())
                if(run.getValue().getAsJsonObject().has("chamber"))return true;
        return false;
    }

    List<Integer> collectionSlots=List.of();
    void finishCollection(){
        // Only the old recipe rows are retired. Supply and attached blocks keep their stock.
        if(settings.jobs.stream().anyMatch(job->job!=null && job.buffered()))
            throw new IllegalStateException("Cannot retire occupied manufacturing rows");
        settings.jobs.clear();
        settings.turn=settings.phase=settings.exportCursor=0;
        if(settings.synthesis!=null){
            settings.synthesis.runs.clear();
            settings.synthesis.turn=0;
            settings.synthesis.imported=true;
        }
        settings.collectionPending=false;
        collectionSlots=List.of();
        jobsChanged();
    }

    public static void dropped(BlockDropsEvent event){
        if(!(event.getBlockEntity() instanceof MachineEntity machine) || event.isCanceled())return;
        for(var drop:event.getDrops()){
            var stack=drop.getItem();
            if(!stack.is(machine.getBlockState().getBlock().asItem()))continue;
            stack.set(DataComponents.MAX_STACK_SIZE,1);
            NativeMachine.writePortable(machine,stack);
            return;
        }
    }

    public boolean connected(){return level!=null && lastService!=Long.MIN_VALUE && level.getGameTime()-lastService<=40;}
    public void writeInspection(CompoundTag tag){
        int jobs=configuredJobs(),working=activeProductionJobs();
        tag.putString("productionHost",connected()?host:"Disconnected");
        tag.putInt("productionJobs",jobs);
        tag.putInt("productionWorking",working);
        if(working==0 && jobs>0 && connected() && !productionPaused())
            tag.putBoolean("productionFull",synthesiser!=null?synthesiser.outputsFull():outputsFull());
    }
    private boolean outputsFull(){
        boolean blocked=false;
        for(var job:settings.jobs){
            if(job==null)continue;
            switch(state(job)){
                case "Paused","Batch complete","Recipe paused" -> {}
                case "Output full" -> blocked=true;
                default -> {return false;}
            }
        }
        return blocked;
    }
    String state(Job j){
        var configuration=j.configuration();
        if(!configuration.enabled)return "Paused";
        if(configuration.batch>0 && configuration.produced>=configuration.batch)return "Batch complete";
        if(!connected())return "Disconnected";
        if(monitor.paused())return pauseState();
        if(monitor.recipePaused(configuration.selection()))return "Recipe paused";
        if("Output full".equals(j.status) && j.blockedResult!=null && room(j.output,j.blockedResult)>=j.blockedResult.getCount())
            return "Waiting for CPU";
        return j.status.equals("Working") && level.getGameTime()-j.lastWork>5?"Waiting for CPU":j.status;
    }
    /** The same enabled, unfinished jobs used by the production monitor. */
    public void observeFaults(net.sprocketgames.mainframe.core.FaultTracker.Frame frame){
        if(productionPaused())return;
        if(synthesiser!=null){synthesiser.observeFaults(frame);return;}
        for(var job:settings.jobs){
            // A secondary buffer has its own output space but shares the recipe.
            // Empty spare inputs must not raise another missing-input alert.
            if(job==null || job.primary!=null && !"Output full".equals(job.status))continue;
            var issue=net.sprocketgames.mainframe.core.FaultTracker.manufacturing(state(job));
            if(issue!=null)frame.warn(issue);
        }
    }
    public Set<String> productionStates(){
        if(productionPaused())return Set.of(pauseState());
        if(synthesiser!=null)return synthesiser.statuses();
        var states=new LinkedHashSet<String>();
        for(var job:settings.jobs)if(job!=null)states.add(state(job));
        return states;
    }
    private int configuredJobs(){
        if(synthesiser!=null)return synthesiser.configuredJobs();
        int count=0;
        for(var job:settings.jobs)if(job!=null && job.primary==null)count++;
        return count;
    }
    private static int quantity(ItemStack stack,String resource){
        return !stack.isEmpty() && (resource.isEmpty() || item(stack).equals(resource))?stack.getCount():0;
    }
    public StarterRule.Reading readSupply(UUID actor,String resource){
        if(!hasSupply() || !allowed(actor) || !(getLevel() instanceof ServerLevel world))return StarterRule.Reading.missing();
        return StarterRule.Reading.of(supply.stream().mapToLong(s->quantity(s,resource)).sum(),world.getGameTime());
    }
    private long productionReading(StarterRule.Input input,String resource,UUID actor){
        long now=level.getGameTime();
        switch(input){
            case SUPPLY_ITEM_COUNT: return supply.stream().mapToLong(s->quantity(s,resource)).sum();
            case MANUFACTURING_CONFIGURED: return configuredJobs();
            case MANUFACTURING_ENABLED: return productionPaused()?0:1;
            case MANUFACTURING_RATE: return monitor.rate(now);
            case MANUFACTURING_WORKING, CPU_WORK, GPU_WORK: return monitor.work(now,input);
            case MANUFACTURING_INPUT, MANUFACTURING_OUTPUT: {
                boolean incoming=input==StarterRule.Input.MANUFACTURING_INPUT;
                if(incoming && synthesiser!=null){
                    var assembly=MachineAttachment.assembly((ServerLevel)level,worldPosition,actor);
                    if(!assembly.known())return -1;
                    var pos=assembly.modules().get(AttachmentTopology.Kind.DIMENSIONAL);
                    if(pos==null)return 0;
                    if(!(LoadedWorld.blockEntity((ServerLevel)level,pos) instanceof InjectorEntity module))return -1;
                    return quantity(module.inventory.getItem(0),resource);
                }
                long value=0;
                for(var j:settings.jobs)if(j!=null)value+=incoming?
                        quantity(j.input,resource)+quantity(j.second,resource)+quantity(j.third,resource):quantity(j.output,resource);
                return value;
            }
            default: {
                boolean paused=input==StarterRule.Input.MANUFACTURING_PAUSED;
                if(!paused && monitor.paused())return 0;
                if(synthesiser!=null)return synthesiser.condition(input);
                int count=0;
                for(var j:settings.jobs)if(j!=null){
                    if(paused){if(j.primary==null && (!j.enabled || monitor.recipePaused(j.selection())))count++;}
                    else if(ProductionMonitor.waiting(input,state(j)))return 1;
                }
                return count;
            }
        }
    }
    public Direction direction(Face face){
        var front=getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        return switch(face){case FRONT->front;case LEFT->front.getClockWise();case RIGHT->front.getCounterClockWise();case TOP->Direction.UP;case BOTTOM->Direction.DOWN;};
    }
    Face face(Direction side){
        for(var f:Face.values())if(direction(f)==side)return f;
        return null;
    }
    Mode defaultMode(){return hasSupply()?Mode.BOTH:Mode.OUTPUT;}
    Mode mode(Face f){return settings.modes.getOrDefault(f,defaultMode());}
    static String item(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    boolean openFace(Face face){
        return !settings.collectionPending && face!=null && mode(face)!=Mode.DISABLED && allowed(ownerId())
                && AccessPolicy.allowed((ServerLevel)level,worldPosition.relative(direction(face)),ownerId());
    }
    ItemStack visible(Direction side,int slot){
        var face=face(side);var stack=stack(slot);
        if(stack.isEmpty())return ItemStack.EMPTY;
        boolean input=isInput(slot);
        return permits(face,stack,input) || input && canExtractInput(slot) && permits(face,stack,false)?stack:ItemStack.EMPTY;
    }
    boolean permits(Face f,ItemStack stack,boolean input){
        if(stack.isEmpty() || !openFace(f))return false;
        var mode=mode(f);
        var items=settings.filters.getOrDefault(f,Set.of());
        return (items.isEmpty() || items.contains(item(stack))) && (mode==Mode.BOTH || mode==(input?Mode.INPUT:Mode.OUTPUT));
    }
    int slotsPerRow(){return kind.fabrication()?4:2;}
    int role(int slot){return slot%slotsPerRow();}
    boolean isInput(int slot){return supplySlot(slot) || slot>=0 && slot<SUPPLY_BASE && role(slot)<slotsPerRow()-1;}
    int outputSlot(int row){return row*slotsPerRow()+slotsPerRow()-1;}
    int size(){return settings.jobs.size()*slotsPerRow();}
    Job at(int slot){return slot>=0 && slot<size()?settings.jobs.get(slot/slotsPerRow()):null;}
    ItemStack stack(int slot){
        if(supplySlot(slot))return supply.get(slot-SUPPLY_BASE);
        Job j=at(slot);return j==null?ItemStack.EMPTY:isInput(slot)?j.ingredient(role(slot)):j.output;
    }
    void set(int slot,ItemStack s){
        if(supplySlot(slot)){supply.set(slot-SUPPLY_BASE,s);return;}
        Job j=at(slot);if(j!=null){if(isInput(slot))j.ingredient(role(slot),s);else j.output=s;}
    }
    boolean hasSlot(int slot){return supplySlot(slot) || at(slot)!=null;}
    void inputChanged(int slot,ItemStack before){
        if(supplySlot(slot) || !kind.hasInputs() || !isInput(slot))return;
        var job=at(slot);
        if(job==null)return;
        var after=stack(slot);
        if(ItemStack.matches(before,after))return;
        job.manualRevision=-1;
        if((job.manualRow!=null || !before.isEmpty()) &&
                (after.getCount()<before.getCount() || !ItemStack.isSameItemSameComponents(before,after))){
            job.progress=0;
            job.activeRecipe=null;
            job.lastWork=Long.MIN_VALUE;
            job.status=after.isEmpty()?"Missing input":"Waiting for CPU";
            setChanged();
        }
    }
    static int room(ItemStack prior,ItemStack next){
        if(next.isEmpty() || !prior.isEmpty() && !ItemStack.isSameItemSameComponents(prior,next))return 0;
        return Math.max(0,next.getMaxStackSize()-prior.getCount());
    }
    void jobsChanged(){preparedRecipes=null;}

    // Empty lanes have no recipe, inventory or work. Bind their controls only when a recipe arrives.
    void installLane(int index,Job job){
        var jobs=settings.jobs;
        if(index<0)index=jobs.size();
        var pending=settings.pendingLanes.get(index);
        if(pending!=null){
            job.priority=pending.priority();
            // Orders own their totals. Ordinary recipes consume the pending batch and any empty-row lock.
            if(job.orderJob==null){
                job.batch=ManufacturingService.roundFabricationBatch(this,job,pending.batch());
                settings.pendingLanes.remove(index);
            }
        }
        while(jobs.size()<=index)jobs.add(null);
        jobs.set(index,job);
        jobsChanged();
    }
    FurnaceRecipes.Index prepareFurnace(ServerLevel world){
        var index=FurnaceRecipes.at(world,extractor);
        if(preparedRecipes==index)return index;
        var primaryJobs=new LinkedHashMap<String,Job>();
        boolean changed=false;
        for(var job:settings.jobs){
            if(job==null)continue;
            job.primary=null;
            if(job.smeltingOutput==null){
                var legacy=index.ids().get(job.id);
                if(legacy!=null){
                    job.smeltingOutput=legacy.output();
                    if(job.progress>0)job.activeRecipe=legacy.id();
                }else if(!job.output.isEmpty())job.smeltingOutput=item(job.output);
                else if(index.outputs().containsKey(job.id))job.smeltingOutput=job.id;
                changed|=job.smeltingOutput!=null;
            }
            var primary=primaryJobs.putIfAbsent(job.selection(),job);
            if(primary==null)continue;
            job.primary=primary;
            // Keep each saved stack in its original capability slot.
            if(!job.oldBuffer){
                primary.enabled|=job.enabled;
                primary.priority=Math.max(primary.priority,job.priority);
                primary.batch=primary.batch==0 || job.batch==0?0:addCount(primary.batch,job.batch);
                primary.produced=addCount(primary.produced,job.produced);
                job.oldBuffer=true;
                changed=true;
            }
        }
        preparedRecipes=index;
        if(changed)setChanged();
        return index;
    }
    private static long addCount(long a,long b){return a+Math.min(b,Long.MAX_VALUE-a);}
    boolean canExtractInput(int slot){
        if(furnace && level instanceof ServerLevel world)prepareFurnace(world);
        var job=at(slot);
        return job!=null && !job.configuration().enabled;
    }
    int accepts(int slot,ItemStack stack){
        if(kind.fabrication())return acceptsManual(slot,stack)?room(stack(slot),stack):0;
        if(!furnace || !isInput(slot) || stack.isEmpty() || !(level instanceof ServerLevel world))return 0;
        var index=prepareFurnace(world);
        Job j=at(slot);
        if(j==null || j.primary!=null || !j.enabled)return 0;
        int space=room(j.input,stack);
        return space>0 && acceptsRecipe(world,index,j.selection(),stack,RecoveryRecipes.assembly(this,ownerId()).mode())?space:0;
    }
    boolean acceptsSupply(ItemStack stack){
        if(settings.collectionPending || !hasSupply() || stack.isEmpty() || !(level instanceof ServerLevel world))return false;
        if(biological())return net.sprocketgames.mainframe.hardware.BiologicalCatalogue.accepts(world,ownerId(),stack);
        if(kind.fabrication())return FabricationRecipes.acceptsIngredient(world,type(),stack);
        if(!furnace)return false;
        var assembly=RecoveryRecipes.assembly(this,ownerId());
        if(assembly.injector()!=null && assembly.injector().accepts(0,stack))return true;
        // Storage accepts valid feedstock even when no processing row is available.
        var index=prepareFurnace(world);
        String process=assembly.mode();
        for(var job:settings.jobs){
            if(job!=null && job.primary==null && acceptsRecipe(world,index,job.selection(),stack,process))return true;
        }
        return index.outputs().keySet().stream().anyMatch(output->acceptsRecipe(world,index,output,stack,process));
    }
    boolean hasLane(){
        return settings.jobs.stream().filter(j->j!=null && j.primary==null).count()<Math.min(4,NetworkConfig.MACHINE_RECIPES.get());
    }
    int vacantLane(){
        if(!hasLane())return -1;
        for(int i=0;i<4;i++){
            if(i<settings.jobs.size() && settings.jobs.get(i)!=null)continue;
            if(!settings.pendingLanes.getOrDefault(i,ProductionView.LaneSettings.DEFAULT).locked())return i;
        }
        return -1;
    }

    private long nextRouting;
    private long settleUntil,settleLimit;
    private int stockCount;
    private void observeSupply(long now){
        int total=0;
        for(var stack:supply)total+=stack.getCount();
        if(total>stockCount){
            // Allow staggered hopper input, but keep a continuous feed moving.
            if(stockCount==0 || now>settleLimit)settleLimit=now+80;
            settleUntil=Math.min(settleLimit,now+10);
        }
        stockCount=total;
    }
    private void expireTransfers(ServerLevel world){
        if(settings.transfers.isEmpty())return;
        if(settings.transfers.entrySet().removeIf(entry->{
            var recipe=FabricationRecipes.get(world,type(),entry.getKey());
            return recipe==null || entry.getValue()<=0 || planSupply(new Job(recipe.id()),recipe.ingredients())==null;
        }))setChanged();
    }
    boolean preferTransfer(ServerLevel world,String id,int batches){
        var recipe=FabricationRecipes.get(world,type(),id);
        if(recipe==null || batches<=0 || monitor.recipePaused(id) || orders.automaticRecipeBlocked(id)
                || orders.needsStockForOrder(world,recipe))return false;
        expireTransfers(world);
        for(var other:settings.transfers.keySet())if(!other.equals(id) &&
                FabricationRecipes.overlaps(recipe,FabricationRecipes.get(world,type(),other)))return false;
        boolean existing=false;
        for(var job:settings.jobs){
            if(job==null || job.manualRow!=null)continue;
            if(job.id.equals(id)){
                if(!job.enabled || job.orderJob!=null || job.orderBuffer || job.batch>0 && job.produced>=job.batch)return false;
                existing=true;
            }
        }
        if(!existing && vacantLane()<0)return false;
        // The dry run counts existing stock too, so repeat clicks must not add it twice.
        settings.transfers.merge(id,batches,Math::max);
        nextRouting=0;
        return true;
    }
    private boolean yieldsStock(ServerLevel world,Job job,FabricationRecipes.Recipe recipe,int cpuRating){
        if(job.orderJob!=null)return false;
        if(orders.needsStockForOrder(world,recipe))return true;
        if(job.automaticRecipe){
            for(var locked:settings.jobs){
                if(locked==null || locked==job || locked.orderJob!=null || locked.orderBuffer
                        || locked.automaticRecipe || !locked.enabled
                        || locked.batch>0 && locked.produced>=locked.batch || monitor.recipePaused(locked.id))continue;
                var pinned=FabricationRecipes.get(world,type(),locked.id);
                if(pinned!=null && pinned.minMips()<=cpuRating && FabricationRecipes.overlaps(recipe,pinned)
                        && room(locked.output,pinned.result())>=pinned.count()
                        && (locked.manualRow==null?planSupply(locked,pinned.ingredients())!=null
                        :supply.stream().anyMatch(stock->pinnedInput(locked,pinned,stock)>=0)))return true;
            }
        }
        if(settings.transfers.containsKey(recipe.id()))return false;
        for(var id:settings.transfers.keySet()){
            var wanted=FabricationRecipes.get(world,type(),id);
            if(wanted!=null && wanted.minMips()<=cpuRating && FabricationRecipes.overlaps(recipe,wanted))return true;
        }
        if(job.orderJob!=null || !job.automaticRecipe || job.reuse || job.batch>0)return false;
        for(var other:FabricationRecipes.extensions(world,recipe)){
            if(other.minMips()>cpuRating || orders.automaticRecipeBlocked(other.id())
                    || monitor.recipePaused(other.id()))continue;
            if(world.getGameTime()<settleUntil)return true;
            if(settings.jobs.stream().anyMatch(j->j!=null && j.manualRow==null && j.id.equals(other.id()) &&
                    (!j.enabled || j.batch>0 && j.produced>=j.batch)))continue;
            if(other.ingredients().stream().anyMatch(i->supply.stream().noneMatch(i::accepts)))continue;
            if(planSupply(new Job(other.id()),other.ingredients())!=null)return true;
        }
        return false;
    }
    private void routeReagent(InjectorEntity injector){
        for(int i=0;i<SUPPLY_SLOTS;i++){
            var stock=supply.get(i);
            if(stock.isEmpty() || !injector.inventory.canPlaceItem(0,stock))continue;
            var current=injector.inventory.getItem(0);
            int moved=Math.min(stock.getCount(),room(current,stock));
            if(moved<=0)continue;
            injector.inventory.setItem(0,stock.copyWithCount(current.getCount()+moved));
            set(SUPPLY_BASE+i,stock.copyWithCount(stock.getCount()-moved));
        }
    }

    private int pinnedInput(Job job,FabricationRecipes.Recipe recipe,ItemStack stock){
        for(int role=0;role<slotsPerRow()-1;role++){
            if(room(job.ingredient(role),stock)>0 && FabricationRecipes.manualMatch(recipe,job,role,stock)!=null)return role;
        }
        return -1;
    }

    private void feedLockedManualRows(ServerLevel world,int cpuRating){
        for(int lane=0;lane<settings.jobs.size();lane++){
            var job=settings.jobs.get(lane);
            if(job==null || job.manualRow==null || job.directRemainder || job.automaticRecipe || !job.enabled
                    || job.batch>0 && job.produced>=job.batch || monitor.recipePaused(job.id))continue;
            var recipe=FabricationRecipes.get(world,type(),job.id);
            if(recipe==null || recipe.minMips()>cpuRating || room(job.output,recipe.result())<recipe.count())continue;
            for(int s=0;s<SUPPLY_SLOTS;s++){
                var stock=supply.get(s);
                if(stock.isEmpty() || orders.needsStockForOrder(world,stock)
                        || recipe.ingredients().stream().noneMatch(input->input.accepts(stock)))continue;
                int role=pinnedInput(job,recipe,stock);
                if(role<0)continue;
                var prior=job.ingredient(role);
                int moved=Math.min(stock.getCount(),room(prior,stock));
                job.ingredient(role,stock.copyWithCount(prior.getCount()+moved));
                job.manualRevision=-1;
                set(SUPPLY_BASE+s,stock.copyWithCount(stock.getCount()-moved));
                setChanged();
            }
        }
    }

    void routeStock(ServerLevel world,int cpuRating){
        if(!kind.hasInputs())return;
        for(int i=0;i<settings.jobs.size();i++){
            var job=settings.jobs.get(i);
            if(job==null || !job.reuse || job.output.isEmpty() || !job.enabled)continue;
            int moved=intakeItems(job.output,job.output.getCount());
            if(moved>0)job.output.shrink(moved);
        }
        if(kind.fabrication()){
            expireTransfers(world);
            feedLockedManualRows(world,cpuRating);
        }
        boolean empty=supply.stream().allMatch(ItemStack::isEmpty);
        if(kind.fabrication() && empty && orders.held()){
            settings.finishedRecipes.clear();
            setChanged();
        }
        // Reclaim only idle, unpinned lanes. Never move paid work or buffered items.
        for(int i=0;i<settings.jobs.size();i++){
            var job=settings.jobs.get(i);
            if(job!=null && job.orderJob==null && job.automaticRecipe && job.enabled && (!job.reuse || job.orderBuffer) && !job.buffered() && job.progress==0
                    && job.batch==0 && (empty || job.orderBuffer || !furnace && readySupply(world,job,null,cpuRating)==null
                    || furnace && supply.stream().noneMatch(stack->!stack.isEmpty() && prepareFurnace(world).match(world,job.selection(),stack)!=null))){
                settings.jobs.set(i,null);
                jobsChanged();
                setChanged();
            }
        }
        if(empty)return;
        int vacant=vacantLane();
        if(vacant<0)return;
        if(furnace){
            for(var stack:supply)if(!stack.isEmpty())ensureSupplyRow(stack);
            return;
        }
        var candidates=FabricationRecipes.automatic(world,type());
        if(!settings.transfers.isEmpty()){
            candidates=new ArrayList<>(candidates);
            candidates.sort(Comparator.comparing(r->!settings.transfers.containsKey(r.id())));
        }
        for(var recipe:candidates){
            if(recipe.minMips()>cpuRating || orders.automaticRecipeBlocked(recipe.id()) ||
                    settings.jobs.stream().anyMatch(j->j!=null && (j.manualRow==null || !j.automaticRecipe) && j.id.equals(recipe.id())))continue;
            if(recipe.ingredients().stream().anyMatch(i->supply.stream().noneMatch(i::accepts)))continue;
            var candidate=new Job(recipe.id());
            candidate.automaticRecipe=true;
            if(planSupply(candidate,recipe.ingredients())==null || yieldsStock(world,candidate,recipe,cpuRating))continue;
            candidate.operator=ownerId();
            installLane(vacant,candidate);
            setChanged();
            vacant=vacantLane();
            if(vacant<0)break;
        }
    }
    void ensureSupplyRow(ItemStack stack){
        if(!furnace)return;
        int vacant=vacantLane();
        if(vacant<0)return;
        var target=intake(stack,false,vacant);
        if(target==null || at(target.slot())!=null)return;
        var job=new Job(target.output());job.automaticRecipe=true;job.smeltingOutput=target.output();
        installLane(target.slot()/2,job);
    }
    int supplyCapacity(int slot,ItemStack stack){
        if(!supplySlot(slot) || !acceptsSupply(stack))return 0;
        var prior=stack(slot);
        if(prior.isEmpty() && supply.stream().anyMatch(s->!s.isEmpty() && room(s,stack)>0))return 0;
        return room(prior,stack);
    }
    int intakeItems(ItemStack stack,int requested){
        if(!acceptsSupply(stack))return 0;
        int remaining=Math.min(requested,stack.getCount());
        int original=remaining;
        for(int pass=0;pass<2 && remaining>0;pass++)for(int i=0;i<SUPPLY_SLOTS && remaining>0;i++){
            var prior=supply.get(i);
            if(prior.isEmpty()!=(pass==1))continue;
            int n=Math.min(remaining,room(prior,stack));
            if(n>0){supply.set(i,stack.copyWithCount(prior.getCount()+n));remaining-=n;}
        }
        if(remaining!=original){ensureSupplyRow(stack);setChanged();}
        return original-remaining;
    }
    int externalSlot(int i){return hasSupply() && i>=size()?SUPPLY_BASE+i-size():i;}
    boolean hasIntake(Face face){
        return furnace && openFace(face) && (mode(face)==Mode.INPUT || mode(face)==Mode.BOTH);
    }
    int exposedSlots(Face face){return openFace(face)?size()+(hasSupply()?SUPPLY_SLOTS:hasIntake(face)?1:0):0;}

    FurnaceIntake intake(ItemStack stack,boolean automated,int vacant){
        if(!furnace || stack.isEmpty() || !(level instanceof ServerLevel world))return null;
        var index=prepareFurnace(world);
        var buffers=new ArrayList<FurnaceIntake.Buffer>();
        for(int slot=0;slot<size();slot+=2){
            var job=at(slot);
            if(job!=null && job.primary==null)
                buffers.add(new FurnaceIntake.Buffer(slot,job.selection(),room(job.input,stack),job.enabled));
        }
        int vacantSlot=vacant>=0?vacant*2:-1;
        String process=RecoveryRecipes.assembly(this,ownerId()).mode();
        return FurnaceIntake.choose(buffers,index.outputs().keySet(),out->acceptsRecipe(world,index,out,stack,process),
                vacantSlot,stack.getMaxStackSize(),NetworkConfig.MACHINE_RECIPES.get(),automated);
    }
    String unconfiguredFurnaceOutput(ServerLevel world,ItemStack stack,UUID actor){
        var index=prepareFurnace(world);
        var configured=new HashSet<String>();
        for(var job:settings.jobs)if(job!=null && job.primary==null)configured.add(job.selection());
        String process=RecoveryRecipes.assembly(this,ownerId()).mode();
        for(String output:index.outputs().keySet()){
            if(!configured.contains(output) && acceptsRecipe(world,index,output,stack,process)
                    && !MaterialCatalogue.concealed(world,actor,output))return output;
        }
        return null;
    }
    int legacyIntakeItems(ItemStack stack,int requested){
        var target=intake(stack,false,vacantLane());
        if(target==null)return 0;
        int amount=target.accepted(Math.min(requested,stack.getCount()));
        if(amount<=0)return 0;
        insertIntake(target,stack,amount);
        setChanged();
        return amount;
    }
    void insertIntake(FurnaceIntake target,ItemStack stack,int amount){
        var job=at(target.slot());
        if(job==null){
            job=new Job(target.output());
            job.smeltingOutput=target.output();
            installLane(target.slot()/2,job);
        }
        job.input=stack.copyWithCount(job.input.getCount()+amount);
    }
    boolean acceptsManual(int slot,ItemStack stack){
        if(supplySlot(slot))return acceptsSupply(stack);
        if(kind.fabrication()){
            var job=at(slot);
            if(job==null || job.orderBuffer || !isInput(slot) || !(level instanceof ServerLevel world))return false;
            if(job.manualRow!=null){
                if(job.automaticRecipe && !job.directRemainder)return FabricationRecipes.acceptsIngredient(world,type(),stack);
                var recipe=FabricationRecipes.get(world,type(),job.id);
                return recipe!=null && FabricationRecipes.manualMatch(recipe,job,role(slot),stack)!=null;
            }
            var recipe=FabricationRecipes.get(world,type(),job.id);
            return recipe!=null && role(slot)<recipe.ingredients().size() && recipe.ingredients().get(role(slot)).accepts(stack);
        }
        if(!furnace || slot<0 || slot%2!=0 || stack.isEmpty() || !(level instanceof ServerLevel world))return false;
        var index=prepareFurnace(world);
        var job=at(slot);
        return job!=null && job.primary==null &&
                acceptsRecipe(world,index,job.selection(),stack,RecoveryRecipes.assembly(this,ownerId()).mode());
    }
    private static boolean acceptsRecipe(ServerLevel world,FurnaceRecipes.Index index,String output,ItemStack stack,String mode){
        var recipe=index.match(world,output,stack);
        return recipe!=null && RecoveryRecipes.supports(world,recipe,stack,mode);
    }
    void dropCreativeContents(ServerLevel world){
        for(int i=0;i<SUPPLY_SLOTS;i++){
            var stored=supply.set(i,ItemStack.EMPTY);
            if(!stored.isEmpty())Block.popResource(world,getBlockPos(),stored);
        }
        for(int slot=0;slot<size();slot++){
            var stack=stack(slot);
            if(stack.isEmpty())continue;
            set(slot,ItemStack.EMPTY);
            Block.popResource(world,getBlockPos(),stack);
        }
        setChanged();
    }
    public boolean furnace(){return furnace;}
    FabricationRecipes.ManualMatch manualMatch(ServerLevel world,Job job){
        int revision=ManufacturingService.catalogueRevision();
        if(job.manualRevision==revision)return job.manualMatch;
        job.manualRevision=revision;
        job.manualMatch=null;
        if(!job.automaticRecipe || job.directRemainder){
            var recipe=FabricationRecipes.get(world,type(),job.id);
            job.manualMatch=recipe==null?null:FabricationRecipes.manualMatch(recipe,job,-1,ItemStack.EMPTY);
        }else if(!job.input.isEmpty() || !job.second.isEmpty() || !job.third.isEmpty()){
            UUID actor=job.operator==null?ownerId():job.operator;
            for(var recipe:FabricationRecipes.automatic(world,type())){
                var match=FabricationRecipes.manualMatch(recipe,job,-1,ItemStack.EMPTY);
                if(match==null || !FabricationRecipes.visible(world,actor,recipe))continue;
                if(job.manualMatch!=null){job.manualMatch=null;break;}
                job.manualMatch=match;
            }
        }
        return job.manualMatch;
    }
    FabricationRecipes.Recipe fabricationRecipe(ServerLevel world,Job job){
        if(job.manualRow==null)return FabricationRecipes.get(world,type(),job.id);
        var match=manualMatch(world,job);
        return match==null?null:match.recipe();
    }
    private FabricationRecipes.Recipe activeFabrication(ServerLevel world,Job job){
        var recipe=fabricationRecipe(world,job);
        var fingerprint=recipe==null?null:recipe.fingerprint();
        job.throughputFor(fingerprint);
        if(!Objects.equals(fingerprint,job.activeRecipe)){
            job.activeRecipe=fingerprint;
            job.progress=0;
            job.lastWork=Long.MIN_VALUE;
            setChanged();
        }
        if(recipe==null)job.status=job.manualRow!=null && job.automaticRecipe?"Missing input":"Recipe unavailable";
        return recipe;
    }
    private record SupplyBatch(ItemStack[] additions,int[][] take) {}
    private static final SupplyBatch DIRECT_INPUTS=new SupplyBatch(new ItemStack[0],new int[0][]);
    private SupplyBatch planSupply(Job job,List<FabricationRecipes.Ingredient> ingredients){
        int[] available=supply.stream().mapToInt(ItemStack::getCount).toArray();
        int[] required=new int[ingredients.size()];
        boolean[][] accepts=new boolean[ingredients.size()][SUPPLY_SLOTS];
        for(int i=0;i<ingredients.size();i++){
            var manual=job.ingredient(i);var ingredient=ingredients.get(i);
            if(!manual.isEmpty() && !ingredient.accepts(manual))return null;
            required[i]=Math.max(0,ingredient.count()-manual.getCount());
            for(int s=0;s<SUPPLY_SLOTS;s++)accepts[i][s]=ingredient.accepts(supply.get(s)) &&
                    (manual.isEmpty() || ItemStack.isSameItemSameComponents(manual,supply.get(s)));
        }
        if(SupplyAllocation.plan(available,required,accepts)==null)return null;
        var additions=new ItemStack[ingredients.size()];
        int[][] take=new int[ingredients.size()][SUPPLY_SLOTS];
        return matchSupply(job,ingredients,0,available,additions,take)?new SupplyBatch(additions,take):null;
    }
    private boolean matchSupply(Job job,List<FabricationRecipes.Ingredient> ingredients,int index,int[] available,
                                ItemStack[] additions,int[][] take){
        if(index==ingredients.size())return true;
        var ingredient=ingredients.get(index);var manual=job.ingredient(index);
        if(!manual.isEmpty() && !ingredient.accepts(manual))return false;
        int need=Math.max(0,ingredient.count()-manual.getCount());
        if(need==0){additions[index]=ItemStack.EMPTY;return matchSupply(job,ingredients,index+1,available,additions,take);}
        var tried=new ArrayList<ItemStack>();
        for(int candidate=0;candidate<SUPPLY_SLOTS;candidate++){
            var selected=supply.get(candidate);
            if(selected.isEmpty() || !ingredient.accepts(selected) ||
                    !manual.isEmpty() && !ItemStack.isSameItemSameComponents(manual,selected) ||
                    tried.stream().anyMatch(s->ItemStack.isSameItemSameComponents(s,selected)))continue;
            tried.add(selected);
            int left=need;
            for(int slot=0;slot<SUPPLY_SLOTS && left>0;slot++)if(ItemStack.isSameItemSameComponents(selected,supply.get(slot))){
                int n=Math.min(left,available[slot]);take[index][slot]=n;available[slot]-=n;left-=n;
            }
            additions[index]=selected.copyWithCount(need);
            if(left==0 && matchSupply(job,ingredients,index+1,available,additions,take))return true;
            for(int slot=0;slot<SUPPLY_SLOTS;slot++){available[slot]+=take[index][slot];take[index][slot]=0;}
        }
        return false;
    }
    private void allocateSupply(Job job,SupplyBatch batch){
        if(job.orderJob==null && needsSupply(batch))
            settings.transfers.computeIfPresent(job.id,(id,count)->count<=1?null:count-1);
        for(int i=0;i<batch.additions().length;i++){
            var extra=batch.additions()[i];if(extra.isEmpty())continue;
            job.ingredient(i,extra.copyWithCount(extra.getCount()+job.ingredient(i).getCount()));
            if(kind.fabrication())stockCount=Math.max(0,stockCount-extra.getCount());
            for(int s=0;s<SUPPLY_SLOTS;s++)supply.get(s).shrink(batch.take()[i][s]);
        }
        setChanged();
    }
    private static boolean needsSupply(SupplyBatch plan){
        return Arrays.stream(plan.additions()).anyMatch(s->!s.isEmpty());
    }
    private boolean higherSupplyReady(ServerLevel world,Job current,RecoveryRecipes.Assembly assembly,CpuEntity cpu,int cpuRating,int lanes){
        if(current.configuration().priority==2)return false;
        for(var job:settings.jobs){
            if(job==null || job==current)continue;
            var config=job.configuration();
            if(kind.fabrication() && !orders.permits(job,cpu) || !config.enabled || config.priority<=current.configuration().priority || settings.phase>=(1<<config.priority) ||
                    config.batch>0 && config.produced>=config.batch || monitor.recipePaused(config.selection()) || alreadyScheduled(config,lanes))continue;
            if(kind.fabrication()){
                var recipe=fabricationRecipe(world,job);
                if(recipe==null || room(job.output,recipe.result())<recipe.count() || recipe.minMips()>cpuRating)continue;
            }
            var plan=readySupply(world,job,assembly,cpuRating);
            if(plan!=null && needsSupply(plan))return true;
        }
        return false;
    }
    private SupplyBatch readySupply(ServerLevel world,Job job,RecoveryRecipes.Assembly assembly,int cpuRating){
        if(kind.fabrication()){
            if(job.manualRow!=null){
                var match=manualMatch(world,job);
                return match!=null && match.complete(job)?DIRECT_INPUTS:null;
            }
            var recipe=FabricationRecipes.get(world,type(),job.id);
            if(recipe==null)return null;
            var plan=planSupply(job,recipe.ingredients());
            return plan!=null && needsSupply(plan) && yieldsStock(world,job,recipe,cpuRating)?null:plan;
        }
        var recipes=prepareFurnace(world);
        var choices=new ArrayList<ItemStack>();
        if(!job.input.isEmpty())choices.add(job.input);
        else choices.addAll(supply);
        for(var stack:choices){
            if(stack.isEmpty())continue;
            var variant=recipes.match(world,job.selection(),stack);if(variant==null)continue;
            var process=RecoveryRecipes.process(world,variant,stack,assembly,job);
            if(process==null)continue;
            // Reagent and output requirements must already be satisfied before drawing shared stock.
            if(process.waiting(stack.copyWithCount(process.inputs()),job.output)!=null)continue;
            var plan=planSupply(job,List.of(new FabricationRecipes.Ingredient(List.of(item(stack)),process.inputs())));
            if(plan!=null)return plan;
        }
        return null;
    }
    private static String fabricationWaiting(Job job,FabricationRecipes.Recipe recipe){
        return recipe.waiting(index->{
            var stack=job.ingredient(index);
            return recipe.ingredients().get(index).accepts(stack)?stack.getCount():0;
        },room(job.output,recipe.result()));
    }
    private long nextExportTick;
    private final Job[] active=new Job[256];
    private final ItemStack[] results=new ItemStack[256];
    private final long[] goals=new long[256];
    private final int[] cursorAtLane=new int[256], phaseAtLane=new int[256];
    private int cpuRemainder;
    void resetAllocation(){cpuRemainder=0;}
    private int cpuAllowance(int capacity,int remaining){
        if(!settings.cpuLimited)return remaining;
        // Carry only the fraction of a work unit that could not be scheduled this tick.
        long hundredths=(long)capacity*settings.cpuPercent+cpuRemainder;
        cpuRemainder=(int)(hundredths%100);
        return Math.min(remaining,(int)(hundredths/100));
    }
    private void exportIfDue(ServerLevel world,long now){
        if(!settings.collectionPending && settings.export && now>=nextExportTick){nextExportTick=now+4;export(world);}
    }
    public boolean synthesisMachine(){return synthesiser!=null;}
    public void serviceInventory(String hostName){
        lastService=level.getGameTime();
        host=hostName;
        exportIfDue((ServerLevel)level,lastService);
    }
    public int visit(CpuEntity cpu,String hostName,IntUnaryOperator fund,int capacity,int allowance,java.util.function.BooleanSupplier admit){
        long now=level.getGameTime();if(lastVisit==now)return 0;
        lastVisit=lastService=now;host=hostName;
        var w=(ServerLevel)level;
        if(cpu==null && orders.bound())orders.sync(null,List.of());
        if(productionPaused()){
            exportIfDue(w,now);
            return 0;
        }
        var recipes=furnace?prepareFurnace(w):null;
        var assembly=furnace?RecoveryRecipes.assembly(this,ownerId()):null;
        // An existing lane can start between routing passes.
        if(kind.fabrication())observeSupply(now);
        int cpuRating=cpu==null || cpu.formation()==null?0:cpu.formation().processing();
        if(now>=nextRouting){
            nextRouting=now+5;
            if(assembly!=null && assembly.injector()!=null)routeReagent(assembly.injector());
            routeStock(w,cpuRating);
        }
        exportIfDue(w,now);
        if(synthesiser!=null)return synthesiser.visit(w,AdvancedNetwork.forCpu(cpu),cpuAllowance(capacity,allowance),fund,admit);
        Set<Job> dedicated=Collections.newSetFromMap(new IdentityHashMap<>());
        if(furnace)for(var buffer:settings.jobs)if(buffer!=null && !buffer.input.isEmpty() && readySupply(w,buffer,assembly,cpuRating)!=null)
            dedicated.add(buffer.configuration());
        int n=settings.jobs.size(),paid=0,lanes=0;
        int max=cpuAllowance(capacity,allowance);
        for(int checked=0;n>0 && checked<Math.min(furnace?n*4:32,lanes==0?n*4:n)
                && lanes<Math.min(furnace?active.length:4,Math.max(0,max));checked++){
            if(settings.turn>=n){settings.turn=0;settings.phase=(settings.phase+1)%4;}
            int selected=settings.turn++;
            Job j=settings.jobs.get(selected);
            if(j==null)continue;
            Job configuration=j.configuration();
            if(kind.fabrication() && !orders.permits(j,cpu) || !configuration.enabled || configuration.batch>0 && configuration.produced>=configuration.batch ||
                    monitor.recipePaused(configuration.selection()) || settings.phase>=(1<<configuration.priority) || alreadyScheduled(configuration,lanes))continue;
            if(furnace && j.input.isEmpty() && dedicated.contains(configuration))continue;
            var batchPlan=readySupply(w,j,assembly,cpuRating);
            if(batchPlan!=null && needsSupply(batchPlan) && higherSupplyReady(w,j,assembly,cpu,cpuRating,lanes))continue;
            ItemStack effective=j.input;
            if(batchPlan!=null && furnace && !batchPlan.additions()[0].isEmpty())
                effective=batchPlan.additions()[0].copyWithCount(j.input.getCount()+batchPlan.additions()[0].getCount());
            if(furnace && effective.isEmpty())for(var stored:supply){
                if(!stored.isEmpty() && recipes.match(w,j.selection(),stored)!=null){effective=stored;break;}
            }
            ItemStack output;long goal;
            if(furnace){
                var variant=recipes.match(w,j.selection(),effective);
                if(variant==null){
                    j.status=recipes.outputs().containsKey(j.selection())?"Missing input":"Recipe unavailable";
                    continue;
                }
                var process=RecoveryRecipes.process(w,variant,effective,assembly,j);
                if(process==null){
                    if(assembly.known())j.throughputFor(null);
                    j.status=assembly.known()?"Incompatible mode":"Waiting for attachments";
                    continue;
                }
                j.throughputFor(process.key());
                if(!process.matches(j.activeRecipe)){
                    j.activeRecipe=process.key();
                    j.progress=0;
                    setChanged();
                }
                var waiting=process.waiting(effective,j.output);
                if(waiting!=null){j.waiting(waiting,process.output());continue;}
                output=process.output();goal=process.work();
            }else if(kind.fabrication()){
                var recipe=activeFabrication(w,j);
                if(recipe==null || !orders.matches(j,recipe))continue;
                if(recipe.minMips()>cpuRating){
                    j.status="Requires "+recipe.minMips()+" MIPS";
                    continue;
                }
                var waiting=room(j.output,recipe.result())<recipe.count()?"Output full":batchPlan==null?"Missing input":null;
                if(waiting!=null){j.waiting(waiting,recipe.result());continue;}
                output=recipe.result();
                goal=recipe.work();
            }else continue;
            int count=output.getCount();
            if(count<1){j.status="Recipe unavailable";continue;}
            if(room(j.output,output)<count){j.waiting("Output full",output);continue;}
            cursorAtLane[lanes]=selected;phaseAtLane[lanes]=settings.phase;
            active[lanes]=j;results[lanes]=output;goals[lanes++]=goal;
        }
        boolean admitted=lanes>0 && admit.getAsBoolean();
        boolean postponed=false;
        for(int lane=0;lane<lanes;lane++){
            Job j=active[lane];ItemStack output=results[lane];long goal=goals[lane];
            active[lane]=null;results[lane]=null;
            if(!admitted){j.status="Waiting for RAM";continue;}
            var batchPlan=readySupply(w,j,assembly,cpuRating);
            if(batchPlan==null){j.status="Missing input";continue;}
            long needed=Math.max(0,goal-j.progress);
            int want=ProductionWork.share(max-paid,lanes-lane,needed);
            int work=want==0?0:fund.applyAsInt(want);
            if(work==0 && want>0 && !postponed){
                settings.turn=cursorAtLane[lane];settings.phase=phaseAtLane[lane];postponed=true;
            }
            if(work>0 || needed==0)allocateSupply(j,batchPlan);
            if(work>0){
                j.displayedGoal=goal;
                monitor.paid(now,work,0,true);
                paid+=work;j.progress+=work;setChanged();lastProductive=now;j.lastWork=now;
                if(j.throughput==null)j.throughput=new WorkThroughput();
                j.throughput.record(now,work,output.getCount(),goal);
            }
            if(work>0)j.status="Working";
            else if(!j.status.equals("Working") || now-j.lastWork>5)j.status="Waiting for CPU";
            if(j.progress<goal)continue;
            if(kind.fabrication()){
                var recipe=activeFabrication(w,j);
                if(recipe==null || j.progress<recipe.work() || !allowed(ownerId()))continue;
                var manual=j.manualRow==null?null:manualMatch(w,j);
                String waiting=manual==null?fabricationWaiting(j,recipe):
                        !manual.complete(j)?"Missing input":room(j.output,recipe.result())<recipe.count()?"Output full":null;
                if(waiting!=null){j.waiting(waiting,recipe.result());continue;}
                ItemStack sourcePickaxe=ItemStack.EMPTY;
                if(recipe.output().equals("mainframe:precision_pickaxe"))
                    for(int i=0;i<recipe.ingredients().size();i++)
                        if(recipe.ingredients().get(i).items().contains("minecraft:diamond_pickaxe")){
                            sourcePickaxe=j.ingredient(manual==null?i:manual.slots()[i]).copy();break;
                        }
                output=recipe.result();
                if(!sourcePickaxe.isEmpty()){
                    output.setDamageValue(sourcePickaxe.getDamageValue());
                    output.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,
                            net.sprocketgames.mainframe.hardware.PrecisionPickaxe.withSilkTouch(sourcePickaxe,
                                    w.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)));
                }
                // Check the actual result, including any inherited tool components, before spending inputs.
                if(room(j.output,output)<output.getCount()){j.waiting("Output full",output);continue;}
                for(int i=0;i<recipe.ingredients().size();i++)
                    j.ingredient(manual==null?i:manual.slots()[i]).shrink(recipe.ingredients().get(i).count());
                j.manualRevision=-1;
            }
            String processedItem=null;
            int processedCount=0;
            boolean enhanced=false;
            if(furnace){
                // Nothing is reserved. Revalidate at completion because other lanes may share the injector.
                var variant=recipes.match(w,j.selection(),j.input);
                if(variant==null){j.status="Missing input";continue;}
                var current=RecoveryRecipes.assembly(this,ownerId());
                var process=RecoveryRecipes.process(w,variant,j.input,current,j);
                if(process==null){j.status=current.known()?"Incompatible mode":"Waiting for attachments";continue;}
                if(!process.matches(j.activeRecipe) || !allowed(ownerId())){
                    j.status="Waiting for CPU";continue;
                }
                var waiting=process.waiting(j.input,j.output);
                if(waiting!=null){j.waiting(waiting,process.output());continue;}
                processedItem=item(j.input);
                processedCount=process.inputs();
                j.input.shrink(processedCount);
                if(process.amount()>0){process.injector().consume(process.amount());enhanced=true;}
                output=process.output();
            }
            int count=output.getCount();
            j.output=output.copyWithCount(j.output.getCount()+count);
            var configuration=j.configuration();
            if(kind.fabrication())orders.completed(j,count);
            monitor.completed(now,count);
            configuration.produced=addCount(configuration.produced,count);
            j.progress=0;setChanged();
            ProductionTracking.record(w, ProductionTracking.Metric.MANUFACTURED_ITEMS,
                    configuration.operator == null ? ownerId() : configuration.operator, ownerId(), item(output), count);
            if(enhanced)net.sprocketgames.mainframe.hardware.MainframeMilestones.award(w,ownerId(),net.sprocketgames.mainframe.hardware.MainframeMilestones.INDUSTRIAL_REVOLUTION);
            if(processedItem!=null)net.sprocketgames.mainframe.hardware.MaterialResearch.processed(w,ownerId(),kind.id,processedItem,processedCount);
        }
        if(extractor && paid>0 && assembly.resonator()!=null)resonate(w,assembly.resonator());
        if(furnace && !extractor && paid>0 && assembly.regulator()!=null)ThermalRegulatorBlock.pulse(w,assembly.regulator());
        light(w,paid);
        return paid;
    }

    void resonate(ServerLevel world,BlockPos pos){
        long now=world.getGameTime();
        if(lastResonance==now && pos.equals(activeResonator))return;
        activeResonator=pos;
        lastResonance=now;
        ResonanceControllerBlock.pulse(world,pos);
    }
    long ticksSinceResonance(BlockPos pos,long now){
        return pos.equals(activeResonator)?now-lastResonance:Long.MAX_VALUE;
    }
    long lastProductiveTick(){return lastProductive;}

    void markProductive(ServerLevel world){lastProductive=world.getGameTime();light(world,1);}
    private void light(ServerLevel w,int paid){
        if(paid>0 && !getBlockState().getValue(BlockStateProperties.LIT)){
            w.setBlock(worldPosition,getBlockState().setValue(BlockStateProperties.LIT,true),2);
            w.scheduleTick(worldPosition,getBlockState().getBlock(),12);
        }
    }
    private boolean alreadyScheduled(Job configuration,int lanes){
        for(int i=0;i<lanes;i++)if(active[i].configuration()==configuration)return true;
        return false;
    }
    void clearLight(long now){
        if(lastProductive==Long.MIN_VALUE || now-lastProductive>=12){
            level.setBlock(worldPosition,getBlockState().setValue(BlockStateProperties.LIT,false),2);
        }else{
            level.scheduleTick(worldPosition,getBlockState().getBlock(),(int)(12-(now-lastProductive)));
        }
    }
    // Each slot/face pair continues its destination scan on the next pass, even for large third-party inventories.
    private int[] destinationOffsets=new int[0];
    void export(ServerLevel w){
        int n=settings.jobs.size()*Face.values().length;
        if(destinationOffsets.length<n)destinationOffsets=Arrays.copyOf(destinationOffsets,n);
        for(int inspected=0;inspected<Math.min(16,n);inspected++){
            int key=Math.floorMod(settings.exportCursor++,n);
            Face f=Face.values()[key/settings.jobs.size()];int slot=outputSlot(key%settings.jobs.size());
            if(at(slot)!=null && at(slot).reuse)continue;
            var source=stack(slot);if(!permits(f,source,false))continue;
            var target=worldPosition.relative(direction(f));if(!LoadedWorld.loaded(w,target))continue;
            if(LoadedWorld.blockEntity(w,target) instanceof WiredDevice other && !AccessPolicy.teammate(ownerId(),other.ownerId()))continue;
            // permits() checked the owner and both sides of the claim boundary above.
            // Offer one legal stack. A partial insertion still ends this export pass.
            int offer=Math.min(source.getMaxStackSize(),source.getCount());
            String output = item(source);
            var job = settings.jobs.get(key % settings.jobs.size());
            var control = machineControl != null && !machineControl.automatic()
                    ? machineControl : recipeControls.getOrDefault(job.selection(), machineControl);
            int sent = NativeMachine.push(this,w,target,direction(f).getOpposite(),slot,offer,key);
            if (sent > 0) {
                setChanged();
                if (control != null && control.automatic()) {
                    ProductionTracking.record(w, ProductionTracking.Metric.AUTOMATIC_EXPORT_ITEMS,
                            control.operator(), ownerId(), output, sent);
                }
                break;
            }
        }
    }
    int destinationStart(int key,int size){return Math.floorMod(destinationOffsets[key],size);}
    void scanned(int key,int slot,int size){destinationOffsets[key]=(slot+1)%size;}

}
