package net.sprocketgames.mainframe.hardware.power;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

/** One thermal node per physical conductor and cooling block, shared by all loaded generators. */
final class GeneratorNetwork {
    private static final int MAX_CONDUCTORS = 128;
    private static final Map<ServerLevel,GeneratorNetwork> LEVELS = new WeakHashMap<>();
    private final Map<BlockPos,GeneratorNode> generators = new HashMap<>();
    private Map<BlockPos,Cell> cells = new HashMap<>();
    private final Set<Link> links=new HashSet<>();
    private final Set<Boundary> boundaries=new HashSet<>();
    private final Set<BlockPos> watched=new HashSet<>();
    private boolean dirty=true;

    static void install() {
        net.sprocketgames.mainframe.hardware.wiring.PhysicalChanges.listen((world,pos,state)->{
            var network=LEVELS.get(world);
            if(network!=null && network.watched.contains(pos)
                    && !(state.getBlock() instanceof ThermoelectricGeneratorBlock))network.dirty=true;
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event)->{
            if(event.getLevel() instanceof ServerLevel world)LEVELS.remove(world);
        });
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if(event.getLevel() instanceof ServerLevel level){
                var network=LEVELS.get(level);
                if(network!=null)network.tick(level);
            }
        });
    }

    static void add(ServerLevel world,GeneratorNode node){
        var network=LEVELS.computeIfAbsent(world,w->new GeneratorNetwork());
        network.generators.put(node.getBlockPos(),node);
        network.dirty=true;
    }

    static void remove(ServerLevel world,GeneratorNode node){
        var network=LEVELS.get(world);
        if(network!=null && network.generators.remove(node.getBlockPos(),node)){
            network.dirty=true;
            if(network.generators.isEmpty())LEVELS.remove(world);
        }
    }

    private void tick(ServerLevel world){
        if(dirty || world.getGameTime()%20==0)build(world);
        for(var link:links){
            double flow=(link.first.temperature-link.second.temperature)*link.conductance;
            link.first.delta-=flow;
            link.second.delta+=flow;
        }
        for(var boundary:boundaries){
            if(boundary.temperature==Thermoelectric.LAVA && !lava(world,boundary.contact))continue;
            boundary.cell.delta+=(boundary.temperature-boundary.cell.temperature)*boundary.conductance;
        }
        cells.values().forEach(Cell::step);
        for(var node:List.copyOf(generators.values())){
            if(node.isRemoved() || !LoadedWorld.loaded(world,node.getBlockPos()))continue;
            node.heated=node.sources.stream().anyMatch(pos->lava(world,pos));
            node.hot.step();
            node.cold.step();
            node.run(world);
        }
    }

    private void build(ServerLevel world){
        dirty=false;
        var previous=cells;
        cells=new HashMap<>();
        links.clear();
        boundaries.clear();
        watched.clear();
        for(var node:generators.values()){
            var pos=node.getBlockPos();
            link(node.hot,node.cold,Thermoelectric.INTERNAL);
            var bottom=pos.below();
            node.sources.clear();
            follow(world,previous,node.hot,bottom,Direction.DOWN,node.sources);
            for(var face:ThermoelectricGeneratorBlock.coolingFaces(node.front()))
                follow(world,previous,node.cold,pos.relative(face),face,null);
        }
    }

    private void follow(ServerLevel world,Map<BlockPos,Cell> previous,Cell surface,BlockPos start,Direction direction,Set<BlockPos> sources){
        boolean heating=sources!=null;
        watched.add(start);
        if(!LoadedWorld.loaded(world,start))return;
        var state=world.getBlockState(start);
        if(heating && state.getFluidState().is(FluidTags.LAVA)){
            boundaries.add(new Boundary(surface,start,Thermoelectric.LAVA,Thermoelectric.HOT_CONTACT));
            sources.add(start);
            return;
        }
        if(!heating && air(world,start)){
            boundaries.add(new Boundary(surface,start,Thermoelectric.AIR,Thermoelectric.AIR_FACE));
            return;
        }
        if(HardwareBlocks.part(state)!=Part.THERMAL_CONDUCTOR){
            if(!heating)cool(world,previous,surface,start,direction);
            return;
        }
        link(surface,cell(previous,start),heating?Thermoelectric.HOT_CONTACT:Thermoelectric.COLD_CONTACT);
        var seen=new HashSet<BlockPos>();
        var pending=new ArrayDeque<BlockPos>();
        seen.add(start);
        pending.add(start);
        while(!pending.isEmpty()){
            var pos=pending.remove();
            var conductor=cell(previous,pos);
            for(var side:Direction.values()){
                var next=pos.relative(side);
                watched.add(next);
                if(!LoadedWorld.loaded(world,next))continue;
                var adjacent=world.getBlockState(next);
                if(HardwareBlocks.part(adjacent)==Part.THERMAL_CONDUCTOR){
                    if(seen.contains(next) || seen.size()<MAX_CONDUCTORS){
                        link(conductor,cell(previous,next),Thermoelectric.CONDUCTOR);
                        if(seen.add(next))pending.add(next);
                    }
                }else if(heating && adjacent.getFluidState().is(FluidTags.LAVA)){
                    boundaries.add(new Boundary(conductor,next,Thermoelectric.LAVA,Thermoelectric.HOT_CONTACT));
                    sources.add(next);
                }else if(!heating){
                    if(air(world,next))boundaries.add(new Boundary(conductor,next,Thermoelectric.AIR,Thermoelectric.AIR_FACE));
                    else cool(world,previous,conductor,next,side);
                }
            }
        }
    }

    private void cool(ServerLevel world,Map<BlockPos,Cell> previous,Cell surface,BlockPos pos,Direction direction){
        var state=world.getBlockState(pos);
        if(state.getBlock() instanceof SupplyBlock.CoolingFin){
            watched.add(pos.relative(direction));
            if(state.getValue(BlockStateProperties.FACING)!=direction || !air(world,pos.relative(direction)))return;
            var fin=cell(previous,pos);
            link(surface,fin,Thermoelectric.COLD_CONTACT);
            boundaries.add(new Boundary(fin,pos.relative(direction),Thermoelectric.AIR,Thermoelectric.FIN_FACE));
            return;
        }
        double rejection=state.is(Blocks.BLUE_ICE)?Thermoelectric.BLUE_FACE:
                state.is(Blocks.PACKED_ICE)?Thermoelectric.PACKED_FACE:state.is(Blocks.ICE)?Thermoelectric.ICE_FACE:0;
        if(rejection==0)return;
        var ice=cell(previous,pos);
        link(surface,ice,Thermoelectric.COLD_CONTACT);
        for(var face:Direction.values()){
            var contact=pos.relative(face);
            watched.add(contact);
            if(air(world,contact))boundaries.add(new Boundary(ice,contact,0,rejection/5));
        }
    }

    private static boolean air(ServerLevel world,BlockPos pos){
        return LoadedWorld.loaded(world,pos) && world.getFluidState(pos).isEmpty()
                && world.getBlockState(pos).getCollisionShape(world,pos).isEmpty();
    }

    private static boolean lava(ServerLevel world,BlockPos pos){
        return LoadedWorld.loaded(world,pos) && world.getFluidState(pos).is(FluidTags.LAVA);
    }

    private Cell cell(Map<BlockPos,Cell> previous,BlockPos pos){
        return cells.computeIfAbsent(pos,p->previous.getOrDefault(p,new Cell()));
    }

    private void link(Cell first,Cell second,double conductance){
        var link=new Link(first,second,conductance);
        if(!links.contains(new Link(second,first,conductance)))links.add(link);
    }

    static final class Cell{
        double temperature=Thermoelectric.AIR,delta;
        void step(){
            temperature+=delta/Thermoelectric.NODE_MASS;
            delta=0;
        }
    }
    private record Link(Cell first,Cell second,double conductance){}
    private record Boundary(Cell cell,BlockPos contact,double temperature,double conductance){}
}
