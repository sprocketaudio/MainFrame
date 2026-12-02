package net.sprocketgames.basecontrol.hardware;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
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
import net.sprocketgames.basecontrol.runtime.AccessPolicy;
import net.sprocketgames.basecontrol.runtime.LoadedWorld;
import net.sprocketgames.basecontrol.core.HardwareSurvey;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Cell;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Part;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Pos;
import net.sprocketgames.basecontrol.core.HardwareSurvey.Status;

public final class HardwareBlocks {
    private static final Map<Block, Part> PARTS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final ArrayDeque<Inspection> INSPECTIONS = new ArrayDeque<>();
    private static volatile Block controlBlock;
    private static volatile Block terminalBlock;
    private static volatile Block networkController;
    static volatile Block driveBlock,platterBlock;
    private record Inspection(UUID player, ServerLevel level, BlockPos control, HardwareSurvey survey) {}

    private HardwareBlocks() {}

    public static void register(IEventBus bus, BiConsumer<String, Function<BlockBehaviour.Properties, Block>> registrar) {
        CpuPlatform.install(bus);
        Motherboard.install(bus);
        CpuLifecycle.install();
        NetworkHardware.register(registrar);
        for(var id:java.util.List.of("compact_network_switch","network_switch","advanced_network_switch"))
            registrar.accept(id,properties -> new net.sprocketgames.basecontrol.hardware.wiring.NetworkSwitchBlock(properties,id));
        registrar.accept("terminal", properties -> terminalBlock = identify(new CpuControlBlock.Terminal(properties), Part.DESK_TERMINAL));
        for (Part part : Part.values()) {
            if (switch (part) {
                case OTHER, INACCESSIBLE, DESK_TERMINAL, POWER_CONTACT, POWER_CONTROLLER, BACKUP_BATTERY, COOLING_FIN, WATER_COOLER,
                        GRAPHICS_CONTROLLER, GRAPHICS_CAPACITY -> true;
                default -> false;
            }) continue;
            registrar.accept(part.name().toLowerCase(Locale.ROOT), properties -> {
                Block block = switch (part) {
                    case CIRCUIT_TRACE, CONTACT_BRIDGE -> CpuPlatform.trace(properties.noOcclusion(),part == Part.CONTACT_BRIDGE);
                    case MOTHERBOARD_CONTROLLER -> Motherboard.controller(properties);
                    case MOTHERBOARD_TILE -> Motherboard.tile(properties);
                    case CPU_CONTROL -> controlBlock = new CpuControlBlock(properties);
                    case NETWORK_CONTROLLER -> networkController = new CpuControlBlock(properties);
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
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,HardwareBlocks::inspectControl);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {INSPECTIONS.clear();TRACE_REFRESH.clear();});
    }

    static Part part(BlockState state) {return PARTS.getOrDefault(state.getBlock(),Part.OTHER);}
    public static <T extends Block> T identify(T block, Part part) { PARTS.put(block, part); return block; }
    static Block[] entityBlocks() {
        var blocks=new java.util.ArrayList<>(NetworkHardware.entityBlocks());
        blocks.add(controlBlock);blocks.add(terminalBlock);blocks.add(networkController);
        return blocks.toArray(Block[]::new);
    }
    public static boolean isTerminal(Block block) { return block == terminalBlock; }
    public static boolean isNetworkController(Block block) { return block == networkController; }
    public static boolean isControl(Block block) { return block == controlBlock; }
    public static boolean isSwitch(Block block) { return block instanceof net.sprocketgames.basecontrol.hardware.wiring.NetworkSwitchBlock; }

    public static boolean holdingBlock(Player player) {
        return player.getMainHandItem().getItem() instanceof BlockItem
                || player.getOffhandItem().getItem() instanceof BlockItem;
    }

    private static void inspectControl(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer actor)
                || holdingBlock(actor) || !(actor.level() instanceof ServerLevel level)) return;
        var pos = event.getPos();
        if (!LoadedWorld.loaded(level,pos) || !isControl(level.getBlockState(pos).getBlock())) return;
        inspect(actor,pos,p -> AccessPolicy.allowed(level,p,actor.getUUID()));
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    public static void inspect(ServerPlayer actor, BlockPos origin, Predicate<BlockPos> mayView) {
        if (!(actor.level() instanceof ServerLevel)) return;
        ServerLevel level = (ServerLevel) actor.level();
        if (!level.hasChunkAt(origin) || !mayView.test(origin) || !(level.getBlockEntity(origin) instanceof CpuEntity cpu)
                || !AccessPolicy.teammate(cpu.ownerId(), actor.getUUID())) return;
        if (INSPECTIONS.stream().anyMatch(request -> request.player.equals(actor.getUUID()))) return;
        if (INSPECTIONS.size() >= 16) {
            net.sprocketgames.basecontrol.runtime.PlayerFeedback.actionBar(actor,"basecontrol.hardware.busy");
            return;
        }
        INSPECTIONS.add(new Inspection(actor.getUUID(), level, origin.immutable(), survey(level,origin,mayView)));
    }

    static HardwareSurvey survey(ServerLevel level, BlockPos origin, Predicate<BlockPos> mayView) {
        return new HardwareSurvey(new Pos(origin.getX(), origin.getY(), origin.getZ()), point -> {
            BlockPos pos = new BlockPos(point.x(), point.y(), point.z());
            if (!mayView.test(pos) || !level.hasChunkAt(pos)) return new Cell(Part.INACCESSIBLE);
            BlockState state = level.getBlockState(pos);
            Part part = PARTS.getOrDefault(state.getBlock(), Part.OTHER);
            if (part == Part.MOTHERBOARD_CONTROLLER && !(level.getBlockEntity(pos) instanceof BoardEntity board
                    && level.getBlockEntity(origin) instanceof CpuEntity cpu && AccessPolicy.teammate(board.owner(),cpu.ownerId()))) return new Cell(Part.INACCESSIBLE);
            if ((part == Part.DRIVE_CONTROLLER || part == Part.DRIVE_PLATTER)
                    && level.getBlockEntity(pos) instanceof DriveEntity disk && disk.initialized()
                    && level.getBlockEntity(origin) instanceof CpuEntity cpu && !disk.allows(cpu.ownerId()))
                return new Cell(part, 0, -1, 0, false);
            if (part == Part.COOLING_FIN || part == Part.WATER_COOLER) {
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
        }, 65536, net.sprocketgames.basecontrol.runtime.NetworkConfig.addressLimit());
    }

    private static void tick(ServerTickEvent.Post event) {
        refreshTraces();
        int remaining = 512;
        int count = INSPECTIONS.size();
        while (count-- > 0 && remaining > 0) {
            Inspection request = INSPECTIONS.remove();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(request.player);
            BlockPos pos = request.control;
            if (player == null || player.level() != request.level || player.distanceToSqr(
                    pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > 64) continue;
            remaining -= request.survey.advance(Math.min(remaining, 256));
            if (request.survey.status() == Status.INSPECTING) { INSPECTIONS.add(request); continue; }
            HardwareSurvey.Result result = request.survey.result();
            if (result.status() == Status.FORMED) {
                if (!(request.level.getBlockEntity(pos) instanceof CpuEntity cpu)
                        || !AccessPolicy.teammate(cpu.ownerId(), player.getUUID())
                        || !AccessPolicy.allowed(request.level, pos, player.getUUID())) continue;
                player.sendSystemMessage(Component.translatable("basecontrol.hardware.formed", result.width(),
                        result.processing(), result.ruleSlots(), result.connectedBanks(), result.freeTerminalFaces()));
                CpuLifecycle.describe(player, cpu);
            } else {
                player.sendSystemMessage(Component.translatable("basecontrol.hardware."
                        + result.status().name().toLowerCase(Locale.ROOT), result.location().x(),
                        result.location().y(), result.location().z()));
            }
        }
    }

    // Older chunks store the original visual edge values. Refresh occupied sections incrementally.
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
        for(int index=0;index<sections.length;index++)if(sections[index].maybeHas(state->state.getBlock() instanceof SurfaceTrace)){
            var origin=new BlockPos(pos.getMinBlockX(),chunk.getSectionYFromSectionIndex(index)*16,pos.getMinBlockZ());
            TRACE_REFRESH.putIfAbsent(new TraceSection(level,origin),0);
        }
    }

    private static void refreshTraces(){
        int budget=1024;
        while(budget>0 && !TRACE_REFRESH.isEmpty()){
            var entry=TRACE_REFRESH.pollFirstEntry();var section=entry.getKey();
            var level=section.level();var origin=section.origin();
            if(!level.hasChunkAt(origin)){budget--;continue;}
            int index=entry.getValue();var scan=new BlockPos.MutableBlockPos();
            for(;index<4096 && budget>0;index++,budget--){
                scan.set(origin.getX()+(index&15),origin.getY()+(index>>8),origin.getZ()+((index>>4)&15));
                var state=level.getBlockState(scan);
                if(!(state.getBlock() instanceof SurfaceTrace))continue;
                var connected=SurfaceTrace.connections(state,level,scan);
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
        if(!isTrace(other) || !traceConnects(state,side,other))return null;
        boolean isolated=state.getValue(SurfaceTrace.edge(state,side))==SurfaceTrace.ISOLATED
                || other.getValue(SurfaceTrace.edge(other,side.getOpposite()))==SurfaceTrace.ISOLATED;
        return new TraceJoin(side,isolated);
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
        var otherEdge=SurfaceTrace.edge(other,opposite);
        boolean isolated=join.isolated();
        int value=isolated?1:SurfaceTrace.ISOLATED;
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
        if(state.getValue(edge)!=value && !level.setBlock(pos,state.setValue(edge,value),flags))return "denied";
        if(other.getValue(otherEdge)!=value && !level.setBlock(neighbor,other.setValue(otherEdge,value),flags)){
            level.setBlock(pos,state,flags);
            return "denied";
        }
        return isolated?"trace_connected":"trace_isolated";
    }

    public static boolean traceConnects(BlockState trace, Direction face, BlockState other) {
        if (trace.getValue(BlockStateProperties.FACING).getAxis()==face.getAxis()) return false;
        if (other.getBlock() instanceof SurfaceTrace)
            return other.getValue(BlockStateProperties.FACING).getAxis()!=face.getAxis();
        return switch (PARTS.getOrDefault(other.getBlock(),Part.OTHER)) {
            case CPU_TERMINAL, POWER_CONTACT, RAM, DENSE_RAM, NETWORK_CONTROLLER, GRAPHICS_CONTROLLER,
                    DRIVE_CONTROLLER, COMMUNICATIONS_ARRAY -> true;
            default -> false;
        };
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
            double closest=.25;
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
                if(isTrace(neighbor)){
                    if(trace.getValue(edge)==ISOLATED)return trace;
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
        private final VoxelShape[] shapes;
        SurfaceTrace(Properties properties,boolean bridge) {
            super(properties);
            int h = bridge ? 3 : 1;
            shapes = new VoxelShape[] {box(0,16-h,0,16,16,16),box(0,0,0,16,h,16),
                    box(0,0,16-h,16,16,16),box(0,0,0,16,16,h),box(16-h,0,0,16,16,16),box(0,0,0,h,16,16)};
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
                case MOTHERBOARD_TILE, MOTHERBOARD_CONTROLLER -> true;
                default -> false;
            };
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return shapes[state.getValue(BlockStateProperties.FACING).ordinal()];
        }

        @Override
        protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
            return Shapes.empty();
        }
    }
}
