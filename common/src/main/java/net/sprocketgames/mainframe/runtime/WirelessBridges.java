package net.sprocketgames.mainframe.runtime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.NetworkHardware;
import net.sprocketgames.mainframe.core.DeviceLinks;
import net.sprocketgames.mainframe.core.BridgeTopology;
import net.sprocketgames.mainframe.core.BridgeTopology.Channel;
import net.sprocketgames.mainframe.core.BridgeTopology.ChannelMembers;
import net.sprocketgames.mainframe.core.BridgeTopology.State;

/** Only loaded bridges with explicitly configured frequencies participate. */
public final class WirelessBridges {
    private static final Map<Channel<ServerLevel>,ChannelMembers<CpuEntity>> CHANNELS=new HashMap<>();
    private static final Map<CpuEntity,Channel<ServerLevel>> REGISTERED=new IdentityHashMap<>();
    private record Match(State state,CpuEntity peer){}
    public record View(UUID id,String name,int frequency,String status,String peer,double distance){}

    public static boolean isBridge(CpuEntity device){
        return NetworkHardware.kind(device.getBlockState().getBlock())==WiredNetwork.Node.BRIDGE;
    }
    public static boolean accessible(CpuEntity bridge,UUID actor){
        return !bridge.isRemoved() && isBridge(bridge) && bridge.getLevel() instanceof ServerLevel level
                && LoadedWorld.blockEntity(level,bridge.getBlockPos())==bridge && AccessPolicy.allowed(level,bridge.getBlockPos(),actor)
                && AccessPolicy.canUse(bridge.ownerId(),actor);
    }
    public static void loaded(CpuEntity bridge){
        if(!(bridge.getLevel() instanceof ServerLevel level) || bridge.ownerId()==null)return;
        if(bridge.bridgeFrequency()==0){
            restorePair(level,bridge);
            if(bridge.bridgeFrequency()==0)return;
        }
        var channel=new Channel<>(level,bridge.ownerId(),bridge.bridgeFrequency());
        if(channel.equals(REGISTERED.get(bridge)))return;
        unloaded(bridge);
        REGISTERED.put(bridge,channel);
        var p=bridge.getBlockPos();
        CHANNELS.computeIfAbsent(channel,k->new ChannelMembers<>()).add(bridge,p.getX(),p.getY(),p.getZ());
    }
    private static void restorePair(ServerLevel level,CpuEntity bridge){
        // Both old endpoints must still explicitly identify one another. Never infer a mate from proximity.
        var previous=bridge.links().all();
        if(previous.size()!=1)return;
        var ref=previous.iterator().next();
        if(ref.kind()!=DeviceLinks.Kind.BRIDGE)return;
        var partner=RadioLinks.resolve(level.getServer(),ref);
        if(partner==null || partner.level()!=level || !(partner.device() instanceof CpuEntity far) || !isBridge(far)
                || far==bridge || !bridge.ownerId().equals(far.ownerId()) || far.bridgeFrequency()!=0
                || bridge.getBlockPos().distSqr(far.getBlockPos())>BridgeTopology.RANGE*(double)BridgeTopology.RANGE)return;
        var reciprocal=far.links().all();
        if(reciprocal.size()!=1)return;
        var back=reciprocal.iterator().next();
        if(back.kind()!=ref.kind() || !back.dimension().equals(ref.dimension()) || back.pos()!=bridge.getBlockPos().asLong()
                || !back.device().equals(bridge.deviceId()))return;
        int frequency=BridgeTopology.freeFrequency(bridge.deviceId().hashCode()^far.deviceId().hashCode(),
                candidate->CHANNELS.containsKey(new Channel<>(level,bridge.ownerId(),candidate)));
        if(frequency==0)return;
        bridge.links().remove(far.deviceId());
        far.links().remove(bridge.deviceId());
        bridge.bridgeSettings(bridge.bridgeLabel(),frequency);
        far.bridgeSettings(far.bridgeLabel(),frequency);
        loaded(far);
    }
    public static void unloaded(CpuEntity bridge){
        if(!(bridge.getLevel() instanceof ServerLevel))return;
        var channel=REGISTERED.remove(bridge);
        if(channel!=null){
            var endpoints=CHANNELS.get(channel);
            endpoints.remove(bridge);
            if(endpoints.empty())CHANNELS.remove(channel);
        }
    }
    static void stop(){REGISTERED.clear();CHANNELS.clear();}
    public static String name(CpuEntity bridge){
        return bridge.bridgeLabel().isBlank()?Component.translatable("block.mainframe.wireless_bridge").getString()+" "+bridge.bridgeNumber():bridge.bridgeLabel();
    }
    public static boolean configure(CpuEntity bridge,UUID actor,int frequency,String name){
        if(!accessible(bridge,actor) || !BridgeTopology.acceptsFrequency(bridge.bridgeFrequency(),frequency)
                || name.length()>40 || name.codePoints().anyMatch(Character::isISOControl))return false;
        String label=name.strip().equals(name(bridge))?bridge.bridgeLabel():name.strip();
        unloaded(bridge);
        bridge.links().clear();
        bridge.bridgeSettings(label,frequency);
        loaded(bridge);
        return true;
    }
    private static Match match(CpuEntity bridge,UUID actor){
        if(bridge.bridgeFrequency()==0)return new Match(State.UNCONFIGURED,null);
        if(!accessible(bridge,actor))return new Match(State.DENIED,null);
        var channel=REGISTERED.get(bridge);
        var group=CHANNELS.get(channel);
        if(group==null)return new Match(State.WAITING,null);
        var local=group.match(bridge);
        if(local.peer()!=null && !accessible(local.peer(),actor))return new Match(State.DENIED,null);
        return new Match(local.state(),local.peer());
    }
    static CpuEntity peer(CpuEntity bridge,UUID actor){return match(bridge,actor).peer;}
    private static BridgeTopology.Segment<BlockPos> segment(ServerLevel level,BlockPos bridge,UUID actor,int[] budget){
        // For topology inspection a computer is counted as a leaf. The regular discovery still rejects a second host.
        var access=new StarterNetwork(level,bridge,actor,s->{
            var type=AdvancedNetwork.classify(s);
            return type==WiredNetwork.Node.COMPUTER?WiredNetwork.Node.ROUTER:type;
        });
        var graph=WiredNetwork.discover(bridge.asLong(),access,Math.min(budget[0],16384));
        budget[0]-=graph.inspected();
        if(graph.status()!=WiredNetwork.Status.READY)return new BridgeTopology.Segment<>(bridge,List.of(),0,State.INVALID);
        if(access.positions().size()<2)return new BridgeTopology.Segment<>(bridge,List.of(),0,State.UNCABLED);
        var ports=new ArrayList<BlockPos>();
        ports.add(bridge);
        int hosts=0;
        for(var entry:graph.infrastructure().entrySet()){
            var pos=BlockPos.of(entry.getKey());
            if(entry.getValue()==WiredNetwork.Node.BRIDGE)ports.add(pos);
            else if(entry.getValue()==WiredNetwork.Node.ROUTER && AdvancedNetwork.classify(level.getBlockState(pos))==WiredNetwork.Node.COMPUTER)hosts++;
        }
        return new BridgeTopology.Segment<>(Collections.min(ports),ports,hosts,State.CONNECTED);
    }
    private static Match verified(CpuEntity bridge,UUID actor){
        var candidate=match(bridge,actor);
        if(candidate.peer==null)return candidate;
        var level=(ServerLevel)bridge.getLevel();
        int[] budget={16384};
        var status=BridgeTopology.verify(bridge.getBlockPos(),p->segment(level,p,actor,budget),p->{
            if(!(LoadedWorld.blockEntity(level,p) instanceof CpuEntity other))return null;
            var far=peer(other,actor);
            return far==null?null:far.getBlockPos();
        });
        return new Match(status,status==State.CONNECTED?candidate.peer:null);
    }
    static CpuEntity accepted(CpuEntity bridge,UUID actor){
        try(var automated=AccessPolicy.automation()){
            return verified(bridge,actor).peer;
        }
    }
    public static View view(CpuEntity bridge,UUID actor){
        var result=verified(bridge,actor);
        var peer=result.peer;
        return new View(bridge.deviceId(),name(bridge),bridge.bridgeFrequency(),result.state.name().toLowerCase(Locale.ROOT),
                peer==null?"":name(peer),peer==null?0:Math.sqrt(bridge.getBlockPos().distSqr(peer.getBlockPos())));
    }
    private WirelessBridges(){}
}
