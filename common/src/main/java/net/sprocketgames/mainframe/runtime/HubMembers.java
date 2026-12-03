package net.sprocketgames.mainframe.runtime;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.StarterRule;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.NetworkHardware;
import net.sprocketgames.mainframe.hardware.wiring.CableRoutes;

/** The top connection serves the network. Each other face can reach one member without another junction. */
public final class HubMembers {
    private record Group(List<ControlEndpoint> sensors,List<ControlEndpoint> actuators,boolean complete) {}
    private record Held(UUID controller, List<ControlEndpoint> outputs) {}
    private static final Map<CpuEntity,Held> HELD=new WeakHashMap<>();
    private HubMembers() {}
    private static Group collect(CpuEntity hub,UUID actor) {
        List<ControlEndpoint> sensors=new ArrayList<>(),actuators=new ArrayList<>();
        if (!(hub.getLevel() instanceof ServerLevel level) || NetworkHardware.kind(hub.getBlockState().getBlock())!=WiredNetwork.Node.HUB
                || !AccessPolicy.teammate(hub.ownerId(),actor) || !AccessPolicy.allowed(level,hub.getBlockPos(),actor))
            return new Group(sensors,actuators,false);
        Set<BlockPos> used=new HashSet<>();
        for(Direction direction:Direction.values()) {
            if(direction==Direction.UP)continue;
            int distance=0;
            var link=CableRoutes.link(level,hub.getBlockPos(),direction,actor,CableRoutes.Domain.NETWORK);
            while(link!=null) {
                var pos=link.destination();
                distance+=link.copperUnits();
                if(link.status()!=WiredNetwork.Status.READY || !LoadedWorld.loaded(level,pos) || distance>1024)
                    return new Group(sensors,actuators,false);
                var node=AdvancedNetwork.classify(level.getBlockState(pos));
                if(node==WiredNetwork.Node.EMPTY)break;
                if(!used.add(pos) || !AccessPolicy.allowed(level,pos,actor))return new Group(sensors,actuators,false);
                if(node==WiredNetwork.Node.SENSOR || node==WiredNetwork.Node.ACTUATOR) {
                    if(!(level.getBlockEntity(pos) instanceof ControlEndpoint endpoint) || !AccessPolicy.teammate(endpoint.ownerId(),actor)
                            || endpoint.links().pairedRadio())return new Group(sensors,actuators,false);
                    (node==WiredNetwork.Node.SENSOR?sensors:actuators).add(endpoint);break;
                }
                if(node!=WiredNetwork.Node.CABLE)return new Group(sensors,actuators,false);
                distance+=CableRoutes.fibre(level.getBlockState(pos))?1:8;
                CableRoutes.Link next=null;
                for(var side:Direction.values()) {
                    if(side.ordinal()==link.arrivalPort())continue;
                    var candidate=CableRoutes.link(level,pos,side,actor,CableRoutes.Domain.NETWORK);
                    if(candidate==null)continue;
                    var adjacent=candidate.destination();
                    if(candidate.status()!=WiredNetwork.Status.READY || !LoadedWorld.loaded(level,adjacent))return new Group(sensors,actuators,false);
                    if(AdvancedNetwork.classify(level.getBlockState(adjacent))==WiredNetwork.Node.EMPTY)continue;
                    if(next!=null)return new Group(sensors,actuators,false);
                    next=candidate;
                }
                link=next;
            }
        }
        return new Group(sensors,actuators,true);
    }
    public static List<UUID> inspectedMembers(CpuEntity hub,UUID actor,boolean sensors){
        var group=collect(hub,actor);
        if(!group.complete)return List.of();
        return (sensors?group.sensors:group.actuators).stream().map(ControlEndpoint::deviceId).toList();
    }
    public static Set<StarterRule.Input> inputs(CpuEntity hub,UUID actor) {
        var group=collect(hub,actor);
        if(!group.complete || group.sensors.isEmpty())return Set.of();
        var supported=EnumSet.allOf(StarterRule.Input.class);
        for(var sensor:group.sensors)supported.retainAll(sensor.measurements(actor));
        return supported;
    }
    static int extraWork(CpuEntity hub,UUID actor,boolean output) {
        var group=collect(hub,actor);
        return group.complete ? (output?group.actuators.size():group.sensors.size()) : 0;
    }
    public static StarterRule.Reading sample(CpuEntity hub,UUID actor,StarterRule.Input input) {
        return sample(hub,actor,input,"");
    }
    public static StarterRule.Reading sample(CpuEntity hub,UUID actor,StarterRule.Input input,String resource) {
        return sample(hub, actor, input, resource, sensor -> sensor.readMeasurement(actor,input,resource));
    }
    static StarterRule.Reading sample(CpuEntity hub,UUID actor,StarterRule.Input input,String resource,
                                      java.util.function.Function<ControlEndpoint,StarterRule.Reading> read) {
        var group=collect(hub,actor);
        if(!group.complete || group.sensors.isEmpty())return StarterRule.Reading.missing();
        long stored=0,capacity=0,value=0,tick=Long.MAX_VALUE;
        for(var sensor:group.sensors) {
            var r=read.apply(sensor);
            if(r==null)return null;
            if(!r.available())return StarterRule.Reading.missing();
            try {
                if(input.percentage()) {
                    stored=Math.addExact(stored,r.stored());
                    capacity=Math.addExact(capacity,r.capacity());
                } else value=switch(input) {
                    case REDSTONE_INPUT, PLAYER_NEARBY, CPU_TEMPERATURE, COOLANT_TEMPERATURE, CREATE_RPM -> Math.max(value,r.value());
                    default -> Math.addExact(value,r.value());
                };
            } catch(ArithmeticException overflow) {return StarterRule.Reading.missing();}
            tick=Math.min(tick,r.sampledAt());
        }
        return input.percentage()?StarterRule.Reading.storage(input,stored,capacity,tick):StarterRule.Reading.of(value,tick);
    }
    public static int profileSupport(CpuEntity hub,UUID actor) {
        var group=collect(hub,actor);
        return group.complete ? group.actuators.stream().mapToInt(a->a.profileSupport(actor)).min().orElse(0) : 0;
    }
    public static boolean canAct(CpuEntity hub,UUID actor) {
        var group=collect(hub,actor);
        return group.complete && !group.actuators.isEmpty() && group.actuators.stream().allMatch(a->a.canAct(actor));
    }
    public static boolean command(CpuEntity hub,UUID actor,UUID controller,boolean on) {
        return command(hub,actor,controller,on,null);
    }
    public static boolean command(CpuEntity hub,UUID actor,UUID controller,boolean on,net.sprocketgames.mainframe.core.TransferProfile profile) {
        return command(hub,actor,controller,on,profile,false);
    }
    public static boolean command(CpuEntity hub,UUID actor,UUID controller,boolean on,net.sprocketgames.mainframe.core.TransferProfile profile,boolean manual) {
        var group=collect(hub,actor);
        if(!group.complete || group.actuators.isEmpty() || group.actuators.stream().anyMatch(a -> !a.canAct(actor)
                || profile!=null && a.profileSupport(actor)<(profile.mode()==net.sprocketgames.mainframe.core.TransferProfile.Mode.ANY?1:2))) {release(hub,controller);return false;}
        var previous=HELD.get(hub);
        if(previous!=null && (!previous.controller.equals(controller) || !previous.outputs.equals(group.actuators)))
            release(hub,previous.controller);
        HELD.put(hub,new Held(controller,List.copyOf(group.actuators)));
        for(var actuator:group.actuators) if(!(manual?actuator.manualOutput(actor,controller,on):actuator.controlProfile(actor,controller,on,profile))) {release(hub,controller);return false;}
        return true;
    }
    public static void release(CpuEntity hub,UUID controller) {
        var held=HELD.get(hub);
        if(held!=null && held.controller.equals(controller)) {
            HELD.remove(hub);for(var output:held.outputs)output.releaseOutput(controller);
        }
    }
    public static void unload(CpuEntity hub) {var held=HELD.get(hub);if(held!=null)release(hub,held.controller);}
}
