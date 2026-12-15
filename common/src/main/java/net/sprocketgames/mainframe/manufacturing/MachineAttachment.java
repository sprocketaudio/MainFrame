package net.sprocketgames.mainframe.manufacturing;

import java.util.UUID;
import java.util.Set;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.mainframe.core.AttachmentTopology;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

public class MachineAttachment extends Block {
    private static final Direction[] FACES = Direction.values();
    private static final IntegerProperty TOP_ROTATION=IntegerProperty.create("top_rotation",0,3);
    final Kind kind;

    protected MachineAttachment(Properties properties, Kind kind) {
        super(properties.noOcclusion());
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH).setValue(TOP_ROTATION,0));
    }

    public static void register(BiConsumer<String,Function<Properties,Block>> registrar) {
        registrar.accept("thermal_regulator", p -> new MachineAttachment(p, Kind.THERMAL));
        registrar.accept("resonance_controller", ResonanceControllerBlock::new);
        registrar.accept("attachment_connector", p -> new MachineAttachment(p, Kind.CONNECTOR));
        registrar.accept("compression_unit", p -> new MachineAttachment(p, Kind.COMPRESSION));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(BlockStateProperties.FACING,TOP_ROTATION);
    }

    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        return AttachmentShapes.shape(kind,state.getValue(BlockStateProperties.FACING),state.getValue(TOP_ROTATION));
    }

    @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        return getShape(state,level,pos,context);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var clicked=context.getClickedFace();
        var front=clicked.getOpposite();
        var level=context.getLevel();
        var pos=context.getClickedPos();
        if(!context.canPlace() || !level.hasChunkAt(pos.relative(front)))return null;
        var connection=AttachmentTopology.resolve(pos,p->p.equals(pos)
                        ?new AttachmentTopology.Part(kind,front.ordinal()):read(level,p),MachineAttachment::step,
                (at,module)->level.getBlockState(at).getBlock() instanceof MachineBlock host && host.supportsAttachment(module));
        if(connection==null)return null;
        if(level instanceof ServerLevel world){
            if(context.getPlayer()==null)return null;
            var actor=context.getPlayer().getUUID();
            if(!AccessPolicy.allowed(world,pos,actor) || connection(world,pos.relative(front),actor)==null
                    || kind==Kind.CONNECTOR && assembly(world,connection.host(),actor).connectorCount()>=AttachmentTopology.MAX_CONNECTORS)
                return null;
        }
        var state=defaultBlockState().setValue(BlockStateProperties.FACING,front);
        if(clicked==Direction.UP){
            var hostFront=level.getBlockState(connection.host()).getValue(BlockStateProperties.HORIZONTAL_FACING);
            state=state.setValue(TOP_ROTATION,hostFront.getOpposite().get2DDataValue());
        }
        return state;
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        var front=state.getValue(BlockStateProperties.FACING);
        if(front==Direction.DOWN)return state.setValue(TOP_ROTATION,rotation.rotate(mountedTop(state)).getOpposite().get2DDataValue());
        return state.setValue(BlockStateProperties.FACING, rotation.rotate(front));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        var front=state.getValue(BlockStateProperties.FACING);
        if(front==Direction.DOWN)return state.setValue(TOP_ROTATION,mirror.mirror(mountedTop(state)).getOpposite().get2DDataValue());
        return state.setValue(BlockStateProperties.FACING, mirror.mirror(front));
    }

    public static Direction mountedTop(BlockState state) {
        return Direction.from2DDataValue(state.getValue(TOP_ROTATION)).getOpposite();
    }

    public static boolean part(BlockState state) { return state.getBlock() instanceof MachineAttachment; }

    public static boolean host(BlockState state) {
        return state.getBlock() instanceof MachineBlock machine && machine.attachmentHost();
    }
    public static boolean powerSocket(BlockState state){
        if(state.getBlock() instanceof MachineAttachment attachment)
            return attachment.kind==Kind.FIELD;
        return state.getBlock() instanceof MachineBlock machine && machine.furnace;
    }

    public static boolean hadOffsetNetworkSocket(BlockState state){
        return state.getBlock() instanceof MachineAttachment attachment
                && (attachment.kind==Kind.COMPRESSION || attachment.kind==Kind.DIMENSIONAL);
    }

    public static Direction rear(BlockState state) {
        return state.getValue(part(state) ? BlockStateProperties.FACING : BlockStateProperties.HORIZONTAL_FACING).getOpposite();
    }

    private static AttachmentTopology.Part read(LevelReader world, BlockPos pos) {
        if (!world.hasChunkAt(pos)) return null;
        var state = world.getBlockState(pos);
        if (state.getBlock() instanceof MachineAttachment attachment)
            return new AttachmentTopology.Part(attachment.kind, rear(state).getOpposite().ordinal());
        return host(state) ? new AttachmentTopology.Part(Kind.HOST, rear(state).getOpposite().ordinal()) : null;
    }

    private static BlockPos step(BlockPos pos, int face) { return pos.relative(FACES[face]); }

    static AttachmentTopology.Connection<BlockPos> path(ServerLevel world,BlockPos pos){
        return AttachmentTopology.resolve(pos,p->read(world,p),MachineAttachment::step,
                (host,kind)->((MachineBlock)world.getBlockState(host).getBlock()).supportsAttachment(kind));
    }

    public static AttachmentTopology.Connection<BlockPos> connection(ServerLevel world, BlockPos pos, UUID actor) {
        var result = AttachmentTopology.resolve(pos, p -> AccessPolicy.allowed(world,p,actor)?read(world,p):null, MachineAttachment::step,
                (host, kind) -> world.getBlockState(host).getBlock() instanceof MachineBlock machine
                        && machine.supportsAttachment(kind));
        if (result == null || !(world.getBlockEntity(result.host()) instanceof MachineEntity machine)
                || !machine.allowed(actor) || !AccessPolicy.automationAllowed(world,pos,machine.ownerId())
                || result.connectors().stream().anyMatch(connector->!AccessPolicy.automationAllowed(world,connector,machine.ownerId()))) return null;
        return result;
    }

    /** Report distinct compatible capabilities for the host without traversing a wiring network. */
    public static Set<Kind> capabilities(ServerLevel world, BlockPos host, UUID actor) {
        return Set.copyOf(modules(world,host,actor).keySet());
    }

    record Assembly(boolean known,Map<Kind,BlockPos> modules,int connectorCount) {}

    static java.util.Map<Kind,BlockPos> modules(ServerLevel world, BlockPos host, UUID actor) {
        return assembly(world,host,actor).modules();
    }

    static Assembly assembly(ServerLevel world,BlockPos host,UUID actor){
        if(!world.hasChunkAt(host) || !(world.getBlockEntity(host) instanceof MachineEntity machine)
                || !machine.allowed(actor) || !host(world.getBlockState(host)))return new Assembly(false,Map.of(),0);
        var block=(MachineBlock)machine.getBlockState().getBlock();
        var caps=new EnumMap<Kind,BlockPos>(Kind.class);
        var back=rear(world.getBlockState(host));
        record Branch(BlockPos pos,Direction parent) {}
        var pending=new ArrayDeque<Branch>();
        var connectors=new HashSet<BlockPos>();
        pending.add(new Branch(host.relative(back),back.getOpposite()));
        boolean known=true;
        while(!pending.isEmpty()){
            var next=pending.removeFirst();
            var pos=next.pos();
            if(!world.hasChunkAt(pos)){known=false;continue;}
            var part=read(world,pos);
            if(part==null || part.kind()==Kind.HOST || part.front()!=next.parent().ordinal())continue;
            if(!AccessPolicy.allowed(world,pos,actor) || !AccessPolicy.automationAllowed(world,pos,machine.ownerId())){
                known=false;continue;
            }
            if(part.kind()==Kind.CONNECTOR){
                if(connectors.size()>=AttachmentTopology.MAX_CONNECTORS || !connectors.add(pos)){
                    known=false;continue;
                }
                for(var side:FACES)if(side!=next.parent())pending.add(new Branch(pos.relative(side),side.getOpposite()));
            }else if(block.supportsAttachment(part.kind())){
                caps.putIfAbsent(part.kind(),pos);
            }
        }
        return new Assembly(known,Map.copyOf(caps),connectors.size());
    }

    public static boolean exposed(LevelReader world, BlockPos pos, Direction face) {
        var neighbour = pos.relative(face);
        return world.hasChunkAt(neighbour)
                && AttachmentTopology.exposed(pos, face.ordinal(), p -> read(world, p), MachineAttachment::step);
    }

    /** Visit every physical member, including duplicate modules. An unknown branch may hold a connection. */
    public static boolean networkOccupied(ServerLevel world,BlockPos host,java.util.function.Predicate<BlockPos> occupied){
        if(occupied.test(host))return true;
        record Branch(BlockPos pos,Direction parent) {}
        var pending=new ArrayDeque<Branch>();
        var back=rear(world.getBlockState(host));
        pending.add(new Branch(host.relative(back),back.getOpposite()));
        var connectors=new HashSet<BlockPos>();
        var block=(MachineBlock)world.getBlockState(host).getBlock();
        while(!pending.isEmpty()){
            var next=pending.removeFirst();
            if(!world.hasChunkAt(next.pos()))return true;
            var part=read(world,next.pos());
            if(part==null || part.kind()==Kind.HOST || part.front()!=next.parent().ordinal())continue;
            if(part.kind()==Kind.CONNECTOR){
                if(connectors.size()>=AttachmentTopology.MAX_CONNECTORS || !connectors.add(next.pos()))return true;
                if(occupied.test(next.pos()))return true;
                for(var side:FACES)if(side!=next.parent())pending.add(new Branch(next.pos().relative(side),side.getOpposite()));
            }else if(block.supportsAttachment(part.kind()) && occupied.test(next.pos()))return true;
        }
        return false;
    }
}
