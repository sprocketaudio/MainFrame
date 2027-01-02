package net.sprocketgames.mainframe.hardware.display;

import static net.sprocketgames.mainframe.core.ComputingResources.memory;
import static net.sprocketgames.mainframe.core.ComputingResources.gpu;
import net.sprocketgames.mainframe.hardware.HardwareReadout;
import net.minecraft.ChatFormatting;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.HardwareSurvey.*;
import net.sprocketgames.mainframe.hardware.*;
import net.sprocketgames.mainframe.hardware.power.*;
import net.sprocketgames.mainframe.runtime.*;

/** Controller-local heat and VRAM. Only topology changes enqueue a structure survey. */
public class GraphicsNode extends BlockEntity {
    public static final class Output extends HardwarePanels.Framed {
        public Output(Properties properties){super(properties);}
        public static boolean joined(BlockState state){return state.getValue(HardwarePanels.JOINS)!=0;}
        public static Component description(BlockState state){
            return Component.translatable(state.getValue(HardwarePanels.JOINS)==0
                    ? "mainframe.gpu.output_unformed" : "mainframe.gpu.output_formed");
        }
    }
    public static final class Controller extends HardwarePanels.Framed implements EntityBlock {
        public Controller(Properties p){super(p);}
        @Override public BlockEntity newBlockEntity(BlockPos p,BlockState state){return new NativeGraphicsNode(p,state);}
    }
    private record Chunk(ServerLevel level,int x,int z){}
    private static final Map<Chunk,Set<GraphicsNode>> watchers=new HashMap<>();
    private static final LinkedHashSet<GraphicsNode> pending=new LinkedHashSet<>();
    private static final Set<GraphicsNode> thermalCards=new LinkedHashSet<>();
    private final Map<Chunk,BlockPos> chunks=new HashMap<>();
    private final Set<BlockPos> observed=new HashSet<>();
    private final HardwarePanels panels=new HardwarePanels();
    private GraphicsCard card;
    private CpuThermals thermal;
    private java.util.List<Pos> snowPositions = java.util.List.of();
    private static GraphicsNode[] snowCards;
    private boolean tripped,dirtyHeat,previousTrip,previousThermalLimit;
    private int used,reserved,dispatchCapacity,previousWork,previousCapacity,previousReserved;
    private int ordinaryUsed,matrixUsed,miningUsed,miningReserved,gpuFe;
    private boolean powerLimited,previousPowerLimited;
    private int previousMining,previousMiningReserved,previousGpuFe;
    private long budgetTick=Long.MIN_VALUE;
    GraphicsNode(BlockPos p,BlockState state){super(DisplayRegistration.CARDS.get(),p,state);}
    private static BlockPos block(Pos p){return new BlockPos(p.x(),p.y(),p.z());}
    private Pos root(){return new Pos(worldPosition.getX(),worldPosition.getY(),worldPosition.getZ());}
    public GraphicsCard shape(){return card;}
    @Override public void onLoad(){super.onLoad();if(level instanceof ServerLevel)pending.add(this);}
    @Override public void setRemoved(){
        if(level instanceof ServerLevel){invalidate();pending.remove(this);unsubscribe();}
        super.setRemoved();
    }
    private void unsubscribe(){
        for(Chunk key:chunks.keySet()){
            var nodes=watchers.get(key);
            if(nodes!=null){nodes.remove(this);if(nodes.isEmpty())watchers.remove(key);}
        }
        observed.clear();chunks.clear();
    }
    private void invalidate(){
        if(thermal!=null && level instanceof ServerLevel world)ReservoirNetwork.graphicsChanged(world);
        if(thermal!=null && used>0){thermal.tickGraphics(ordinaryUsed,matrixUsed);used=0;dirtyHeat=true;}
        saveHeat();if (thermalCards.remove(this)) snowCards = null;panels.clear();card=null;thermal=null;
        used=reserved=dispatchCapacity=previousWork=previousCapacity=previousReserved=0;
        ordinaryUsed=matrixUsed=miningUsed=miningReserved=gpuFe=previousMining=previousMiningReserved=previousGpuFe=0;
        budgetTick=Long.MIN_VALUE;
        previousTrip=previousThermalLimit=powerLimited=previousPowerLimited=false;
    }
    void saveHeat(){
        if(thermal==null || !dirtyHeat)return;
        getPersistentData().putIntArray("gpuHeat",thermal.cardHeat(root()));
        if(tripped)getPersistentData().putBoolean("gpuTrip",true);else getPersistentData().remove("gpuTrip");
    }
    private void survey(ServerLevel world){
        unsubscribe();
        ReservoirNetwork.graphicsChanged(world);
        var cache=new HashMap<Pos,Cell>();
        card=GraphicsCard.survey(root(),p->cache.computeIfAbsent(p,point->{
            BlockPos pos=block(point);observed.add(pos);
            var key=new Chunk(world,pos.getX()>>4,pos.getZ()>>4);
            if(chunks.putIfAbsent(key,pos)==null)watchers.computeIfAbsent(key,k->new HashSet<>()).add(this);
            if(!LoadedWorld.loaded(world,pos))return new Cell(Part.INACCESSIBLE);
            BlockState state=world.getBlockState(pos);
            int face=state.hasProperty(BlockStateProperties.FACING)?state.getValue(BlockStateProperties.FACING).ordinal():-1;
            return new Cell(HardwareBlocks.part(state),0,face,0,state.isAir());
        }),p->SupplyNetwork.previous(world,p));
        if(!card.valid())return;
        panels.form(world,card.parts(),HardwarePanels.GRAPHICS);
        if(card.layout()==null)return;
        var balance=NetworkConfig.thermals();
        thermal=new CpuThermals(card.layout(),balance.ambient(),balance);
        thermal.restoreCard(root(),DisplayRegistration.heat(this));
        tripped=getPersistentData().contains("gpuTrip");
        snowPositions = net.sprocketgames.mainframe.core.SnowSweep.ordered(card.parts().keySet());
        dirtyHeat=false;
        if (thermalCards.add(this)) snowCards = null;
    }
    public static GraphicsNode integrated(ServerLevel world,BlockPos pos,GraphicsCard shape){
        var node=new GraphicsNode(pos,DisplayRegistration.GRAPHICS.get().defaultBlockState());
        node.setLevel(world);
        node.card=shape;
        node.thermal=new CpuThermals(shape.layout(),20,net.sprocketgames.mainframe.runtime.NetworkConfig.thermals());
        return node;
    }
    public void step(long tick){
        if(budgetTick==tick)return;
        previousWork=used;
        previousReserved=reserved;
        previousMining=miningUsed;
        previousMiningReserved=miningReserved;
        previousGpuFe=gpuFe;
        previousPowerLimited=powerLimited;
        powerLimited=false;
        previousCapacity=used>0?dispatchCapacity:effective();
        previousTrip=tripped;
        previousThermalLimit=tripped || thermal.hottest()>PowerSystem.THROTTLE_START && previousCapacity<card.rated();
        thermal.tickGraphics(ordinaryUsed,matrixUsed);
        double heat=thermal.hottest();
        tripped=tripped?heat>PowerSystem.RESTART_TEMPERATURE:heat>=PowerSystem.CRITICAL_TEMPERATURE;
        if(used>0 || heat!=NetworkConfig.thermals().ambient() || dirtyHeat){
            dirtyHeat=true;setChanged();
        }
        budgetTick=tick;used=reserved=ordinaryUsed=matrixUsed=miningUsed=miningReserved=gpuFe=0;
    }
    public boolean permitted(UUID actor){
        if(!(level instanceof ServerLevel world) || !AccessPolicy.allowed(world,worldPosition,actor))return false;
        for(var p:chunks.values())if(!AccessPolicy.allowed(world,p,actor))return false;
        return true;
    }
    public int effective(){return effectiveOrdinary()+effectiveMatrix();}
    public int effectiveOrdinary(){return clock(card==null?0:card.ratedOrdinary());}
    public int effectiveMatrix(){return clock(card==null?0:card.ratedMatrix());}
    private int clock(int rated){
        if(thermal==null || tripped)return 0;
        double available=(PowerSystem.CRITICAL_TEMPERATURE-thermal.hottest())/(PowerSystem.CRITICAL_TEMPERATURE-PowerSystem.THROTTLE_START);
        return (int)(rated*Math.clamp(available,0,1));
    }
    public GpuScheduler.Work dispatch(long tick,GpuScheduler.Kind kind,GpuScheduler.Work grant,PowerSystem.GpuSupply supply){
        if(thermal==null || grant.units()<=0)return GpuScheduler.Work.ZERO;
        step(tick);
        int wantedMatrix=Math.clamp(grant.matrix(),0,Math.max(0,effectiveMatrix()-matrixUsed));
        int wantedOrdinary=Math.clamp(grant.ordinary(),0,Math.max(0,effectiveOrdinary()-ordinaryUsed));
        var matrix=supply.draw(wantedMatrix,GraphicsCard.Processor.MATRIX.energyQuarters());
        var ordinary=supply.draw(wantedOrdinary,GraphicsCard.Processor.STANDARD.energyQuarters());
        var paid=new GpuScheduler.Work(ordinary.units(),matrix.units());
        // Only unpaid work after thermal and scheduler admission is a power limit.
        powerLimited|=paid.units()<wantedMatrix+wantedOrdinary;
        gpuFe+=ordinary.fe()+matrix.fe();
        if(paid.units()>0){
            dispatchCapacity=effective();used+=paid.units();ordinaryUsed+=paid.ordinary();matrixUsed+=paid.matrix();
            if(kind==GpuScheduler.Kind.MINING)miningUsed+=paid.units();
            dirtyHeat=true;setChanged();
        }
        return paid;
    }
    public void reserveMiningMemory(long tick,int amount){
        if(thermal==null)return;
        step(tick);
        int admitted=Math.clamp(amount,0,card.vram()-reserved);
        reserved+=admitted;
        miningReserved+=admitted;
    }
    public record Reading(String name,int x,int y,int z,int width,int height,int depth,int processors,int memory,int rated,int vram,
                          int effective,int used,int reservedMb,boolean online,boolean trip,double average,double hottest,double passive,
                          int circuits,int flow,double active,double generated,double inlet,double outlet,boolean thermalLimited,
                          int matrixProcessors,int miningWork,int miningVram,int powerFe,boolean powerLimited) {
        public boolean hasCompute(){return processors+matrixProcessors>0;}
        public long throttling() {
            return !thermalLimited || rated<=0 ? 0 : Math.round(100d*(rated-effective)/rated);
        }
    }
    public Reading reading(CpuEntity cpu){
        boolean online=cpu!=null && PowerSystem.canRun((ServerLevel)level,cpu.getBlockPos());
        var loop=cpu==null?null:ReservoirNetwork.circulation(cpu,root());
        var heat=thermal==null?null:thermal.reading();
        String name=cpu==null?"":net.sprocketgames.mainframe.hardware.AssemblyIdentity.name(cpu,"graphics",getBlockPos());
        return new Reading(name,root().x(),root().y(),root().z(),card.max().x()-card.min().x()+1,
                card.max().y()-card.min().y()+1,card.max().z()-card.min().z()+1,card.processors(),card.memory(),
                card.rated(),card.vram(),online?previousCapacity:0,online?previousWork:0,online?previousReserved:0,online,previousTrip,
                heat==null?0:heat.average(),heat==null?0:heat.hottest(),
                heat==null?0:heat.passiveHeat(),loop==null?0:loop.circuits(),loop==null?0:loop.flow(),loop==null?0:loop.transferred(),
                heat==null?0:heat.generatedHeat(),loop==null || loop.flow()==0?0:loop.inlet(),loop==null || loop.flow()==0?0:loop.outlet(),
                online && previousThermalLimit,card.matrixProcessors(),online?previousMining:0,
                online?previousMiningReserved:0,online?previousGpuFe:0,online && previousPowerLimited);
    }
    public boolean canInspect(UUID actor){
        return permitted(actor) && CpuLifecycle.mayInspectModule((ServerLevel)level,root(),Category.GRAPHICS,actor);
    }
    public int[] inspect(UUID actor){
        if(card==null || !canInspect(actor))return new int[0];
        if(!card.valid()){var f=card.fault();return new int[]{f.reason().ordinal(),f.position().x(),f.position().y(),f.position().z()};}
        var r=reading(CpuLifecycle.graphicsHost((ServerLevel)level,root(),actor));
        return new int[]{r.width,r.height,r.depth,r.processors,r.memory,r.rated,r.vram,r.online?1:0,r.effective,r.used,
                (int)Math.round(r.hottest*10),r.trip?1:0,r.flow,(int)Math.round(r.passive*10),(int)Math.round(r.active*10),
                card.displayOutputs().size(),card.displaySlots(),r.reservedMb,r.matrixProcessors,r.powerFe};
    }
    public static void describe(int[] values,java.util.function.Consumer<Component> line){
        if(values.length==4){
            if(values[0]>=0 && values[0]<Status.values().length)line.accept(HardwareReadout.status("mainframe.hardware."+
                    Status.values()[values[0]].name().toLowerCase(Locale.ROOT),ChatFormatting.RED,values[1],values[2],values[3]));
        }else if(values.length==20){
            line.accept(HardwareReadout.detail("mainframe.gpu.shape",values[0],values[1],values[2],values[3],values[4]));
            if(values[18]>0)line.accept(HardwareReadout.detail("mainframe.gpu.matrix",values[18]));
            line.accept(HardwareReadout.detail("mainframe.gpu.rated",gpu(values[5]),memory(values[6])));
            line.accept(HardwareReadout.detail("mainframe.gpu.outputs",values[15],values[16]));
            if(values[3]+values[18]>0){
                if(values[7]!=0) {
                    line.accept(HardwareReadout.detail("mainframe.gpu.work",gpu(values[9]),gpu(values[8]),values[19]));
                    line.accept(HardwareReadout.detail("mainframe.diagnostics.gpu_vram",memory(values[17]),memory(values[6])));
                }
                if(values[7]!=0 || values[11]!=0){
                    line.accept(HardwareReadout.detail("mainframe.jade.temperature",String.format(Locale.ROOT,"%.1f",values[10]/10d)));
                    line.accept(HardwareReadout.detail("mainframe.diagnostics.gpu_cooling",
                            String.format(Locale.ROOT,"%.1f",values[13]/10d),
                            String.format(Locale.ROOT,"%.1f",values[14]/10d),values[12]));
                }
            }
        }
    }
    public CpuThermals coolantThermals(){
        return thermal;
    }
    public static GraphicsNode at(ServerLevel level,Pos p){
        var host=LoadedWorld.blockEntity(level,block(p));
        if(host instanceof CpuEntity cpu && cpu.advanced()!=null)return cpu.advanced().graphics();
        return host instanceof GraphicsNode n?n:null;
    }
    public static void changed(ServerLevel level,BlockPos pos,BlockState before,BlockState after){
        if(before.getBlock()==after.getBlock() && (!before.hasProperty(BlockStateProperties.FACING)
                || before.getValue(BlockStateProperties.FACING)==after.getValue(BlockStateProperties.FACING)))return;
        var group=watchers.get(new Chunk(level,pos.getX()>>4,pos.getZ()>>4));
        if(group!=null)for(var node:List.copyOf(group))if(node.observed.contains(pos))queue(node);
    }
    private static void queue(GraphicsNode node){
        if(pending.add(node))node.invalidate();
    }
    private static void chunk(ChunkEvent event){
        if(event.getLevel() instanceof ServerLevel world){
            var pos=event.getChunk().getPos();
            var nodes=watchers.get(new Chunk(world,pos.getMinBlockX()>>4,pos.getMinBlockZ()>>4));
            if(nodes!=null)for(var n:List.copyOf(nodes))queue(n);
        }
    }
    private void clearResidualSnow() {
        var current = thermal;
        double minimum = net.sprocketgames.mainframe.core.SnowSweep.MELT_TEMPERATURE;
        if (current == null || isRemoved() || !(level instanceof ServerLevel world)) return;
        net.sprocketgames.mainframe.hardware.SnowMelt.sweep(world, worldPosition, snowPositions,
                point -> current.warmAt(point, minimum)
                        && !net.sprocketgames.mainframe.hardware.CpuLifecycle.graphicsOnline(world, root()),
                () -> thermal == current && !isRemoved());
    }

    static void install(){
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e)->chunk(e));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload e)->chunk(e));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre e)->{
            for(int i=0;i<4 && !pending.isEmpty();i++){
                var n=pending.removeFirst();
                if(!n.isRemoved() && n.level instanceof ServerLevel w && LoadedWorld.loaded(w,n.worldPosition))n.survey(w);
            }
            long tick=e.getServer().getTickCount();
            for(var n:thermalCards)n.step(tick);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (!e.getServer().isRunning()) return;
            if (snowCards == null) snowCards = thermalCards.toArray(GraphicsNode[]::new);
            for (var node : snowCards) node.clearResidualSnow();
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{watchers.clear();pending.clear();thermalCards.clear();snowCards=null;});
    }
}
