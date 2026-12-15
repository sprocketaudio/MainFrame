package net.sprocketgames.mainframe.hardware.wiring;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.hardware.power.ThermalStationBlock;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

/** Bounded observations made while a player walks a run. Unknown unloaded cells stay unknown. */
final class CableTerrain {
    private static final int MAX_CELLS=96*1024;
    private static final int HALF_WIDTH=4;
    private static final Map<Level,Map<UUID,CableTerrain>> WORLDS=new WeakHashMap<>();
    private final UUID actor;
    private final WireMap.Port start;
    private final Long2ObjectOpenHashMap<VoxelShape> shapes=new Long2ObjectOpenHashMap<>();
    private BlockState origin;
    private BlockPos previous;
    private boolean originChanged;

    private CableTerrain(UUID actor,WireMap.Port start) {
        this.actor=actor;
        this.start=start;
    }

    // Levels can belong to separate client and integrated-server threads.
    private static synchronized Map<UUID,CableTerrain> drafts(Level level) {
        return WORLDS.computeIfAbsent(level,key->new HashMap<>());
    }

    static CableTerrain get(Level level,CableDraft draft) { return drafts(level).get(draft.token()); }

    static boolean loaded(Level level,BlockPos p) {
        return level instanceof ServerLevel server?LoadedWorld.loaded(server,p):level.hasChunkAt(p);
    }

    static void observe(Level level,Player player,CableDraft draft) {
        if(draft==null || draft.kind().patch())return;
        var active=drafts(level);
        var survey=active.get(draft.token());
        if(survey==null){
            forget(level,player.getUUID());
            survey=new CableTerrain(player.getUUID(),draft.start());
            active.put(draft.token(),survey);
        }
        var p=player.blockPosition();
        if(survey.origin==null && !survey.originChanged && loaded(level,draft.start().pos())){
            var state=level.getBlockState(draft.start().pos());
            if(CableRoutes.endpoint(state,draft.kind().domain) && PortGeometry.anchor(state,draft.start())==draft.anchor()
                    && survey.authorized(level,draft.start().pos())){
                survey.origin=state;
                survey.read(level,draft.start().pos());
            }
        }
        if(p.equals(survey.previous))return;
        var previous=survey.previous;
        survey.previous=p.immutable();
        // Capture just the newly walked strip. Movement along a level floor adds
        // nine narrow columns per block rather than copying or retaining chunks.
        for(int x=p.getX()-HALF_WIDTH;x<=p.getX()+HALF_WIDTH;x++)for(int z=p.getZ()-HALF_WIDTH;z<=p.getZ()+HALF_WIDTH;z++){
            if(previous!=null && p.getY()==previous.getY() && Math.abs(x-previous.getX())<=HALF_WIDTH
                    && Math.abs(z-previous.getZ())<=HALF_WIDTH)continue;
            for(int y=p.getY()-3;y<=p.getY()+4;y++){
                var at=new BlockPos(x,y,z);
                if(loaded(level,at) && !survey.shapes.containsKey(at.asLong()))survey.read(level,at);
            }
        }
    }

    static void forget(Level level,UUID actor) {
        drafts(level).values().removeIf(s->s.actor.equals(actor));
    }

    static void install() {
        PhysicalChanges.listen((level,pos,state)->{
            Map<UUID,CableTerrain> active;
            synchronized(CableTerrain.class){active=WORLDS.get(level);}
            if(active==null || active.isEmpty())return;
            for(var survey:active.values()){
                if(pos.equals(survey.start.pos()) && survey.origin!=null
                        && (survey.origin.getBlock()!=state.getBlock() ||
                            CableGeometry.socketAnchor(survey.origin,survey.start)!=CableGeometry.socketAnchor(state,survey.start))){
                    survey.originChanged=true;
                    survey.origin=null;
                }
                survey.shapes.remove(pos.asLong());
                // Shapes such as fences depend on adjacent state.
                for(var side:Direction.values())survey.shapes.remove(pos.relative(side).asLong());
            }
        });
    }

    static boolean approved(Level level,CableDraft draft,BlockPos cell) {
        var survey=get(level,draft);
        return survey!=null && survey.origin!=null && !survey.originChanged && survey.shapes.containsKey(cell.asLong());
    }

    BlockState origin() { return originChanged?null:origin; }

    private boolean authorized(Level level,BlockPos pos) {
        if(!(level instanceof ServerLevel server))return true;
        ServerPlayer player=server.getServer().getPlayerList().getPlayer(actor);
        return player!=null && AccessPolicy.mayBuild(player,server,pos) && CableRoutes.permitted(server,pos,actor);
    }

    // The output jack sits one pixel inside the full block collision box.
    private static final Map<Direction,VoxelShape> OUTPUT_SHAPES=new java.util.concurrent.ConcurrentHashMap<>();
    static VoxelShape outputShape(Direction side){
        return OUTPUT_SHAPES.computeIfAbsent(side,face->{
            var centre=PowerSockets.outputSocket(face).add(PortGeometry.normal(face).scale(.5/16));
            double x=face.getStepX()==0?1.25/16:.5/16;
            double y=face.getStepY()==0?1.25/16:.5/16;
            double z=face.getStepZ()==0?1.25/16:.5/16;
            var recess=Shapes.box(centre.x-x,centre.y-y,centre.z-z,centre.x+x,centre.y+y,centre.z+z);
            return Shapes.join(Shapes.block(),recess,BooleanOp.ONLY_FIRST);
        });
    }

    private static VoxelShape liveShape(Level level,BlockPos pos){
        var state=level.getBlockState(pos);
        if(state.getBlock() instanceof ThermalStationBlock && PowerSockets.output(state))
            return outputShape(state.getValue(BlockStateProperties.FACING).getOpposite());
        return state.getCollisionShape(level,pos);
    }

    private VoxelShape read(Level level,BlockPos pos) {
        var live=liveShape(level,pos);
        long key=pos.asLong();
        // Live collision wins if the terrain changes while still loaded.
        if(shapes.containsKey(key))shapes.put(key,live);
        else if(shapes.size()<MAX_CELLS && authorized(level,pos))shapes.put(key,live);
        return live;
    }

    static VoxelShape shape(Level level,BlockPos pos,CableTerrain survey) {
        if(!loaded(level,pos))return survey==null?null:survey.shapes.get(pos.asLong());
        return survey==null?liveShape(level,pos):survey.read(level,pos);
    }
}
