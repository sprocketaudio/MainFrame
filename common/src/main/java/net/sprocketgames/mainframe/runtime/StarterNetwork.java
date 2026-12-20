package net.sprocketgames.mainframe.runtime;

import java.util.Collections;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.function.Function;
import net.sprocketgames.mainframe.hardware.wiring.CableRoutes;
import net.minecraft.core.BlockPos;
import net.sprocketgames.mainframe.manufacturing.MachineAttachment;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

public final class StarterNetwork implements WiredNetwork.Access {
    private static final Direction[] DIRECTIONS = Direction.values();
    private final ServerLevel level;
    private final BlockPos computer;
    private final UUID owner;
    private final Function<BlockState, WiredNetwork.Node> classify;
    private final Map<BlockPos, WiredNetwork.Node> route = new LinkedHashMap<>();
    private final Set<CableRoutes.Link> physicalLinks = new java.util.HashSet<>();
    private record AttachmentRoute(BlockPos host, Direction rear) {}
    private final Map<BlockPos,AttachmentRoute> attachmentRoots = new LinkedHashMap<>();
    private final Set<BlockPos> dormantAttachmentSockets = new java.util.HashSet<>();
    private final Map<BlockPos,Byte> rigid = new LinkedHashMap<>();
    private PassiveCableCache cableMemory;
    private final Map<UUID, BlockPos> sensors = new LinkedHashMap<>();
    private final Map<UUID, BlockPos> actuators = new LinkedHashMap<>();
    private final Map<UUID, BlockPos> terminals = new LinkedHashMap<>();
    private final Map<BlockPos,WiredNetwork.Node> infrastructure = new LinkedHashMap<>();
    private WiredNetwork.Status status = WiredNetwork.Status.INCOMPLETE;
    private int pendingDevices;
    private AdvancedNetwork fabric;

    public StarterNetwork(ServerLevel level, BlockPos computer, UUID owner,
                         Function<BlockState, WiredNetwork.Node> classify) {
        this.level = level;
        this.computer = computer;
        this.owner = owner;
        this.classify = classify;
    }

    private long wiringRevision;

    // Checking existing links alone cannot detect a cable added to an unused socket.
    public boolean wiringChanged() { return wiringRevision != CableRoutes.networkRevision(level); }

    public void discover() {
        discover(true);
        wiringRevision = CableRoutes.networkRevision(level);
    }

    public void discover(boolean registerAddresses) {
        try (var automated = AccessPolicy.automation()) {
            discoverAsOwner(registerAddresses);
        }
    }

    private void discoverAsOwner(boolean registerAddresses) {
        route.clear();
        physicalLinks.clear();
        attachmentRoots.clear();
        dormantAttachmentSockets.clear();
        rigid.clear();
        sensors.clear();
        actuators.clear();
        terminals.clear();
        infrastructure.clear();
        fabric=null;
        pendingDevices = 0;
        int capacity = NetworkConfig.ADDRESSES.get();
        var result = WiredNetwork.discover(computer.asLong(), this, Math.max(6144, Math.min(16384, capacity * 24)));
        status = result.status();
        if (status != WiredNetwork.Status.READY) {
            if(registerAddresses && LoadedWorld.loaded(level,computer) && level.getBlockEntity(computer) instanceof WiredDevice)
                AdvancedNetwork.starter(level.getBlockEntity(computer),false);
            return;
        }
        for (var wire : rigid.keySet()) if (LoadedWorld.loaded(level,wire)) memory().rememberWire(wire);
        for (long pos : result.sensors()) add(sensors, pos);
        for (long pos : result.actuators()) add(actuators, pos);
        for (long pos : result.terminals()) add(terminals, pos);
        result.infrastructure().forEach((packed,kind)->{
            BlockPos pos=BlockPos.of(packed); infrastructure.put(pos,kind);
            if(kind==WiredNetwork.Node.HUB) {add(sensors,packed);add(actuators,packed);}
        });
        if (status != WiredNetwork.Status.READY || !registerAddresses) return;
        fabric=AdvancedNetwork.starter(level.getBlockEntity(computer),infrastructure.containsValue(WiredNetwork.Node.ROUTER)
                || infrastructure.containsValue(WiredNetwork.Node.BRIDGE) || infrastructure.containsValue(WiredNetwork.Node.MACHINE));
        if(fabric!=null){status=fabric.status();pendingDevices=fabric.waiting();return;}
        var controller = (WiredDevice) level.getBlockEntity(computer);
        var book = controller.addressBook();
        var reachable = new java.util.HashSet<>(sensors.keySet());
        for (UUID id : actuators.keySet()) {
            if (sensors.containsKey(id) && (!actuators.get(id).equals(sensors.get(id))
                    || infrastructure.get(sensors.get(id))!=WiredNetwork.Node.HUB)) { status = WiredNetwork.Status.CONFLICT; return; }
            reachable.add(id);
        }
        for(var e:infrastructure.entrySet()) if(e.getValue()==WiredNetwork.Node.ROUTER) reachable.add(((WiredDevice)level.getBlockEntity(e.getKey())).deviceId());
        for (UUID id : terminals.keySet()) {
            if (sensors.containsKey(id) || actuators.containsKey(id)) { status = WiredNetwork.Status.CONFLICT; return; }
            reachable.add(id);
        }
        var hubs=new java.util.HashSet<UUID>();
        sensors.forEach((id,pos) -> {if (infrastructure.get(pos)==WiredNetwork.Node.HUB) hubs.add(id);});
        reachable.removeAll(hubs);
        if (book.reconcile(reachable, capacity)) level.getBlockEntity(computer).setChanged();
        sensors.keySet().removeIf(id -> !hubs.contains(id) && book.address(id) == 0);
        actuators.keySet().removeIf(id -> !hubs.contains(id) && book.address(id) == 0);
        terminals.keySet().removeIf(id -> book.address(id) == 0);
        pendingDevices = (int)reachable.stream().filter(id->book.address(id)==0).count();
    }

    private void add(Map<UUID, BlockPos> devices, long packed) {
        var pos = BlockPos.of(packed);
        if (!(level.getBlockEntity(pos) instanceof WiredDevice device)
                || devices.putIfAbsent(device.deviceId(), pos) != null) status = WiredNetwork.Status.CONFLICT;
    }

    public boolean valid() {
        try (var automated = AccessPolicy.automation()) {
            return valid(owner);
        }
    }
    public boolean valid(UUID actor) {
        if(fabric!=null)return fabric.online() && fabric.permits(actor);
        if (status != WiredNetwork.Status.READY) return false;
        for(var link:physicalLinks)if(!link.valid(level,actor))return false;
        for(var pos:dormantAttachmentSockets){
            var assembly=MachineAttachment.connection(level,pos,actor);
            if(assembly==null)continue;
            var part=level.getBlockState(pos);
            if(MachineAttachment.exposed(level,pos,MachineAttachment.rear(part))
                    && CableRoutes.networkSocketAvailable(level,pos,assembly.host()))return false;
        }
        for(var entry:attachmentRoots.entrySet()){
            var assembly=MachineAttachment.connection(level,entry.getKey(),actor);
            var recorded=entry.getValue();
            if(assembly==null || !recorded.host().equals(assembly.host()))return false;
            var part=level.getBlockState(entry.getKey());
            if(recorded.rear()!=MachineAttachment.rear(part)
                    || !MachineAttachment.exposed(level,entry.getKey(),recorded.rear())
                    || !CableRoutes.networkSocketAvailable(level,entry.getKey(),recorded.host()))return false;
        }
        for (var entry : route.entrySet()) {
            var pos = entry.getKey();
            if (!LoadedWorld.loaded(level,pos)) {
                var material = rigid.get(pos);
                if (material == null || memory().known(pos) != material || !AccessPolicy.passiveRouteAllowed(level,pos,actor)) return false;
                continue;
            }
            var expected = rigid.get(pos);
            if (expected != null) {
                if (PassiveCableCache.material(level.getBlockState(pos)) != expected || !AccessPolicy.allowed(level,pos,actor)) return false;
            } else if (classification(pos) != entry.getValue() || !authorized(pos,entry.getValue(),actor)) return false;
        }
        return true;
    }

    private boolean authorized(BlockPos pos, WiredNetwork.Node node,UUID actor) {
        if (!AccessPolicy.allowed(level, pos, actor)) return false;
        if (node == WiredNetwork.Node.CABLE || node == WiredNetwork.Node.SWITCH) return true;
        return level.getBlockEntity(pos) instanceof WiredDevice device && AccessPolicy.canUse(device.ownerId(), actor);
    }

    @Override public WiredNetwork.Node node(long packed) {
        BlockPos pos = BlockPos.of(packed);
        if (!LoadedWorld.loaded(level,pos)) {
            byte material = memory().known(pos);
            if (material == PassiveCableCache.EMPTY) return WiredNetwork.Node.EMPTY;
            if (material != PassiveCableCache.COPPER && material != PassiveCableCache.FIBRE) return WiredNetwork.Node.UNLOADED;
            if (!AccessPolicy.passiveRouteAllowed(level,pos,owner)) return WiredNetwork.Node.DENIED;
            route.put(pos,WiredNetwork.Node.CABLE);
            rigid.put(pos,material);
            return WiredNetwork.Node.CABLE;
        }
        var node = classification(pos);
        if (node != WiredNetwork.Node.EMPTY) {
            if (!authorized(pos, node,owner)) return WiredNetwork.Node.DENIED;
            route.put(pos, node);
        }
        return node;
    }
    private WiredNetwork.Node classification(BlockPos pos) {
        var n=classify.apply(level.getBlockState(pos));
        return pos.equals(computer) && n==WiredNetwork.Node.BRIDGE ? WiredNetwork.Node.COMPUTER:n;
    }
    public Map<BlockPos,WiredNetwork.Node> infrastructure() {return Collections.unmodifiableMap(infrastructure);}
    public ServerLevel level(){return level;}

    @Override public long neighbor(long packed, int face) {
        return BlockPos.of(packed).relative(DIRECTIONS[face]).asLong();
    }
    @Override public int portCount(long packed,WiredNetwork.Node node){
        var pos=BlockPos.of(packed);
        return node==WiredNetwork.Node.SWITCH && LoadedWorld.loaded(level,pos)
                ?CableRoutes.portCount(level.getBlockState(pos),CableRoutes.Domain.NETWORK):6;
    }
    @Override public boolean hubInput(long packed,int port) {
        var pos=BlockPos.of(packed);
        return LoadedWorld.loaded(level,pos)
                && net.sprocketgames.mainframe.hardware.wiring.BroadcastHubBlock.isInput(level.getBlockState(pos),port);
    }
    @Override public WiredNetwork.Hop hop(long packed,int face) {
        var source = BlockPos.of(packed);
        if (!LoadedWorld.loaded(level,source)) {
            if(face>=6)return null;
            var side=DIRECTIONS[face];
            var next = source.relative(side);
            if (LoadedWorld.loaded(level,next)) {
                var reverse = CableRoutes.link(level,next,side.getOpposite(),owner,CableRoutes.Domain.NETWORK);
                if (reverse == null) return null;
                if (reverse.status() != WiredNetwork.Status.READY)
                    return new WiredNetwork.Hop(next.asLong(),face ^ 1,0,reverse.status());
                if (reverse.special() || !reverse.destination().equals(source)) return null;
                return new WiredNetwork.Hop(next.asLong(),reverse.departurePort());
            }
            return new WiredNetwork.Hop(next.asLong(),face ^ 1);
        }
        var link=CableRoutes.link(level,source,face,owner,CableRoutes.Domain.NETWORK,p->{
            if(!LoadedWorld.loaded(level,p))return;
            var part=level.getBlockState(p);
            if((MachineAttachment.part(part) || MachineAttachment.host(part))
                    && (MachineAttachment.connection(level,p,owner)==null
                    || !MachineAttachment.exposed(level,p,MachineAttachment.rear(part))))dormantAttachmentSockets.add(p.immutable());
        });
        if(link==null)return null;
        if(link.special())physicalLinks.add(link);
        var destination=link.destination();
        int arrival=link.arrivalPort();
        if(link.status()==WiredNetwork.Status.READY && LoadedWorld.loaded(level,destination)){
            var state=level.getBlockState(destination);
            if(MachineAttachment.part(state) || MachineAttachment.host(state)){
                var assembly=MachineAttachment.connection(level,destination,owner);
                if(assembly==null || !CableRoutes.networkSocketAvailable(level,destination,assembly.host())){
                    dormantAttachmentSockets.add(destination.immutable());
                    return null;
                }
                attachmentRoots.put(destination,new AttachmentRoute(assembly.host(),MachineAttachment.rear(state)));
                destination=assembly.host();
                arrival=MachineAttachment.rear(level.getBlockState(destination)).ordinal();
            }
        }
        return new WiredNetwork.Hop(destination.asLong(),arrival,link.copperUnits(),link.status());
    }
    @Override public int cableUnits(long packed) {
        var pos = BlockPos.of(packed);
        byte material = LoadedWorld.loaded(level,pos) ? PassiveCableCache.material(level.getBlockState(pos)) : memory().known(pos);
        if (material == PassiveCableCache.COPPER || material == PassiveCableCache.FIBRE) rigid.put(pos,material);
        return material == PassiveCableCache.FIBRE ? 1 : 8;
    }
    private PassiveCableCache memory() {
        if (cableMemory == null) cableMemory = PassiveCableCache.at(level);
        return cableMemory;
    }

    boolean startsAt(ServerLevel world,BlockPos pos){
        return level==world && computer.equals(pos);
    }

    int addressedDevices(net.sprocketgames.mainframe.core.AddressBook book){
        var ids=new java.util.HashSet<>(sensors.keySet());
        ids.addAll(actuators.keySet());
        ids.addAll(terminals.keySet());
        infrastructure.forEach((pos,kind)->{
            if(kind==WiredNetwork.Node.MACHINE || kind==WiredNetwork.Node.ROUTER){
                if(LoadedWorld.blockEntity(level,pos) instanceof WiredDevice device)ids.add(device.deviceId());
            }
        });
        return (int)ids.stream().filter(id->book.address(id)>0).count();
    }

    public WiredNetwork.Status status() { return status; }
    public int pendingDevices() { return pendingDevices; }
    public Set<BlockPos> positions() { return Collections.unmodifiableSet(route.keySet()); }
    public Map<UUID, BlockPos> sensors() { return fabric==null?Collections.unmodifiableMap(sensors):fabric.starterDevices(owner,true); }
    public Map<UUID, BlockPos> actuators() { return fabric==null?Collections.unmodifiableMap(actuators):fabric.starterDevices(owner,false); }
    public Map<UUID,BlockPos> choices(UUID actor,boolean sensor) {
        if(fabric!=null)return fabric.starterDevices(actor,sensor);
        var choices=sensor?sensors:actuators;
        if(owner.equals(actor))return Collections.unmodifiableMap(choices);
        if(!valid(actor))return Map.of();
        var result=new LinkedHashMap<UUID,BlockPos>();
        for(var e:choices.entrySet())if(endpoint(e.getKey(),sensor,actor)!=null)result.put(e.getKey(),e.getValue());
        return result;
    }
    public Map<UUID, BlockPos> terminals() { return Collections.unmodifiableMap(terminals); }
    public boolean linked(){return fabric!=null;}
    public BasicComputerSync.Snapshot console(int menu,UUID computer,UUID actor,StarterController rule,boolean usable,boolean allowed,net.sprocketgames.mainframe.core.StarterPower.Usage usage){
        return BasicComputerSync.snapshot(this,menu,computer,actor,rule,usable,allowed,usage);
    }
    java.util.List<net.sprocketgames.mainframe.manufacturing.MachineEntity> manufacturingMachines(UUID actor){
        if(fabric==null)return java.util.List.of();
        var result=new ArrayList<net.sprocketgames.mainframe.manufacturing.MachineEntity>();
        for(var id:fabric.machineIds()){
            var machine=fabric.machine(id,actor);
            if(machine!=null && machine.supportsBasicComputer())result.add(machine);
        }
        return result;
    }
    public ConfiguredPort linkedPort(UUID binding,UUID actor){return fabric==null?null:fabric.port(binding,actor);}
    public ControlEndpoint endpoint(UUID binding,boolean sensor,UUID actor) {
        if(binding==null)return null;
        if(fabric!=null)return fabric.permits(actor) && fabric.online()?fabric.endpoint(binding,sensor,actor):null;
        var pos=(sensor?sensors:actuators).get(binding);
        if(pos==null || !AccessPolicy.allowed(level,pos,actor)
                || !(level.getBlockEntity(pos) instanceof ControlEndpoint end) || !binding.equals(end.deviceId())
                || !AccessPolicy.canUse(end.ownerId(),actor))return null;
        return end;
    }
}
