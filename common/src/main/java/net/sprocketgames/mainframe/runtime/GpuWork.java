package net.sprocketgames.mainframe.runtime;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.*;
import net.sprocketgames.mainframe.core.GpuScheduler.*;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.manufacturing.MachineEntity;

/** Server-side handoff between GPU request producers, the allocator and the physical cards. */
public final class GpuWork {
    public enum State { GRANTED, CARD, PROCESSOR, CAPACITY, MEMORY, THERMAL, POWER, BLOCKED }
    public record Result(Card card,Work granted,Work paid,State state) {}
    private record Pending(Request request,BooleanSupplier ready,Consumer<Result> complete) {}
    private static final WorkloadScheduler.Job SIMULATION=new WorkloadScheduler.Job(WorkloadScheduler.Service.SIMULATION,"Synthesis");
    private final GpuScheduler scheduler=new GpuScheduler();
    private final Map<Key,Pending> pending=new LinkedHashMap<>();
    private final int[] counts=new int[Kind.values().length];
    private long collected=Long.MIN_VALUE;
    private boolean active;

    /** Submit synthesis before the host dispatches this tick. Recheck inputs before spending FE. */
    public boolean synthesis(AdvancedNetwork network,MachineEntity machine,String route,HardwareSurvey.Pos pinned,
                              int priority,int cap,int vram,int demand,BooleanSupplier ready,Consumer<Result> complete){
        if(network.cpu()==null || route.isEmpty() || route.length()>256 || !network.online()
                || network.machine(machine.deviceId(),machine.ownerId())!=machine || !ready.getAsBoolean())return false;
        var key=new Key(Kind.SIMULATION,machine.deviceId()+"/"+route);
        return submit(network,new Request(key,pinned,priority,cap,vram,demand),()->network.online()
                && network.machine(machine.deviceId(),machine.ownerId())==machine && ready.getAsBoolean(),complete);
    }

    public boolean mining(AdvancedNetwork network,Request request,BooleanSupplier ready,Consumer<Result> complete){
        if(request.key().kind()!=Kind.MINING)return false;
        return submit(network,request,ready,complete);
    }

    private boolean submit(AdvancedNetwork network,Request request,BooleanSupplier ready,Consumer<Result> complete){
        long tick=((ServerLevel)network.cpu().getLevel()).getServer().getTickCount();
        if(collected!=tick){pending.clear();Arrays.fill(counts,0);collected=tick;}
        int kind=request.key().kind().ordinal();
        if(counts[kind]>=GpuScheduler.MAX_REQUESTS_PER_KIND
                || pending.putIfAbsent(request.key(),new Pending(request,ready,complete))!=null)return false;
        counts[kind]++;
        return true;
    }

    void dispatch(AdvancedNetwork network,long now){
        var cpu=network.cpu();
        var world=(ServerLevel)cpu.getLevel();
        long tick=world.getServer().getTickCount();
        if(!active && (collected!=tick || pending.isEmpty()))return;
        boolean online=PowerSystem.canRun(world,cpu.getBlockPos());
        var devices=new HashMap<HardwareSurvey.Pos,GraphicsNode>();
        var cards=new ArrayList<Card>();
        var requests=new ArrayList<Request>();
        if(collected==tick && online){
            for(var entry:pending.values()){
                if(entry.ready().getAsBoolean())requests.add(entry.request());
                else entry.complete().accept(new Result(null,Work.ZERO,Work.ZERO,State.BLOCKED));
            }
            if(!requests.isEmpty())for(var pos:cpu.formation().graphicsControllers().keySet()){
                var node=GraphicsNode.at(world,pos);
                if(node==null || node.shape()==null || !node.shape().valid() || !node.permitted(cpu.ownerId()))continue;
                var shape=node.shape();
                devices.put(pos,node);
                cards.add(new Card(pos,shape.vram(),shape.ratedOrdinary(),shape.ratedMatrix(),node.effectiveOrdinary(),node.effectiveMatrix()));
            }
        }else if(collected==tick){
            for(var entry:pending.values())entry.complete().accept(new Result(null,Work.ZERO,Work.ZERO,State.POWER));
        }
        var plan=scheduler.plan(now,cards,requests);
        active=!requests.isEmpty();
        int simulationPaid=0,simulationEnergy=0;
        WorkloadScheduler.Wait simulationState=WorkloadScheduler.Wait.TURN;
        boolean simulationRequested=requests.stream().anyMatch(request->request.key().kind()==Kind.SIMULATION);
        for(var request:requests){
            var wait=plan.waiting().get(request.key());
            if(wait==null)continue;
            pending.get(request.key()).complete().accept(new Result(null,Work.ZERO,Work.ZERO,State.valueOf(wait.name())));
            if(request.key().kind()==Kind.SIMULATION && wait==GpuScheduler.Wait.THERMAL)
                simulationState=WorkloadScheduler.Wait.THERMAL;
        }
        for(var grant:plan.grants()){
            var request=grant.request();
            var entry=pending.get(request.key());
            var card=grant.card();
            var node=devices.get(card.pos());
            if(!entry.ready().getAsBoolean() || node.isRemoved() || !node.permitted(cpu.ownerId())){
                scheduler.release(request.key());
                entry.complete().accept(new Result(null,Work.ZERO,Work.ZERO,State.BLOCKED));
                continue;
            }
            var kind=request.key().kind();
            var work=grant.work();
            var paid=PowerSystem.requestGpuWork(cpu,card.pos(),kind,work);
            boolean powered=paid.units()>0 || work.units()==0;
            if(!powered)scheduler.release(request.key());
            else if(request.vram()>0)node.reserveMiningMemory(tick,request.vram());
            entry.complete().accept(new Result(card,work,paid,powered?State.GRANTED:State.POWER));
            if(kind==Kind.SIMULATION){
                simulationPaid+=paid.units();
                simulationEnergy+=paid.energyQuarters();
                if(!powered)simulationState=WorkloadScheduler.Wait.POWER;
            }
        }
        pending.clear();
        if(simulationPaid>0)network.workloads().gpuWork(SIMULATION,simulationEnergy,now);
        else if(simulationRequested)network.workloads().waiting(SIMULATION,simulationState);
        else network.workloads().forget(SIMULATION);
    }
}
