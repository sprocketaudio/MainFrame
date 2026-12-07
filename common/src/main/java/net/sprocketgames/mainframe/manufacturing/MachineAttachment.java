package net.sprocketgames.mainframe.manufacturing;

import java.util.UUID;
import java.util.Set;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.mainframe.core.AttachmentTopology;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

public class MachineAttachment extends Block {
    private static final Direction[] FACES = Direction.values();
    private final Kind kind;

    protected MachineAttachment(Properties properties, Kind kind) {
        super(properties.noOcclusion());
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH));
    }

    public static void register(BiConsumer<String,Function<Properties,Block>> registrar) {
        registrar.accept("thermal_regulator", p -> new MachineAttachment(p, Kind.THERMAL));
        registrar.accept("resonance_controller", p -> new MachineAttachment(p, Kind.RESONANCE));
        registrar.accept("attachment_connector", p -> new MachineAttachment(p, Kind.CONNECTOR));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(BlockStateProperties.FACING);
    }

    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        return AttachmentShapes.shape(kind,state.getValue(BlockStateProperties.FACING));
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
        return defaultBlockState().setValue(BlockStateProperties.FACING,front);
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.FACING, rotation.rotate(state.getValue(BlockStateProperties.FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(BlockStateProperties.FACING, mirror.mirror(state.getValue(BlockStateProperties.FACING)));
    }

    public static boolean part(BlockState state) { return state.getBlock() instanceof MachineAttachment; }

    public static boolean host(BlockState state) {
        return state.getBlock() instanceof MachineBlock machine && machine.attachmentHost();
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

    public static AttachmentTopology.Connection<BlockPos> connection(ServerLevel world, BlockPos pos, UUID actor) {
        var result = AttachmentTopology.resolve(pos, p -> read(world, p), MachineAttachment::step,
                (host, kind) -> world.getBlockState(host).getBlock() instanceof MachineBlock machine
                        && machine.supportsAttachment(kind));
        if (result == null || !(world.getBlockEntity(result.host()) instanceof MachineEntity machine)
                || !machine.allowed(actor) || !AccessPolicy.allowed(world, pos, actor)
                || result.connector() != null && !AccessPolicy.allowed(world, result.connector(), actor)) return null;
        return result;
    }

    /** Report distinct compatible capabilities for the host without traversing a wiring network. */
    public static Set<Kind> capabilities(ServerLevel world, BlockPos host, UUID actor) {
        return Set.copyOf(modules(world,host,actor).keySet());
    }

    static boolean known(ServerLevel world, BlockPos host, UUID actor) {
        var rear=rear(world.getBlockState(host));
        var first=host.relative(rear);
        if(!world.hasChunkAt(first))return false;
        var part=read(world,first);
        if(part==null || part.front()!=rear.getOpposite().ordinal())return true;
        if(!AccessPolicy.allowed(world,first,actor))return false;
        if(part.kind()!=Kind.CONNECTOR)return true;
        for(var side:FACES){
            if(side==rear.getOpposite())continue;
            var pos=first.relative(side);
            if(!world.hasChunkAt(pos))return false;
            var module=read(world,pos);
            if(module!=null && module.front()==side.getOpposite().ordinal()
                    && !AccessPolicy.allowed(world,pos,actor))return false;
        }
        return true;
    }

    static java.util.Map<Kind,BlockPos> modules(ServerLevel world, BlockPos host, UUID actor) {
        var caps=new java.util.EnumMap<Kind,BlockPos>(Kind.class);
        if (!world.hasChunkAt(host) || !host(world.getBlockState(host))) return caps;
        var back=rear(world.getBlockState(host));
        var first=host.relative(back);
        var part=read(world, first);
        if (part==null || connection(world,first,actor)==null) return caps;
        if (part.kind()!=Kind.CONNECTOR) {
            caps.put(part.kind(),first);
        } else {
            for (var side : FACES) {
                if (side==back.getOpposite()) continue;
                var pos=first.relative(side);
                var module=read(world,pos);
                if (module==null || module.kind()==Kind.HOST || module.kind()==Kind.CONNECTOR) continue;
                var membership=connection(world,pos,actor);
                if (membership!=null && first.equals(membership.connector())) caps.putIfAbsent(module.kind(),pos);
            }
        }
        return caps;
    }

    public static boolean exposed(LevelReader world, BlockPos pos, Direction face) {
        var neighbour = pos.relative(face);
        return world.hasChunkAt(neighbour)
                && AttachmentTopology.exposed(pos, face.ordinal(), p -> read(world, p), MachineAttachment::step);
    }
}
