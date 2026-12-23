package net.sprocketgames.mainframe.hardware.power;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.hardware.HardwarePanels;
import net.sprocketgames.mainframe.hardware.power.ThermalStationBlock.Kind;
import net.sprocketgames.mainframe.hardware.wiring.PowerSockets;
import net.sprocketgames.mainframe.runtime.*;

/** Only controllers run work. Assemblies and their thermal interfaces are rebuilt on topology changes. */
final class ThermalStations {
    private static final Direction[] FACES=Direction.values();
    private static final Map<ServerLevel,ThermalStations> LEVELS=new IdentityHashMap<>();
    private final Map<BlockPos,ThermalStationNode> controllers=new TreeMap<>();
    private final Map<BlockPos,ThermalStationNode> outputs=new HashMap<>();
    private final Set<BlockPos> chamberBlocks=new HashSet<>(), arrayBlocks=new HashSet<>();
    // Only accepted formations enter this index. The watched sets also contain
    // rejected candidates, neighbours and non-members used for heat exchange.
    private final Map<BlockPos,ThermalStationNode> members=new HashMap<>();
    private final Map<BlockPos,Set<BlockPos>> mounts=new HashMap<>();
    private final Set<Long> watchedChunks=new HashSet<>();
    private long chambersBuilt=Long.MIN_VALUE, arraysBuilt=Long.MIN_VALUE;
    private ThermalConductors assemblyBanks;
    private final HardwarePanels boilers=new HardwarePanels(), arrays=new HardwarePanels();

    record Contact(CoolingPlumbing.Segment segment,double nominal){
        CoolingPlumbing.Link link(){return segment.link();}
        double flow(){return link().group.valid?link().flow*segment.fraction():0;}
        double temperature(){return link().loop.temperature(segment.index());}
        double conductance(ThermalConductors banks,double film){return banks.converterContact(segment,nominal,film);}
        void carryHeat(double heat){
            var link=link();
            link.loop.applyContactHeat(segment.index(),heat);
            link.returnTemperature=link.loop.returnTemperature();
        }
    }
    // Cells have no block entity. Index them once when the assembled array is rebuilt.
    private final Map<BlockPos,Cell> instruments=new HashMap<>();
    static Cell cell(ServerLevel world,BlockPos pos){
        var network=LEVELS.get(world);
        return network==null?null:network.instruments.get(pos);
    }
    static final class Cell {
        final BlockPos pos;
        final ThermalStationNode controller;
        final Contact first,second;
        double hot=Double.NaN,cold=Double.NaN;
        ThermalPlant.Conversion conversion=ThermalPlant.Conversion.IDLE;
        Cell(BlockPos pos,ThermalStationNode controller,Contact first,Contact second){
            this.pos=pos;this.controller=controller;this.first=first;this.second=second;
        }
        Contact first(){return first;}
        Contact second(){return second;}
    }
    record Assembly(long revision,List<BlockPos> claims,List<Cell> cells,List<ThermalStationNode> outputs,
                    ThermalStationNode fuel,ThermalStationNode inlet,ThermalStationNode outlet,ThermalStationNode feed,BlockPos pipe){
        boolean allowed(ServerLevel world,UUID owner){
            return owner!=null && ThermalConductors.claimsAllowed(world,claims,owner);
        }
    }
    static void install(){
        NeoForge.EVENT_BUS.addListener(ThermalStations::unloadChunk);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload e)->{
            if(e.getLevel() instanceof ServerLevel world)LEVELS.remove(world);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->LEVELS.clear());
        NeoForge.EVENT_BUS.addListener(ThermalStations::configure);
    }
    private static void configure(PlayerInteractEvent.RightClickBlock event){
        if(!(event.getLevel() instanceof ServerLevel world) || !(event.getEntity() instanceof ServerPlayer player)
                || !player.isShiftKeyDown() || !HardwareBlocks.mainHandClick(event) || !HardwareBlocks.bothHandsEmpty(player))return;
        try(var interaction=AccessPolicy.interaction(player)){
            if(!(LoadedWorld.blockEntity(world,event.getPos()) instanceof ThermalStationNode node)
                    || !node.permitted(player.getUUID()) || node.kind()!=Kind.ARRAY && node.kind()!=Kind.CHAMBER)return;
            node.enabled=!node.enabled;node.setChanged();
            net.sprocketgames.mainframe.hardware.CpuInspection.openEquipment(player,world,event.getPos());
            HardwareBlocks.consumeClick(event);
        }
    }
    private static void unloadChunk(ChunkEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel world && world.getServer().isSameThread()){
            var network=LEVELS.get(world);
            var pos=event.getChunk().getPos();
            if(network!=null && network.watchedChunks.contains(ReservoirNetwork.chunkKey(pos.getMinBlockX()>>4,pos.getMinBlockZ()>>4)))
                ReservoirNetwork.topologyChanged(world);
        }
    }
    static void add(ServerLevel world,ThermalStationNode node){
        var network=LEVELS.computeIfAbsent(world,key->new ThermalStations());
        if(node.kind()==Kind.CHAMBER || node.kind()==Kind.ARRAY)network.controllers.put(node.getBlockPos(),node);
        if(node.kind()==Kind.OUTPUT)network.outputs.put(node.getBlockPos(),node);
        ReservoirNetwork.topologyChanged(world);
    }
    static void remove(ServerLevel world,ThermalStationNode node){
        var network=LEVELS.get(world);
        if(network==null)return;
        network.controllers.remove(node.getBlockPos(),node);
        network.outputs.remove(node.getBlockPos(),node);
        ReservoirNetwork.topologyChanged(world);
    }
    static boolean current(ServerLevel world,Assembly assembly){
        return assembly.revision==ReservoirNetwork.epoch(world);
    }
    static ThermalStationNode member(ServerLevel world,BlockPos pos){
        var network=LEVELS.get(world);
        var node=network==null?null:network.members.get(pos);
        return node!=null && node.assembly!=null && current(world,node.assembly)
                && LoadedWorld.blockEntity(world,node.getBlockPos())==node?node:null;
    }
    static void mount(ServerLevel world,BlockPos device,BlockPos target,boolean attached){
        var network=attached?LEVELS.computeIfAbsent(world,key->new ThermalStations()):LEVELS.get(world);
        if(network==null)return;
        var node=network.members.get(target);
        if(attached){
            network.mounts.computeIfAbsent(target,key->new HashSet<>()).add(device);
            if(node!=null)node.actuators.add(device);
        }else{
            var devices=network.mounts.get(target);
            if(devices!=null && devices.remove(device) && devices.isEmpty())network.mounts.remove(target);
            if(node!=null)node.actuators.remove(device);
        }
    }
    static boolean pausedBySignal(ServerLevel world,ThermalStationNode node){
        if(world.hasNeighborSignal(node.getBlockPos()))return true;
        for(var pos:node.actuators){
            // Read the live lease, never the cosmetic indicator or a latched signal.
            if(LoadedWorld.blockEntity(world,pos) instanceof ControlEndpoint endpoint
                    && endpoint.inspectionSignal()>0 && endpoint.inspectionVisible(node.owner))return true;
        }
        return false;
    }
    private void indexMembers(){
        members.clear();
        for(var node:controllers.values()){
            node.actuators.clear();
            var formed=node.assembly;
            if(formed==null)continue;
            if(node.kind()==Kind.CHAMBER){
                for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
                    var pos=formed.pipe.offset(x,y,z);
                    // Never choose one of two controllers sharing a casing by iteration order.
                    members.put(pos,members.containsKey(pos)?null:node);
                }
            }else{
                members.put(node.getBlockPos(),node);
                for(var cell:formed.cells)members.put(cell.pos,node);
                for(var output:formed.outputs)members.put(output.getBlockPos(),node);
            }
        }
        members.forEach((pos,node)->{
            var devices=mounts.get(pos);
            if(node!=null && devices!=null)node.actuators.addAll(devices);
        });
    }
    static boolean watches(ServerLevel world,BlockPos pos){
        var network=LEVELS.get(world);
        return network!=null && (network.chamberBlocks.contains(pos) || network.arrayBlocks.contains(pos));
    }
    static void addRoutes(ServerLevel world,CoolingPlumbing plumbing,long revision){
        var network=LEVELS.get(world);
        if(network==null)return;
        if(network.chambersBuilt!=revision){
            network.chambersBuilt=revision;
            network.chamberBlocks.clear();
            network.watchedChunks.clear();
            var used=new HashMap<ThermalStationNode,Integer>();
            for(var node:network.controllers.values()){
                if(node.kind()!=Kind.CHAMBER)continue;
                node.route=null;
                node.assembly=node.permitted(node.owner)?network.chamber(world,node):null;
                if(node.assembly!=null){
                    var chamber=node.assembly;
                    for(var port:List.of(chamber.fuel,chamber.inlet,chamber.outlet))used.merge(port,1,Integer::sum);
                    if(chamber.feed!=null)used.merge(chamber.feed,1,Integer::sum);
                }
            }
            for(var node:network.controllers.values()){
                var chamber=node.assembly;
                if(node.kind()!=Kind.CHAMBER || chamber==null)continue;
                if(used.get(chamber.fuel)>1 || used.get(chamber.inlet)>1 || used.get(chamber.outlet)>1
                        || chamber.feed!=null && used.get(chamber.feed)>1)node.assembly=null;
                else if(chamber.feed!=null)chamber.feed.controller=node;
            }
            var masks=new HashMap<BlockPos,Integer>();
            for(var node:network.controllers.values())if(node.kind()==Kind.CHAMBER && node.assembly!=null)
                boilerPanels(node.assembly.pipe,masks);
            network.indexMembers();
            network.boilers.thermal(world,masks);
        }
        for(var node:network.controllers.values()){
            if(node.kind()==Kind.CHAMBER && node.assembly!=null)plumbing.addChamber(node);
        }
    }
    static void boilerPanels(BlockPos centre,Map<BlockPos,Integer> masks){
        for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
            if(x==0 && y==0 && z==0)continue;
            int mask=0;
            for(var face:FACES){
                if(Math.abs(x+face.getStepX())<=1 && Math.abs(y+face.getStepY())<=1 && Math.abs(z+face.getStepZ())<=1)
                    mask|=1<<face.ordinal();
            }
            masks.merge(centre.offset(x,y,z),mask,(first,second)->first|second);
        }
    }

    static int arrayMask(BlockPos pos,java.util.function.Function<BlockPos,BlockState> states){
        int mask=0;
        var state=states.apply(pos);
        for(var face:FACES){
            if(!joins(state,face))continue;
            var neighbour=states.apply(pos.relative(face));
            if(neighbour!=null && joins(neighbour,face.getOpposite()))mask|=1<<face.ordinal();
        }
        return mask;
    }

    static void preparePasses(ServerLevel world,double ambient){
        var network=LEVELS.get(world);
        var banks=ReservoirNetwork.conductors(world);
        banks.resetConverters();
        if(network==null)return;
        long revision=ReservoirNetwork.epoch(world);
        if(network.arraysBuilt!=revision || network.assemblyBanks!=banks)network.rebuildArrays(world,revision,banks);
        for(var node:network.controllers.values()){
            if(node.kind()==Kind.ARRAY){
                var assembly=node.assembly;
                if(assembly!=null && assembly.allowed(world,node.owner) && node.enabled && !pausedBySignal(world,node)){
                    for(var cell:assembly.cells){
                        if(cell.first==null || cell.second==null || cell.first.link().group==cell.second.link().group)continue;
                        banks.addConverter(cell.first.segment);
                        banks.addConverter(cell.second.segment);
                    }
                }
                continue;
            }
            node.sampleRevision=revision;
            node.fired=0;
            node.regulated=false;
            node.feedProduced=0;
            node.heat=0;
            node.circulation=0;
            node.feedPower=0;
            node.fluidTemperature=node.coldTemperature=Double.NaN;
            if(node.chamberTemperature!=ambient){
                node.chamberTemperature+=(ambient-node.chamberTemperature)*ThermalBalance.DEFAULT.natural();
                node.setChanged();
            }
            var assembly=node.assembly;
            node.status=assembly==null || !current(world,assembly) || !assembly.allowed(world,node.owner)?"incomplete":
                    !node.enabled?"disabled":pausedBySignal(world,node)?"signal":
                    node.route!=null && node.route.group.tank.fluid().steam() && !node.route.group.industrial?"unsafe_loop":
                    node.route!=null && (node.route.group.tank.volume()==0
                            || node.route.group.tank.volume()<node.route.group.reserve())?"no_fluid":"no_flow";
        }
    }
    static void tick(ServerLevel world,double film){
        var network=LEVELS.get(world);
        if(network==null || network.controllers.isEmpty())return;
        for(var node:List.copyOf(network.controllers.values()))network.run(world,node,film);
    }
    private void rebuildArrays(ServerLevel world,long revision,ThermalConductors conductors){
        arraysBuilt=revision;
        assemblyBanks=conductors;
        arrayBlocks.clear();
        instruments.clear();
        var masks=new HashMap<BlockPos,Integer>();
        outputs.values().forEach(node->node.controller=null);
        for(var node:controllers.values()){
            if(node.kind()!=Kind.ARRAY)continue;
            node.duplicateOutput=false;
            node.assembly=node.permitted(node.owner)?array(world,node,conductors):null;
            if(node.assembly!=null){
                var origin=node.getBlockPos();
                masks.put(origin,arrayMask(origin,world::getBlockState));
                for(var cell:node.assembly.cells)masks.put(cell.pos,arrayMask(cell.pos,world::getBlockState));
                for(var output:node.assembly.outputs){
                    output.controller=node;
                    var pos=output.getBlockPos();
                    masks.put(pos,arrayMask(pos,world::getBlockState));
                }
                for(var cell:node.assembly.cells)instruments.put(cell.pos,cell);
            }
        }
        indexMembers();
        arrays.thermal(world,masks);
    }
    private BlockState read(ServerLevel world,BlockPos pos,Set<BlockPos> watched){
        watched.add(pos);
        watchedChunks.add(ReservoirNetwork.chunkKey(pos.getX()>>4,pos.getZ()>>4));
        return ReservoirNetwork.loaded(world,pos)?world.getBlockState(pos):null;
    }
    private static void claim(Map<Long,BlockPos> claims,BlockPos pos){
        claims.putIfAbsent(ReservoirNetwork.chunkKey(pos.getX()>>4,pos.getZ()>>4),pos);
    }
    private Assembly chamber(ServerLevel world,ThermalStationNode node){
        var middle=node.getBlockPos().relative(node.front().getOpposite());
        var claims=new HashMap<Long,BlockPos>();
        ThermalStationNode fuel=null,inlet=null,outlet=null,feed=null;
        for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
            var pos=middle.offset(x,y,z);
            var state=read(world,pos,chamberBlocks);
            if(state==null || !AccessPolicy.automationAllowed(world,pos,node.owner))return null;
            claim(claims,pos);
            if(pos.equals(middle)){
                if(HardwareBlocks.part(state)!=Part.COOLANT_PIPE)return null;
            }else if(!pos.equals(node.getBlockPos()) && !state.is(PowerRegistration.COMBUSTION_CASING.get())){
                if(!state.hasProperty(BlockStateProperties.FACING))return null;
                var face=state.getValue(BlockStateProperties.FACING);
                if(x*face.getStepX()+y*face.getStepY()+z*face.getStepZ()!=1)return null;
                if(!(LoadedWorld.blockEntity(world,pos) instanceof ThermalStationNode port) || !port.permitted(node.owner))
                    return null;
                if(port.kind()==Kind.FUEL && fuel==null)fuel=port;
                else if(port.kind()==Kind.WATER_FEED && feed==null && pos.relative(face.getOpposite()).equals(middle))feed=port;
                else if(port.kind()==Kind.FLUID_INPUT && inlet==null && pos.relative(face.getOpposite()).equals(middle))inlet=port;
                else if(port.kind()==Kind.FLUID_OUTPUT && outlet==null && pos.relative(face.getOpposite()).equals(middle))outlet=port;
                else return null;
            }
        }
        return fuel!=null && inlet!=null && outlet!=null
                ?new Assembly(chambersBuilt,List.copyOf(claims.values()),List.of(),List.of(),fuel,inlet,outlet,feed,middle):null;
    }
    private Assembly array(ServerLevel world,ThermalStationNode node,ThermalConductors conductors){
        var queue=new ArrayDeque<BlockPos>();
        var seen=new HashSet<BlockPos>();
        var cells=new ArrayList<Cell>();
        ThermalStationNode port=null;
        var claims=new HashMap<Long,BlockPos>();
        queue.add(node.getBlockPos());seen.add(node.getBlockPos());
        while(!queue.isEmpty()){
            var pos=queue.remove();
            var state=read(world,pos,arrayBlocks);
            if(state==null || !AccessPolicy.automationAllowed(world,pos,node.owner))return null;
            claim(claims,pos);
            var kind=((ThermalStationBlock)state.getBlock()).kind;
            if(kind==Kind.ARRAY && !pos.equals(node.getBlockPos()))return null;
            if(kind==Kind.OUTPUT){
                var output=outputs.get(pos);
                if(output==null || !output.permitted(node.owner))return null;
                if(port!=null){node.duplicateOutput=true;return null;}
                port=output;
            }
            if(kind==Kind.CELL){
                var face=state.getValue(BlockStateProperties.FACING);
                cells.add(new Cell(pos,node,contact(world,conductors,pos.relative(face),node.owner),
                        contact(world,conductors,pos.relative(face.getOpposite()),node.owner)));
            }
            for(var face:FACES){
                if(!joins(state,face))continue;
                var next=pos.relative(face);
                var adjacent=read(world,next,arrayBlocks);
                if(adjacent==null)return null;
                if(joins(adjacent,face.getOpposite()) && seen.add(next)){
                    if(seen.size()>ThermalPlant.MAX_PARTS)return null;
                    queue.add(next);
                }
            }
        }
        return cells.isEmpty() || port==null?null:new Assembly(arraysBuilt,List.copyOf(claims.values()),List.copyOf(cells),List.of(port),null,null,null,null,null);
    }
    // Check the proposed graph too, since a cell can bridge two existing outputs.
    static boolean allowsPlacement(BlockPos start,BlockState placed,java.util.function.Function<BlockPos,BlockState> states){
        var queue=new ArrayDeque<BlockPos>();
        var seen=new HashSet<BlockPos>();
        queue.add(start);
        seen.add(start);
        boolean output=false;
        while(!queue.isEmpty()){
            var pos=queue.remove();
            var state=pos.equals(start)?placed:states.apply(pos);
            if(((ThermalStationBlock)state.getBlock()).kind==Kind.OUTPUT){
                if(output)return false;
                output=true;
            }
            for(var face:FACES){
                if(!joins(state,face))continue;
                var next=pos.relative(face);
                if(seen.contains(next))continue;
                var neighbour=states.apply(next);
                if(neighbour==null || !joins(neighbour,face.getOpposite()))continue;
                if(seen.size()>=ThermalPlant.MAX_PARTS)return false;
                seen.add(next);
                queue.add(next);
            }
        }
        return true;
    }

    private static boolean joins(BlockState state,Direction face){
        if(!(state.getBlock() instanceof ThermalStationBlock block))return false;
        return switch(block.kind){
            case ARRAY -> true;
            case CELL -> state.getValue(BlockStateProperties.FACING).getAxis()!=face.getAxis();
            case OUTPUT -> state.getValue(BlockStateProperties.FACING).getOpposite()!=face;
            default -> false;
        };
    }
    private Contact contact(ServerLevel world,ThermalConductors conductors,BlockPos start,UUID owner){
        read(world,start,arrayBlocks);
        var bank=conductors.bank(start);
        if(bank==null || !bank.allowed(world,owner))return null;
        Contact chosen=null;
        int distance=Integer.MAX_VALUE;
        for(var pipe:bank.pipes()){
            var next=contact(world,pipe,owner,ThermalPlant.CELL_CONTACT);
            if(next==null)continue;
            if(chosen!=null && chosen.link().group!=next.link().group)return null;
            int steps=pipe.distManhattan(start);
            if(steps<distance || steps==distance && next.segment.fraction()>chosen.segment.fraction()){
                chosen=next;distance=steps;
            }
        }
        return chosen;
    }
    private static Contact contact(ServerLevel world,BlockPos pipe,UUID owner,double conductance){
        var segment=ReservoirNetwork.contact(world,pipe);
        if(segment==null || !AccessPolicy.teammate(owner,segment.link().group.members.getFirst().owner))return null;
        return segment.fraction()>0?new Contact(segment,conductance):null;
    }
    // Fixed 0-360 C dial. Send only a changed mark, including during cooldown.
    static int gauge(double temperature){return Math.clamp(Math.round(temperature/30),0,12);}
    private void run(ServerLevel world,ThermalStationNode node,double film){
        if(node.isRemoved())return;
        if(node.kind()==Kind.CHAMBER){
            var state=node.getBlockState();
            boolean lit=node.fired>0;
            int needle=gauge(node.chamberTemperature);
            if(state.getValue(BlockStateProperties.LIT)!=lit || state.getValue(ThermalStationBlock.GAUGE)!=needle)
                world.setBlock(node.getBlockPos(),state.setValue(BlockStateProperties.LIT,lit)
                        .setValue(ThermalStationBlock.GAUGE,needle),2);
            return;
        }
        node.advanceDelivery(world.getGameTime());
        node.sampleRevision=ReservoirNetwork.epoch(world);
        node.hotMedium=node.coldMedium=node.measuredCells=0;
        node.extracted=node.rejected=0;
        node.outputLimited=node.storageLimited=node.commissioning=false;
        node.generated=0;node.activeCells=0;node.availableConversion=0;node.heat=0;
        node.fluidTemperature=node.coldTemperature=Double.NaN;
        var assembly=node.assembly;
        if(assembly==null || !current(world,assembly) || !assembly.allowed(world,node.owner))node.status="incomplete";
        else {
            node.status=!node.enabled?"disabled":pausedBySignal(world,node)?"signal":"";
            convert(world,node,assembly,node.status.isEmpty(),film);
        }
        var state=node.getBlockState();
        boolean lit=node.generated>0;
        if(state.getValue(BlockStateProperties.LIT)!=lit)world.setBlock(node.getBlockPos(),state.setValue(BlockStateProperties.LIT,lit),2);
    }
    private static double residualHeat(ThermalStationNode node,double inlet,double mass,CoolantReservoir.Fluid fluid,double deficit){
        if(!fluid.steam() || node.chamberTemperature<=inlet)return 0;
        // The existing chamber contact still conducts stored heat with zero fuel budget.
        var transfer=ThermalPlant.burn(ThermalPlant.Fuel.SALTS,node.chamberTemperature,inlet,mass,fluid,0,deficit);
        node.chamberTemperature=transfer.temperature();
        node.heat=transfer.delivered();
        node.coldTemperature=inlet+Math.max(0,node.heat-deficit)/mass;
        return node.heat;
    }
    static double heatFlow(ThermalStationNode node,double inlet,double mass,CoolantReservoir.Fluid fluid,double deficit){
        node.circulation=mass/fluid.specificHeat();
        node.fluidTemperature=node.coldTemperature=inlet;
        if(node.circulation<ThermalPlant.MIN_CHAMBER_FLOW)return 0;
        if(!node.status.equals("no_flow"))return residualHeat(node,inlet,mass,fluid,deficit);
        var fuelInput=node.assembly.fuel;
        // Another chamber or a tank refill can switch the medium mid-burn.
        // Keep unused solid fuel until this chamber runs on Water again.
        if(fluid.steam() && node.remaining>0 && node.burning!=ThermalPlant.Fuel.SALTS){
            node.heldTicks=node.remaining;
            node.heldFuel=node.burning;
            node.remaining=0;
            node.burning=null;
            node.setChanged();
        }else if(!fluid.steam() && node.remaining==0 && node.heldTicks>0){
            node.remaining=node.heldTicks;
            node.burning=node.heldFuel;
            node.heldTicks=0;
            node.heldFuel=null;
            node.setChanged();
        }
        var fuel=node.remaining>0?node.burning:ThermalStationNode.fuel(fuelInput.inventory.getItem(0));
        if(fuel==null || !fuelInput.permitted(node.owner)){node.status="no_fuel";return residualHeat(node,inlet,mass,fluid,deficit);}
        double budget=node.remaining>0?node.remaining*fuel.heat:fuel.heat;
        var group=node.route.group;
        if(fluid.steam() && fuel!=ThermalPlant.Fuel.SALTS){node.status="needs_salts";return residualHeat(node,inlet,mass,fluid,deficit);}
        boolean vaporise=!fluid.steam() && fuel==ThermalPlant.Fuel.SALTS;
        if(vaporise && !group.industrial){node.status="unsafe_loop";return 0;}
        // Previously overheated Water must cool before it can begin commissioning.
        vaporise&=inlet<=fluid.limit() && group.tank.temperature()<=fluid.limit();
        double phaseRoom=vaporise?Math.max(0,group.tank.requiredHeat()-group.tank.totalHeat()):0;
        int feed=fluid.steam() && node.feedWater>0 && node.assembly.feed!=null && node.assembly.feed.permitted(node.owner)
                ?Math.min(node.feedWater,group.steamRoom()):0;
        double cost=group.tank.feedCost();
        double feedRoom=feed>0?Math.max(0,feed*cost-node.feedHeat):0;
        var burn=ThermalPlant.burn(fuel,node.chamberTemperature,inlet,mass,fluid,budget,phaseRoom+feedRoom+deficit);
        if(burn.delivered()==0 && burn.temperature()==node.chamberTemperature){node.status="hot";return 0;}
        node.fired=burn.fired();
        node.regulated=burn.fired()<Math.min(fuel.heat,budget);
        if(burn.fired()>0){
            if(node.remaining==0){fuelInput.inventory.removeItem(0,1);node.burning=fuel;node.remaining=fuel.ticks;}
            node.remaining=Math.max(0,node.remaining-burn.fired()/fuel.heat);
            if(node.remaining<1e-9)node.remaining=0;
        }
        node.chamberTemperature=burn.temperature();
        node.heat=burn.delivered();
        double sensible=node.heat;
        if(feed>0){
            // Split one transfer equally while both loads can use it. Reassign any unused share.
            double reheatRoom=deficit+Math.max(0,ThermalPlant.SALTS_STEAM_LIMIT-inlet)*mass;
            node.feedPower=Math.min(feedRoom,Math.max(node.heat*.5,node.heat-reheatRoom));
            sensible-=node.feedPower;
            node.feedHeat+=node.feedPower;
            int complete=Math.min(feed,(int)(node.feedHeat/cost));
            node.feedProduced=complete;
            group.produced+=complete;
            node.feedWater-=complete;
            node.feedHeat-=complete*cost;
        }
        if(vaporise && node.heat>0){
            group.commissioning=true;
            group.boiler=node;
            sensible=Math.min(node.heat,fluid.headroom(inlet,mass));
            group.tank.deposit(node.heat-sensible);
        }
        node.coldTemperature=inlet+Math.max(0,sensible-deficit)/mass;
        node.status=vaporise?"vaporising":node.heat>0?"burning":"heating";
        node.setChanged();
        return sensible;
    }
    private void convert(ServerLevel world,ThermalStationNode node,Assembly assembly,boolean enabled,double film){
        var banks=ReservoirNetwork.conductors(world);
        int room=Math.min(ThermalPlant.BUFFER-node.stored,ThermalPlant.OUTPUT_RATE);
        int initialRoom=room;
        double hotSum=0,coldSum=0;
        int connected=0;
        boolean commissioning=false;
        for(var cell:assembly.cells){
            cell.hot=cell.cold=Double.NaN;
            cell.conversion=ThermalPlant.Conversion.IDLE;
            var first=cell.first;var second=cell.second;
            if(first==null || second==null || first.flow()<=0 || second.flow()<=0 || first.link().group==second.link().group)continue;
            var hot=first.temperature()>=second.temperature()?first:second;
            var cold=hot==first?second:first;
            var hotGroup=hot.link().group;var coldGroup=cold.link().group;

            double hotTemp=hot.temperature(),coldTemp=cold.temperature();
            // Only the instrument samples use the observable temperatures. Conversion uses the physical contacts below.
            cell.hot=ThermalMeasurements.observable(hotGroup,hotTemp);
            cell.cold=ThermalMeasurements.observable(coldGroup,coldTemp);
            hotSum+=cell.hot;coldSum+=cell.cold;
            node.measuredCells++;
            node.hotMedium|=hotGroup.tank.fluid().steam()?2:1;
            node.coldMedium|=coldGroup.tank.fluid().steam()?2:1;
            if(!enabled)continue;
            if(hotGroup.commissioning || coldGroup.commissioning){commissioning=true;continue;}
            connected++;
            double capacity=cold.link().loop.receivingCapacity(cold.segment.index(),coldGroup.tank.fluid());
            double supply=hot.link().loop.availableHeat(hot.segment.index(),hotGroup.tank.fluid());
            double hotContact=hot.conductance(banks,film),coldContact=cold.conductance(banks,film);
            var result=ThermalPlant.potential(hotGroup.tank,coldGroup.tank,hot.flow(),cold.flow(),
                    hotContact,coldContact,Integer.MAX_VALUE,hotTemp,coldTemp,capacity,supply);
            node.availableConversion+=result.electricity();
            // The unrestricted conversion is already exact unless electrical staging limits this cell.
            if(result.electricity()>room)
                result=ThermalPlant.potential(hotGroup.tank,coldGroup.tank,hot.flow(),cold.flow(),
                        hotContact,coldContact,room,hotTemp,coldTemp,capacity,supply);
            result.apply(hotGroup.tank,coldGroup.tank);
            cell.conversion=result;
            if(result.electricity()==0)continue;
            node.extracted+=result.drawn();
            node.rejected+=result.rejected();
            room-=result.electricity();node.generated+=result.electricity();node.stored+=result.electricity();node.activeCells++;
            hot.carryHeat(-result.drawn());cold.carryHeat(result.rejected());
            hotGroup.absorbed-=result.drawn();coldGroup.absorbed+=result.rejected();
            hotGroup.dirty();coldGroup.dirty();node.setChanged();
        }
        if(node.measuredCells>0){
            node.fluidTemperature=hotSum/node.measuredCells;
            node.coldTemperature=coldSum/node.measuredCells;
        }
        node.commissioning=commissioning;
        if(!enabled)return;
        boolean full=node.stored>=ThermalPlant.BUFFER;
        if(node.availableConversion>node.generated){
            node.outputLimited=initialRoom==ThermalPlant.OUTPUT_RATE;
            node.storageLimited=full;
        }
        for(var output:assembly.outputs){
            var pos=output.getBlockPos();var side=output.socket();
            PowerSockets.deliver(world,pos,side,(target,face)->output.push(world,target,face,true));
            var target=pos.relative(side);
            if(LoadedWorld.loaded(world,target) && AccessPolicy.automationAllowed(world,target,node.owner))output.push(world,target,side.getOpposite(),false);
        }
        node.status=node.generated>0?"generating":full?"full":commissioning?"commissioning":connected==0?"two_loops":"difference";
    }
}
