package net.sprocketgames.mainframe.hardware;

import java.util.*;
import java.util.function.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.SimulationShell.Cell;
import net.sprocketgames.mainframe.runtime.*;

public abstract class BioNode extends BlockEntity {
    static Block controller,hatch,frame,floor,glass;
    static final int CAPACITY=64000;
    int fluid,requested=1,target=256,priority=5;
    long progress;
    boolean enabled;
    String family="",name="";
    long lastVisit=Long.MIN_VALUE;
    SimulationShell.Result shell;
    private record Survey(UUID owner,long time,SimulationShell.Result result) {}
    private static final Map<CpuEntity,Survey> surveys=new WeakHashMap<>();
    private static final Set<BioNode> watching=Collections.newSetFromMap(new WeakHashMap<>());

    private static void changed(net.neoforged.neoforge.event.level.BlockEvent event){
        if(!(event.getLevel() instanceof ServerLevel world))return;
        var p=event.getPos();
        surveys.entrySet().removeIf(entry->{
            var port=entry.getKey();
            var location=port.getBlockPos();
            return port.getLevel()==world && Math.abs(location.getX()-p.getX())<=SimulationShell.MAX_SIDE+1
                    && Math.abs(location.getZ()-p.getZ())<=SimulationShell.MAX_SIDE+1
                    && Math.abs(location.getY()-p.getY())<=SimulationShell.MAX_HEIGHT+1;
        });
        for(var n:watching){
            if(n.getLevel()!=world || n.shell==null || !n.shell.formed())continue;
            var o=n.shell.origin();
            if(p.getX()>=o.x()-1 && p.getX()<=o.x()+n.shell.width()
                    && p.getY()>=o.y()-1 && p.getY()<=o.y()+n.shell.height()
                    && p.getZ()>=o.z()-1 && p.getZ()<=o.z()+n.shell.depth())n.shell=null;
        }
    }
    private UUID host;
    private String status="disconnected";
    private int active,availableRam;
    private static final com.google.gson.Gson JSON=new com.google.gson.Gson();
    BioProjection projection;
    private long generation;
    private long nextSync;

    @Override public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries){
        var tag=new net.minecraft.nbt.CompoundTag();
        if(projection!=null)tag.putString("projection",JSON.toJson(projection));
        return tag;
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
    void receive(String data){
        projection=data.isEmpty()?null:JSON.fromJson(data,BioProjection.class);
    }
    BioProjection scene(){
        return projection==null || getLevel()==null || getLevel().getGameTime()-projection.tick()>65?null:projection;
    }
    private void publish(ServerLevel world,long now){
        if(active==0 && projection==null || active>0 && now<nextSync)return;
        boolean previous=projection!=null;
        projection=null;
        if(active>0){
            var members=BiologicalCatalogue.members(family).stream().filter(o->o.definition().family().id().equals(family)
                    && !o.hidden() && BiologicalCatalogue.known(world,operator,o)).toList();
            if(!members.isEmpty()){
                var o=members.get(Math.floorMod(generation,members.size()));
                var p=getBlockPos();
                projection=new BioProjection(shell.origin().x()-p.getX(),shell.origin().y()-p.getY(),shell.origin().z()-p.getZ(),
                        shell.width(),shell.depth(),shell.height(),o.definition().family().side(),active,
                        o.definition().environment(),o.target(),o.scale(),o.dx(),o.dy(),o.dz(),now);
            }
        }
        nextSync=active>0?now+20:0;
        if(!previous && projection==null)return;
        world.sendBlockUpdated(getBlockPos(),getBlockState(),getBlockState(),2);
    }
    private UUID operator;
    private UUID heldBy;
    public boolean controller(){return !isRemoved() && getBlockState().is(controller);}
    public String label(){return name.isEmpty()?getBlockState().getBlock().getName().getString()+" "+getBlockPos().toShortString():name;}
    public boolean allowWork(UUID computer,boolean allow){
        if(!controller() || !computer.equals(host))return false;
        heldBy=allow?null:computer;
        return true;
    }
    public void release(UUID computer){if(computer.equals(heldBy))heldBy=null;}

    public StarterRule.Reading reading(StarterRule.Input input,UUID actor,long now){
        if(!controller() || !(getLevel() instanceof ServerLevel world) || now-lastVisit>2 || shell==null
                || !shell.formed() || !AccessPolicy.allowed(world,block(shell.hatch()),actor)
                || !world.hasChunkAt(block(shell.hatch())) || !(world.getBlockEntity(block(shell.hatch())) instanceof BioNode tank)
                || !tank.tank())return StarterRule.Reading.missing();
        return switch(input){
            case STORED_FLUID,FLUID_CAPACITY,FLUID_PERCENT -> StarterRule.Reading.storage(input,tank.fluid,CAPACITY,now);
            case MANUFACTURING_WORKING -> StarterRule.Reading.of(active,now);
            case MANUFACTURING_PAUSED -> StarterRule.Reading.of(!enabled || heldBy!=null?1:0,now);
            case MANUFACTURING_BLOCKED -> StarterRule.Reading.of(enabled && heldBy==null && active==0?1:0,now);
            default -> StarterRule.Reading.missing();
        };
    }
    private UUID token=UUID.randomUUID();
    private int produced;
    private long sampleStart;
    private double rate;

    public record View(UUID token,String name,long position,String family,List<String> choices,
                       int width,int depth,int height,int capacity,int requested,int active,int priority,
                       int target,int stock,int fluid,int ram,int available,int consumption,double rate,
                       boolean enabled,String state,BioProjection projection) {}

    private static List<BioNode> connected(CpuEntity cpu,UUID actor){
        if(!MiningService.allowed(cpu,actor) || !(cpu.getLevel() instanceof ServerLevel world))return List.of();
        var network=AdvancedNetwork.forViewer(cpu,actor);
        if(network==null)return List.of();
        var result=network.chambers(actor);
        result.sort(Comparator.comparingLong(node->node.getBlockPos().asLong()));
        return result;
    }

    private static Map<String,BioSimulation.Family> choices(ServerLevel world,UUID actor,UUID owner){
        var choices=new TreeMap<String,BioSimulation.Family>();
        for(var entry:BiologicalCatalogue.organisms()){
            var f=entry.definition().family();
            if(!choices.containsKey(f.id()) && BiologicalCatalogue.known(world,actor,entry)
                    && BiologicalCatalogue.known(world,owner,entry))choices.put(f.id(),f);
        }
        return choices;
    }

    public static List<View> views(CpuEntity cpu,UUID actor){
        var nodes=connected(cpu,actor);
        if(nodes.isEmpty())return List.of();
        var stock=MaterialData.biologicalStock(cpu,actor);
        var families=choices((ServerLevel)cpu.getLevel(),actor,cpu.ownerId());
        var result=new ArrayList<View>();
        for(var n:nodes){
            var world=(ServerLevel)n.getLevel();
            var s=n.shell;
            boolean online=cpu.computerId().equals(n.host) && world.getGameTime()-n.lastVisit<=2;
            boolean formed=online && s!=null && s.formed();
            var f=families.get(n.family);
            int active=formed && n.enabled && f!=null?n.active:0;
            int fluid=-1;
            if(formed && world.hasChunkAt(block(s.hatch())) && AccessPolicy.allowed(world,block(s.hatch()),actor)
                    && world.getBlockEntity(block(s.hatch())) instanceof BioNode tank && tank.tank())fluid=tank.fluid;
            result.add(new View(n.token,n.name,n.getBlockPos().asLong(),f==null?"":f.id(),List.copyOf(families.keySet()),
                    formed?s.width():0,formed?s.depth():0,formed?s.height():0,
                    formed && f!=null?f.capacity(s.width(),s.depth(),s.height()):0,
                    n.requested,active,n.priority,n.target,f==null?0:stock.getOrDefault(f.signature(),0),fluid,
                    f==null?0:active*f.ramMb(),online?n.availableRam:0,f==null?0:f.fluidMb(),active>0?n.rate:0,
                    n.enabled,online?n.status:"disconnected",active>0?n.scene():null));
            if(result.size()==64)break;
        }
        return List.copyOf(result);
    }

    public static boolean edit(CpuEntity cpu,UUID actor,UUID token,String action,String value){
        for(var n:connected(cpu,actor)){
            if(!n.token.equals(token))continue;
            try{
                switch(action){
                    case "name" -> {
                        if(value.length()>32 || value.chars().anyMatch(Character::isISOControl))return false;
                        n.name=value.strip();
                    }
                    case "family" -> {
                        if(!choices((ServerLevel)cpu.getLevel(),actor,cpu.ownerId()).containsKey(value))return false;
                        if(!value.equals(n.family)){n.family=value;n.progress=0;n.produced=0;n.rate=0;n.sampleStart=0;n.active=0;}
                    }
                    case "enabled" -> {
                        if(!Set.of("true","false").contains(value))return false;
                        n.enabled=Boolean.parseBoolean(value);
                    }
                    case "requested" -> n.requested=Math.clamp(Integer.parseInt(value),1,400);
                    case "priority" -> n.priority=Math.clamp(Integer.parseInt(value),1,9);
                    case "stock" -> n.target=Math.clamp(Integer.parseInt(value),0,1000000);
                    default -> {return false;}
                }
                n.token=UUID.randomUUID();
                n.setChanged();
                return true;
            }catch(NumberFormatException invalid){return false;}
        }
        return false;
    }

    static final class Housing extends Block implements EntityBlock {
        Housing(Properties properties){super(properties);}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new NativeBioNode(pos,state);}
    }
    static void install(IEventBus bus,BiConsumer<String,Function<BlockBehaviour.Properties,Block>> register){
        register.accept("bio_simulation_controller",p->controller=new Housing(p));
        register.accept("simulation_frame",p->frame=new Block(p));
        register.accept("simulation_floor",p->floor=new Block(p));
        register.accept("simulation_glass",p->glass=new TransparentBlock(p.noOcclusion()));
        register.accept("simulation_fluid_hatch",p->hatch=new Housing(p));
        NativeBioNode.install(bus);
        NeoForge.EVENT_BUS.addListener(BioNode::click);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.NeighborNotifyEvent e)->changed(e));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e)->changed(e));
    }

    protected BioNode(BlockEntityType<?> type,BlockPos pos,BlockState state){super(type,pos,state);}
    static boolean cell(net.minecraft.world.item.ItemStack stack){
        return !stack.isEmpty() && stack.is(MiningPlatform.item("mainframe:synaptic_cell").orElseThrow());
    }
    static final String SYNAPTIC="mainframe:synaptic_fluid";
    String medium=SYNAPTIC;
    record Tank(int amount,String medium) {}
    int cellRoom(){return tank() && (fluid==0 || SYNAPTIC.equals(medium))?(CAPACITY-fluid)/1000:0;}
    net.minecraft.world.level.material.Fluid liquid(){
        return net.minecraft.core.registries.BuiltInRegistries.FLUID.getOptional(MiningPlatform.id(medium))
                .orElse(net.minecraft.world.level.material.Fluids.EMPTY);
    }
    boolean accepts(net.minecraft.world.level.material.Fluid incoming){
        if(incoming==net.minecraft.world.level.material.Fluids.EMPTY || !tank())return false;
        if(fluid>0)return incoming==liquid();
        String id=net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(incoming).toString();
        return id.equals(SYNAPTIC) || BiologicalCatalogue.organisms().stream().anyMatch(o->o.definition().fluid().equals(id));
    }
    void fill(net.minecraft.world.level.material.Fluid incoming,int amount){
        medium=net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(incoming).toString();
        fluid+=amount;
    }
    boolean tank(){return !isRemoved() && getBlockState().is(hatch);}

    private static void click(PlayerInteractEvent.RightClickBlock event){
        if(!HardwareBlocks.mainHandClick(event) || !event.getItemStack().isEmpty() && !cell(event.getItemStack()))return;
        var level=event.getLevel();
        var pos=event.getPos();
        if(!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof BioNode node))return;
        HardwareBlocks.consumeClick(event);
        if(!(level instanceof ServerLevel world) || !(event.getEntity() instanceof ServerPlayer player))return;
        try(var interaction=AccessPolicy.interaction(player)){
            if(!AccessPolicy.allowed(world,pos,player.getUUID())){PlayerFeedback.accessDenied(player);return;}
            if(node.tank()){
                if(cell(event.getItemStack()) && node.cellRoom()>0){
                    if(!player.isCreative())event.getItemStack().shrink(1);
                    node.medium=SYNAPTIC;
                    node.fluid+=1000;
                    node.setChanged();
                }
                PlayerFeedback.actionBar(player,"mainframe.bio.tank",node.fluid,CAPACITY);
                return;
            }
            if(player.isShiftKeyDown()){
                node.enabled=!node.enabled;
                node.token=UUID.randomUUID();
                node.setChanged();
                PlayerFeedback.actionBar(player,node.enabled?"mainframe.bio.started":"mainframe.bio.stopped");
                return;
            }
            var report=node.inspect(world,player.getUUID());
            if(!report.formed()){
                var site=report.site();
                PlayerFeedback.actionBar(player,"mainframe.bio.fault."+report.fault().name().toLowerCase(Locale.ROOT),
                        site.x(),site.y(),site.z());
                return;
            }
            boolean online=node.host!=null && world.getGameTime()-node.lastVisit<=2;
            player.sendSystemMessage(Component.translatable("mainframe.bio.report",report.width(),report.depth(),report.height(),
                    online?node.active:0,Component.translatable("mainframe.bio.state."+(online?node.status:"disconnected"))));
        }
    }

    private static BlockPos block(Pos p){return new BlockPos(p.x(),p.y(),p.z());}
    SimulationShell.Result inspect(ServerLevel world,UUID actor){
        return inspect(world,actor,getBlockPos());
    }

    public static BioNode fromPort(CpuEntity port,UUID owner){
        if(!(port.getLevel() instanceof ServerLevel world) || port.isRemoved()
                || NetworkHardware.kind(port.getBlockState().getBlock())!=WiredNetwork.Node.MACHINE)return null;
        var pos=port.getBlockPos();
        long now=world.getGameTime();
        var cached=surveys.get(port);
        if(cached==null || !cached.owner().equals(owner) || now-cached.time()>=20){
            cached=new Survey(owner,now,inspect(world,owner,pos));
            surveys.put(port,cached);
        }
        var report=cached.result();
        if(!report.formed() || !pos.equals(block(report.port())))return null;
        var at=block(report.controller());
        if(!AccessPolicy.automationAllowed(world,at,owner)
                || !(LoadedWorld.blockEntity(world,at) instanceof BioNode node) || !node.controller())return null;
        node.shell=report;
        watching.add(node);
        return node;
    }

    private static SimulationShell.Result inspect(ServerLevel world,UUID actor,BlockPos pos){
        var chunks=new HashMap<Long,Boolean>();
        return SimulationShell.inspect(new Pos(pos.getX(),pos.getY(),pos.getZ()),p->{
            BlockPos at=block(p);
            long chunk=((long)(at.getX()>>4)<<32) | ((at.getZ()>>4)&0xffffffffL);
            if(!chunks.computeIfAbsent(chunk,key->world.hasChunkAt(at) && AccessPolicy.allowed(world,at,actor)))return Cell.UNAVAILABLE;
            var state=world.getBlockState(at);
            if(state.isAir())return Cell.AIR;
            if(NetworkHardware.kind(state.getBlock())==WiredNetwork.Node.MACHINE && !(state.getBlock() instanceof RecallPad) && !net.sprocketgames.mainframe.software.Dock.isDock(state))return Cell.PORT;
            if(state.is(frame))return Cell.FRAME;
            if(state.is(glass))return Cell.GLASS;
            if(state.is(floor))return Cell.FLOOR;
            if(state.is(controller))return Cell.CONTROLLER;
            return state.is(hatch)?Cell.HATCH:Cell.OTHER;
        });
    }

    public static void process(AdvancedNetwork network,long now){
        var cpu=network.cpu();
        if(cpu==null || cpu.formation()==null || !(cpu.getLevel() instanceof ServerLevel world))return;
        var actor=cpu.ownerId();
        if(actor==null)return;
        try(var automated=AccessPolicy.automation()){
            var queue=network.chambers(actor);
            if(queue.isEmpty() || !MiningService.allowed(cpu,actor))return;
            queue.removeIf(node->node.lastVisit==now);
            if(!queue.isEmpty()){
                Collections.rotate(queue,(int)(now%queue.size()));
                queue.sort(Comparator.comparingInt((BioNode n)->n.priority).reversed());
                for(var node:queue){
                    node.operator=actor;
                    var location=(ServerLevel)node.getLevel();
                    node.visit(network,location,actor,now);
                    node.publish(location,now);
                }
            }
        }
    }

    private void visit(AdvancedNetwork network,ServerLevel world,UUID actor,long now){
        var cpu=network.cpu();
        if(lastVisit+1!=now || sampleStart==0){sampleStart=now;produced=0;rate=0;}
        if(now-sampleStart>=200){
            rate=1200.0*produced/(now-sampleStart);
            produced=0;
            sampleStart=now;
        }
        availableRam=network.productionRam();
        if(!cpu.computerId().equals(host) || lastVisit+1!=now)heldBy=null;
        host=cpu.computerId();
        lastVisit=now;
        active=0;
        if(shell==null || !shell.formed()){status="invalid";return;}
        if(!enabled || heldBy!=null){status="stopped";return;}
        var port=block(shell.hatch());
        if(!world.hasChunkAt(port) || !AccessPolicy.automationAllowed(world,port,actor)
                || !(world.getBlockEntity(port) instanceof BioNode tank) || !tank.tank()){
            status="invalid";return;
        }
        BioSimulation.Family selected=null;
        int members=0;
        var known=BiologicalCatalogue.discoveries(world,actor);
        for(var species:BiologicalCatalogue.members(family)){
            var candidate=species.definition().family();
            if(!family.isEmpty() && !family.equals(candidate.id()))continue;
            if(!known.test(species))continue;
            if(family.isEmpty()){family=candidate.id();setChanged();}
            if(tank.fluid>0 && !tank.medium.equals(species.definition().fluid())){status="wrong_fluid";return;}
            selected=candidate;
            members++;
        }
        if(selected==null){status="discovery";return;}
        var disks=cpu.mounts.mounted(actor).stream().filter(DriveEntity::biological).toList();
        int capacity=selected.capacity(shell.width(),shell.depth(),shell.height());
        var chamber=new BioSimulation.Chamber(selected,tank.fluid,Math.min(progress,selected.work()*100L-1));
        var job=new WorkloadScheduler.Job(WorkloadScheduler.Service.SIMULATION,getBlockPos());
        var ram=new WorkloadScheduler.MemoryBudget(network.productionRam());
        var result=chamber.run(capacity,requested,members,target,ram,disks.stream().map(DriveEntity::signatures).toList(),
                demand->network.productionWork(job,demand));
        status=result.limit().name().toLowerCase(Locale.ROOT);
        active=result.active();
        network.reserveProduction(job,active*selected.ramMb());
        if(result.paid()>0){
            progress=chamber.progress();
            setChanged();
            if(result.completed()>0){
                produced+=result.completed();
                generation+=result.completed();
                tank.fluid=chamber.fluid();
                tank.setChanged();
                disks.forEach(DriveEntity::signaturesChanged);
            }
        }
    }
}
