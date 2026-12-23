package net.sprocketgames.mainframe.hardware;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.sprocketgames.mainframe.hardware.wiring.CableFittings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.IEventBus;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.HardwareSurvey.Cell;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.HardwareSurvey.Status;

public final class HardwareBlocks {
    private static final Map<Block, Part> PARTS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static volatile Block controlBlock;
    static volatile Block advancedBlock;
    public static boolean advanced(Block block){return block!=null && block==advancedBlock;}
    private static volatile Block terminalBlock;
    private static volatile Block networkController;
    static volatile Block driveBlock,platterBlock;
    static Block quantumAntenna;

    private static Block array;
    static class CommunicationsBlock extends CpuControlBlock implements MachineMenu {
        @Override public void openMachineMenu(BlockState state,ServerLevel level,BlockPos pos,ServerPlayer player){
            net.sprocketgames.mainframe.terminal.PairingMenu.open(level,pos,player);
        }
        CommunicationsBlock(Properties properties){super(properties);}
    }

    public static Class<? extends Block> communicationsBlockClass(){return CommunicationsBlock.class;}
    public static Class<? extends Block> driveBlockClass(){return DriveBlock.class;}
    private static final class Conductor extends ConnectedPart {
        private static final net.minecraft.world.level.block.state.properties.BooleanProperty[] LINKS=
                java.util.Arrays.stream(Direction.values()).map(face->net.minecraft.world.level.block.state.properties.BooleanProperty.create(face.getSerializedName()))
                        .toArray(net.minecraft.world.level.block.state.properties.BooleanProperty[]::new);
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block,BlockState> builder){
            builder.add(LINKS);
        }
        @Override protected BlockState connect(BlockState state,Direction face,BlockState neighbour,net.minecraft.world.level.BlockGetter level,BlockPos adjacent){
            return state.setValue(LINKS[face.ordinal()],neighbour.is(this));
        }
        Conductor(Properties properties){
            super(properties);
            var state=defaultBlockState();
            for(var link:LINKS)state=state.setValue(link,false);
            registerDefaultState(state);
        }
    }
    public static Class<? extends Block> conductorClass(){return Conductor.class;}
    public static Class<? extends Block> coolantPortClass(){return CpuParts.Port.class;}
    public static Class<? extends net.minecraft.world.level.block.Block> coolantPipeClass(){return CpuParts.Pipe.class;}
    public static BlockState pipeWater(net.minecraft.world.level.BlockGetter world,net.minecraft.core.BlockPos pos,BlockState state,int mode,int inward,int outward){
        return state.getBlock() instanceof CpuParts.Pipe ? CpuParts.Pipe.water(world,pos,state,mode,inward,outward) : state;
    }
    private HardwareBlocks() {}

    public static void register(IEventBus bus, BiConsumer<String, Function<BlockBehaviour.Properties, Block>> registrar) {
        CpuPlatform.install(bus);
        Motherboard.install(bus);
        CpuInspection.install(bus);
        CpuLifecycle.install();
        MiningCatalogue.install();
        BioNode.install(bus,registrar);
        NetworkHardware.register(registrar);
        HardwareMenu.install(bus);
        net.sprocketgames.mainframe.hardware.charge.ChargingStation.register(bus,registrar);
        registrar.accept("advanced_computer", properties -> advancedBlock=CpuPlatform.advancedHousing(properties));
        net.sprocketgames.mainframe.hardware.wiring.PowerDistributor.register(bus,registrar);
        net.sprocketgames.mainframe.manufacturing.MachineAttachment.register(registrar);
        for(var id:java.util.List.of("compact_network_switch","network_switch","advanced_network_switch","freestanding_network_switch"))
            registrar.accept(id,properties -> new net.sprocketgames.mainframe.hardware.wiring.NetworkSwitchBlock(properties,id));
        registrar.accept("terminal", properties -> terminalBlock = identify(CpuPlatform.socketHousing(properties), Part.DESK_TERMINAL));
        for (Part part : Part.values()) {
            if (switch (part) {
                case OTHER, INACCESSIBLE, DESK_TERMINAL, ADVANCED_POWER_CONTROLLER, POWER_CONTROLLER, POWER_INPUT, ADVANCED_POWER_INPUT, BACKUP_BATTERY, ADVANCED_BACKUP_BATTERY, COOLING_FIN,
                        GRAPHICS_CONTROLLER, GRAPHICS_CAPACITY -> true;
                default -> false;
            }) continue;
            registrar.accept(part.name().toLowerCase(Locale.ROOT), properties -> {
                Block block = switch (part) {
                    case CIRCUIT_TRACE, CONTACT_BRIDGE -> CpuPlatform.trace(properties.noOcclusion(),part == Part.CONTACT_BRIDGE);
                    case MOTHERBOARD_TILE -> Motherboard.tile(properties);
                    case ANTENNA_ELEMENT -> CpuPlatform.antenna(properties);
                    case QUANTUM_ANTENNA -> quantumAntenna = CpuPlatform.quantumAntenna(properties);
                    case RAM, DENSE_RAM -> new CpuParts.Ram(properties);
                    case PROCESSOR, PARALLEL_UNIT -> new CpuParts.Compute(properties);
                    case GRAPHICS_OUTPUT -> new net.sprocketgames.mainframe.hardware.display.GraphicsNode.Output(properties);
                    case GRAPHICS_PROCESSOR, MATRIX_PROCESSOR -> new HardwarePanels.Framed(properties);
                    case HARDWARE_CONNECTOR -> new net.sprocketgames.mainframe.hardware.power.SupplyBlock.Connector(properties);
                    case HARDWARE_CASING -> new HardwarePanels.Panel(properties);
                    case HARDWARE_INSPECTION_CASING -> new HardwarePanels.InspectionWindow(properties);
                    case THERMAL_CONDUCTOR -> new Conductor(properties);
                    case COOLANT_PIPE -> CpuPlatform.pipe(properties);
                    case COOLANT_PORT -> new CpuParts.Port(properties);
                    case CPU_CONTROL -> controlBlock = new CpuControlBlock.Control(properties);
                    case COMMUNICATIONS_ARRAY -> array=CpuPlatform.arrayHousing(properties);
                    case NETWORK_CONTROLLER -> networkController = new NetworkControllerBlock(properties);
                    case DRIVE_CONTROLLER -> driveBlock = new DriveBlock(properties);
                    case DRIVE_PLATTER -> platterBlock = new DriveBlock(properties);
                    default -> new Block(properties);
                };
                PARTS.put(block, part);
                return block;
            });
        }
        NeoForge.EVENT_BUS.addListener(HardwareBlocks::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,DriveTransfers::dropped);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,HardwareBlocks::openHardware);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) TRACE_REFRESH.keySet().removeIf(section -> section.level()==level);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {TRACE_REFRESH.clear();});
    }

    public static Part part(BlockState state) {return PARTS.getOrDefault(state.getBlock(),Part.OTHER);}
    public static <T extends Block> T identify(T block, Part part) { PARTS.put(block, part); return block; }
    static Block[] entityBlocks() {
        var blocks=new java.util.ArrayList<>(NetworkHardware.entityBlocks());
        blocks.add(advancedBlock);blocks.add(controlBlock);blocks.add(terminalBlock);blocks.add(networkController);blocks.add(array);
        return blocks.toArray(Block[]::new);
    }
    public static boolean isTerminal(Block block) { return block == terminalBlock; }
    public static boolean isNetworkController(Block block) { return block == networkController || advanced(block); }
    public static boolean isControl(Block block) { return block == controlBlock || advanced(block); }
    public static boolean isSwitch(Block block) { return block instanceof net.sprocketgames.mainframe.hardware.wiring.NetworkSwitchBlock; }

    public static boolean mainHandClick(PlayerInteractEvent.RightClickBlock event) {
        return !event.isCanceled() && !event.getUseBlock().isFalse() &&
                event.getHand()==InteractionHand.MAIN_HAND && !event.getEntity().isSpectator();
    }

    public static boolean menuClick(PlayerInteractEvent.RightClickBlock event,BlockState state) {
        return mainHandClick(event) && !event.getEntity().isShiftKeyDown() &&
                !net.sprocketgames.mainframe.hardware.wiring.Wiring.isCableClick(event,state);
    }

    public static boolean bothHandsEmpty(Player player) {
        return player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
    }

    public static boolean sensor(BlockState state){
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("mainframe:sensor");
    }

    public static boolean actuator(BlockState state){
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("mainframe:actuator");
    }

    public static boolean hasMachineMenu(BlockState state){
        var block=state.getBlock();
        return isControl(block) || isTerminal(block) || sensor(state) || NetworkHardware.kind(block)==net.sprocketgames.mainframe.runtime.WiredNetwork.Node.BRIDGE || HardwareReadout.supports(part(state)) ||
                block instanceof MachineMenu menu && menu.hasMachineMenu(state) ||
                block instanceof net.sprocketgames.mainframe.manufacturing.MachineBlock ||
                net.sprocketgames.mainframe.hardware.display.DisplaySystem.isPanel(state);
    }

    public static void consumeClick(PlayerInteractEvent.RightClickBlock event){
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    private static void openHardware(PlayerInteractEvent.RightClickBlock event) {
        var level=event.getLevel();var pos=event.getPos();
        if(!mainHandClick(event) || !level.hasChunkAt(pos))return;
        var state=level.getBlockState(pos);var block=state.getBlock();
        var menu=block instanceof MachineMenu handler && handler.hasMachineMenu(state)?handler:null;
        if(advanced(block))return;
        if((menu==null && !isControl(block) && !HardwareReadout.supports(part(state))) || !menuClick(event,state))return;
        if(event.getEntity() instanceof ServerPlayer actor && level instanceof ServerLevel server){
            try(var interaction=net.sprocketgames.mainframe.runtime.AccessPolicy.interaction(actor)){
                if(menu!=null)menu.openMachineMenu(state,server,pos,actor);
                else if(isControl(block))CpuInspection.open(actor,server,pos);
                else CpuInspection.openEquipment(actor,server,pos);
            }
        }
        consumeClick(event);
    }

    static HardwareSurvey survey(ServerLevel level, BlockPos origin, Predicate<BlockPos> mayView) {
        return new HardwareSurvey(new Pos(origin.getX(), origin.getY(), origin.getZ()), point -> {
            BlockPos pos = new BlockPos(point.x(), point.y(), point.z());
            if (!mayView.test(pos) || !level.hasChunkAt(pos)) return new Cell(Part.INACCESSIBLE);
            BlockState state = level.getBlockState(pos);
            Part part = PARTS.getOrDefault(state.getBlock(), Part.OTHER);
            if ((part == Part.DRIVE_CONTROLLER || part == Part.DRIVE_PLATTER)
                    && level.getBlockEntity(pos) instanceof DriveEntity disk && disk.initialized()
                    && level.getBlockEntity(origin) instanceof CpuEntity cpu && !disk.allows(cpu.ownerId())
                    && !(part == Part.DRIVE_PLATTER && disk.unownedMaterial()))
                return new Cell(part, 0, -1, 0, false);
            if (part == Part.OTHER) return new Cell(part,0,-1,0,state.isAir());
            if (part == Part.RAM || part == Part.DENSE_RAM)
                return new Cell(part,state.getValue(CpuParts.Ram.ALONG_X)?2:1);
            if (part == Part.COOLANT_PORT)
                return new Cell(part,0,state.getValue(BlockStateProperties.FACING).ordinal());
            if (part == Part.COOLING_FIN) {
                Direction facing = state.getValue(BlockStateProperties.FACING);
                return new Cell(part, facing.ordinal() / 2, facing.ordinal());
            }
            if (!(state.getBlock() instanceof SurfaceTrace)) return new Cell(part);
            if (!mayView.test(pos.relative(state.getValue(BlockStateProperties.FACING).getOpposite())) || !state.canSurvive(level, pos)) return new Cell(Part.OTHER);
            int axis = switch (state.getValue(BlockStateProperties.FACING).getAxis()) {
                case Y -> 0;
                case Z -> 1;
                case X -> 2;
            };
            return new Cell(part, axis, -1, SurfaceTrace.isolatedFaces(state));
        }, 65536, net.sprocketgames.mainframe.runtime.NetworkConfig.addressLimit(),
                point -> net.sprocketgames.mainframe.hardware.power.SupplyNetwork.previous(level, point));
    }

    private static void tick(ServerTickEvent.Post event) {
        refreshTraces();
    }

    // Refresh saved visual connections incrementally, including sections from older worlds.
    private record TraceSection(ServerLevel level,BlockPos origin) {}
    private static final java.util.LinkedHashMap<TraceSection,Integer> TRACE_REFRESH=new java.util.LinkedHashMap<>();

    public static void loadedTraces(ServerLevel level,net.minecraft.world.level.chunk.ChunkAccess chunk){
        queueTraces(level,chunk);
        var center=chunk.getPos();
        int cx=center.getMinBlockX()>>4,cz=center.getMinBlockZ()>>4;
        for(var direction:Direction.Plane.HORIZONTAL){
            var neighbour=level.getChunkSource().getChunkNow(cx+direction.getStepX(),cz+direction.getStepZ());
            if(neighbour!=null)queueTraces(level,neighbour);
        }
    }

    private static void queueTraces(ServerLevel level,net.minecraft.world.level.chunk.ChunkAccess chunk){
        var sections=chunk.getSections();var pos=chunk.getPos();
        for(int index=0;index<sections.length;index++)if(sections[index].maybeHas(state->
                state.getBlock() instanceof SurfaceTrace || state.getBlock() instanceof AntennaElement
                || state.getBlock() instanceof Conductor || state.getBlock() instanceof CableFittings.Tray || part(state)==Part.COOLING_FIN
                || part(state)==Part.GRAPHICS_CONTROLLER
                || state.hasProperty(HardwarePanels.JOINS) && state.getValue(HardwarePanels.JOINS)!=0)){
            var origin=new BlockPos(pos.getMinBlockX(),chunk.getSectionYFromSectionIndex(index)*16,pos.getMinBlockZ());
            TRACE_REFRESH.putIfAbsent(new TraceSection(level,origin),0);
        }
    }

    private static void refreshTraces(){
        HardwarePanels.refresh();
        int budget=1024;
        while(budget>0 && !TRACE_REFRESH.isEmpty()){
            var entry=TRACE_REFRESH.pollFirstEntry();var section=entry.getKey();
            var level=section.level();var origin=section.origin();
            if(!level.hasChunkAt(origin)){budget--;continue;}
            int index=entry.getValue();var scan=new BlockPos.MutableBlockPos();
            for(;index<4096 && budget>0;index++,budget--){
                scan.set(origin.getX()+(index&15),origin.getY()+(index>>8),origin.getZ()+((index>>4)&15));
                var state=level.getBlockState(scan);
                if(part(state)==Part.GRAPHICS_CONTROLLER)level.getBlockEntity(scan);
                if(state.hasProperty(HardwarePanels.JOINS) && state.getValue(HardwarePanels.JOINS)!=0) HardwarePanels.loaded(level,scan);
                BlockState connected;
                if (state.getBlock() instanceof AntennaElement antenna) {
                    connected = antenna.refresh(state,level,scan);
                    if(antenna instanceof QuantumAntenna && connected.getValue(BlockStateProperties.LIT) && !CpuLifecycle.quantumOnline(level,scan))
                        connected=connected.setValue(BlockStateProperties.LIT,false);
                    // Saved light can still contain the shadow of the old solid antenna.
                    level.getChunkSource().getLightEngine().checkBlock(scan.immutable());
                }
                else if (state.getBlock() instanceof ConnectedPart panel && (panel instanceof Conductor || panel instanceof CableFittings.Tray || part(state)==Part.COOLING_FIN)) {
                    connected=state;
                    for(var side:Direction.values()){
                        var adjacent=scan.relative(side);
                        if(level.hasChunkAt(adjacent))
                            connected=panel.connect(connected,side,level.getBlockState(adjacent),level,adjacent);
                    }
                }
                else if (state.getBlock() instanceof SurfaceTrace) connected = SurfaceTrace.connections(state,level,scan);
                else continue;
                if(connected!=state)level.setBlock(scan.immutable(),connected,Block.UPDATE_CLIENTS);
            }
            if(index<4096)TRACE_REFRESH.put(section,index);
        }
    }

    public static void placedTrace(ServerLevel level,BlockPos pos,BlockState prior,BlockState state){
        if(state.getBlock() instanceof SurfaceTrace && (prior.getBlock()!=state.getBlock() ||
                prior.getValue(BlockStateProperties.FACING)!=state.getValue(BlockStateProperties.FACING)))
            level.scheduleTick(pos,state.getBlock(),1);
    }
    public static boolean isTrace(BlockState state) { return state.getBlock() instanceof SurfaceTrace; }

    public record TraceJoin(Direction side,boolean isolated) {}

    public static TraceJoin traceJoin(LevelReader level,BlockState state,BlockHitResult hit){
        if(!isTrace(state))return null;
        var side=SurfaceTrace.edgeAt(state,hit);
        if(side==null)return null;
        var neighbor=hit.getBlockPos().relative(side);
        if(!level.hasChunkAt(neighbor))return null;
        var other=level.getBlockState(neighbor);
        if(!traceConnects(state,side,other))return null;
        boolean isolated=state.getValue(SurfaceTrace.edge(state,side))==SurfaceTrace.ISOLATED
                || (isTrace(other) && other.getValue(SurfaceTrace.edge(other,side.getOpposite()))==SurfaceTrace.ISOLATED);
        return new TraceJoin(side,isolated);
    }

    public static boolean pipeClosed(BlockState state,Direction side){
        return state.getBlock() instanceof CpuParts.Pipe &&
                state.getValue(CpuParts.Pipe.SIDES[side.ordinal()])==CpuParts.Pipe.CLOSED;
    }

    public record PipeJoin(Direction side,boolean closed,boolean mixed) {}
    public static PipeJoin pipeJoin(net.minecraft.world.level.Level level,BlockHitResult hit){
        var pos=hit.getBlockPos();
        var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof CpuParts.Pipe))return null;
        var delta=hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        var side=hit.getDirection();
        double best=3.0/16;
        for(var dir:Direction.values()){
            double distance=delta.x*dir.getStepX()+delta.y*dir.getStepY()+delta.z*dir.getStepZ();
            if(distance>best){side=dir;best=distance;}
        }
        var other=pos.relative(side);
        if(!level.hasChunkAt(other))return null;
        var neighbor=level.getBlockState(other);
        if(!neighbor.is(state.getBlock()))return null;
        int here=state.getValue(CpuParts.Pipe.WATER);
        int there=neighbor.getValue(CpuParts.Pipe.WATER);
        boolean mixed=here!=0 && there!=0 && (here>=4)!=(there>=4);
        return new PipeJoin(side,pipeClosed(state,side)||pipeClosed(neighbor,side.getOpposite()),mixed);
    }

    public static String togglePipe(ServerLevel level,ServerPlayer player,BlockHitResult hit){
        var pos=hit.getBlockPos();
        if(!AccessPolicy.mayBuild(player,level,pos))return "denied";
        var join=pipeJoin(level,hit);
        if(join==null)return "pipe_edge";
        var side=join.side();
        var q=pos.relative(side);
        if(!AccessPolicy.mayBuild(player,level,q))return "denied";
        if(join.closed()){
            var fault=net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.pipeJoinFault(level,pos,q);
            if(fault!=null)return fault;
        }
        var a=level.getBlockState(pos);
        var b=level.getBlockState(q);
        int value=join.closed()?1:CpuParts.Pipe.CLOSED;
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
        var first=a.setValue(CpuParts.Pipe.SIDES[side.ordinal()],value);
        var second=b.setValue(CpuParts.Pipe.SIDES[side.getOpposite().ordinal()],value);
        if(a!=first && !level.setBlock(pos,first,flags))return "denied";
        if(b!=second && !level.setBlock(q,second,flags)){
            level.setBlock(pos,a,flags);
            return "denied";
        }
        net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.topologyChanged(level);
        return join.closed()?"pipe_connected":"pipe_isolated";
    }

    public static String toggleTrace(ServerLevel level,ServerPlayer player,BlockHitResult hit) {
        var pos=hit.getBlockPos();
        if(!AccessPolicy.mayBuild(player,level,pos))return "denied";
        var state=level.getBlockState(pos);
        var join=traceJoin(level,state,hit);
        if(join==null)return "trace_edge";
        var side=join.side();
        var neighbor=pos.relative(side);
        if(!AccessPolicy.mayBuild(player,level,neighbor))return "denied";
        var other=level.getBlockState(neighbor);

        var opposite=side.getOpposite();
        var edge=SurfaceTrace.edge(state,side);
        boolean paired=isTrace(other);
        boolean isolated=join.isolated();
        int value=isolated ? (paired ? 1 : 2) : SurfaceTrace.ISOLATED;
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
        if(state.getValue(edge)!=value && !level.setBlock(pos,state.setValue(edge,value),flags))return "denied";
        if(paired){
            var otherEdge=SurfaceTrace.edge(other,opposite);
            if(other.getValue(otherEdge)!=value && !level.setBlock(neighbor,other.setValue(otherEdge,value),flags)){
                level.setBlock(pos,state,flags);
                return "denied";
            }
        }
        return isolated?"trace_connected":"trace_isolated";
    }

    public static boolean traceConnects(BlockState trace, Direction face, BlockState other) {
        if (trace.getValue(BlockStateProperties.FACING).getAxis()==face.getAxis()) return false;
        if (other.getBlock() instanceof SurfaceTrace)
            return other.getValue(BlockStateProperties.FACING).getAxis()!=face.getAxis();
        return part(other)==Part.HARDWARE_CONNECTOR;
    }

    static class SurfaceTrace extends Block {
        private static final int ISOLATED=3;
        private static final java.util.List<net.minecraft.world.level.block.state.properties.IntegerProperty> EDGES =
                java.util.stream.Stream.of("u_minus","u_plus","v_minus","v_plus")
                        .map(name->net.minecraft.world.level.block.state.properties.IntegerProperty.create(name,0,ISOLATED)).toList();
        private static net.minecraft.world.level.block.state.properties.IntegerProperty edge(BlockState trace,Direction side){
            int normal=trace.getValue(BlockStateProperties.FACING).getAxis().ordinal();
            int tangent=side.getAxis().ordinal();
            if(tangent==normal)return null;
            int index=(tangent>normal?tangent-1:tangent)*2+(side.getAxisDirection()==Direction.AxisDirection.POSITIVE?1:0);
            return EDGES.get(index);
        }
        static int isolatedFaces(BlockState trace){
            int mask=0;
            for(var side:Direction.values()){
                var edge=edge(trace,side);
                if(edge!=null && trace.getValue(edge)==ISOLATED)mask|=1<<side.ordinal();
            }
            return mask;
        }
        private static Direction edgeAt(BlockState state,BlockHitResult hit){
            var normal=state.getValue(BlockStateProperties.FACING).getAxis();
            if(hit.getDirection().getAxis()!=normal)return hit.getDirection();
            var offset=hit.getLocation().subtract(hit.getBlockPos().getCenter());
            double closest=1.5 / 16; // Leave the trace's central pad unselected.
            Direction edge=null;
            for(var side:Direction.values()){
                if(side.getAxis()==normal)continue;
                double distance=offset.x*side.getStepX()+offset.y*side.getStepY()+offset.z*side.getStepZ();
                if(distance>closest){closest=distance;edge=side;}
            }
            return edge;
        }
        // Open trace joins render flat. Hardware contacts fold up, and isolated edges draw no arm.
        static BlockState connect(BlockState trace,Direction side,BlockState neighbor){
            var edge=edge(trace,side);
            if(edge==null)return trace;
            int value=0;
            if(traceConnects(trace,side,neighbor)){
                if(trace.getValue(edge)==ISOLATED)return trace;
                if(isTrace(neighbor)){
                    if(neighbor.getValue(edge(neighbor,side.getOpposite()))!=ISOLATED)value=1;
                }else value=2;
            }
            return trace.setValue(edge,value);
        }
        static BlockState connections(BlockState state,LevelReader world,BlockPos pos){
            for(var side:Direction.values()){
                var beside=pos.relative(side);
                if(world.hasChunkAt(beside))state=connect(state,side,world.getBlockState(beside));
            }
            return state;
        }
        @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,net.minecraft.util.RandomSource random){
            var actual=connections(state,level,pos);
            if(actual!=state)level.setBlock(pos,actual,Block.UPDATE_CLIENTS);
        }
        SurfaceTrace(Properties properties,boolean bridge) {
            super(properties);
            var initial=defaultBlockState().setValue(BlockStateProperties.FACING,Direction.UP);
            for(var property:EDGES)initial=initial.setValue(property,0);
            registerDefaultState(initial);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.FACING);
            EDGES.forEach(p->builder.add(p));
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = defaultBlockState().setValue(BlockStateProperties.FACING, context.getClickedFace());
            state=connections(state,context.getLevel(),context.getClickedPos());
            return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
        }

        @Override
        protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
            if(state.getValue(BlockStateProperties.FACING)!=Direction.UP)return false;
            BlockPos support=pos.below();
            if(!level.hasChunkAt(support))return false;
            return switch(part(level.getBlockState(support))){
                case MOTHERBOARD_TILE -> true;
                default -> false;
            };
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            // An isolated edge has no visible trace. Keep its reconnect target with the tool in hand.
            if(isolatedFaces(state)!=0 && net.sprocketgames.mainframe.hardware.wiring.Wiring.holdsTool(context)){
                for(var edge:EDGES)if(state.getValue(edge)==ISOLATED)state=state.setValue(edge,1);
            }
            return ModelShapes.of(state);
        }

        @Override
        protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
            return Shapes.empty();
        }
    }
}
