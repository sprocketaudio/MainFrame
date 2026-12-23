package net.sprocketgames.mainframe.hardware.wiring;

import net.sprocketgames.mainframe.runtime.LoadedWorld;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.hardware.display.DisplaySystem;
import net.sprocketgames.mainframe.manufacturing.MachineAttachment;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;
import net.sprocketgames.mainframe.terminal.StationPlatform;

public final class Wiring {
    public static boolean holdsTool(net.minecraft.world.phys.shapes.CollisionContext context) {
        return context.isHoldingItem(WireRegistration.TOOL.get());
    }

    private static final Set<Block> SOLID_MACHINERY=Set.of(Blocks.PISTON,Blocks.STICKY_PISTON,Blocks.OBSERVER,
            Blocks.REDSTONE_LAMP,Blocks.NOTE_BLOCK,Blocks.COPPER_BULB,Blocks.EXPOSED_COPPER_BULB,
            Blocks.WEATHERED_COPPER_BULB,Blocks.OXIDIZED_COPPER_BULB,Blocks.WAXED_COPPER_BULB,
            Blocks.WAXED_EXPOSED_COPPER_BULB,Blocks.WAXED_WEATHERED_COPPER_BULB,Blocks.WAXED_OXIDIZED_COPPER_BULB);
    public static boolean occupied(ServerLevel level,BlockPos pos) {return NativeWireData.at(level).watches(pos); }
    private record Change(ServerLevel world,BlockPos pos) {}
    private static final LinkedHashSet<Change> pending=new LinkedHashSet<>();
    private static final Map<Change,Set<WireMap.Lead>> detached=new HashMap<>();
    private static final Map<Change,Set<WireMap.Cell>> cutHosts=new HashMap<>();
    private Wiring(){}
    static void install() {
        Wrench.install();
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW,Wiring::use);
        NeoForge.EVENT_BUS.addListener((BlockEvent.NeighborNotifyEvent e)->observe(e));
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e)->observe(e));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH,Wiring::validateRigidPlacement);
        NeoForge.EVENT_BUS.addListener(Wiring::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e)->{
            if(e.getEntity() instanceof ServerPlayer player)CableDraft.forget(player);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e)->{
            if(e.getEntity() instanceof ServerPlayer player){
                CableDraft.forget(player);
                var previous=((ServerLevel)player.level()).getServer().getLevel(e.getFrom());
                if(previous!=null)CableTerrain.forget(previous,player.getUUID());
            }
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.ChunkEvent.Load e)->{
            if(e.getLevel() instanceof ServerLevel level && level.getServer().isSameThread())PhysicalChanges.loaded(level,e.getChunk());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload e)->{
            if(e.getLevel() instanceof ServerLevel world){
                pending.removeIf(change->change.world==world);
                detached.keySet().removeIf(change->change.world==world);
                cutHosts.keySet().removeIf(change->change.world==world);
                PhysicalChanges.unloaded(world);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{pending.clear();detached.clear();cutHosts.clear();PhysicalChanges.stopped();});
    }
    static void detach(ServerLevel world,BlockPos pos,WireMap.Lead lead){
        var change=new Change(world,pos.immutable());
        detached.computeIfAbsent(change,k->new HashSet<>()).add(lead);
        pending.add(change);
    }
    static void endpointReplaced(ServerLevel world,BlockPos pos,WireMap data) {
        if(!data.watches(pos))return;
        for(var lead:data.leadsAt(pos))if(lead.start().pos().equals(pos) || lead.end().pos().equals(pos)){
            var change=new Change(world,pos.immutable());
            detached.computeIfAbsent(change,k->new HashSet<>()).add(lead);
            pending.add(change);
        }
    }
    private static void validateRigidPlacement(BlockEvent.EntityPlaceEvent event){
        if(!(event.getLevel() instanceof ServerLevel world))return;
        var placed=event.getPlacedBlock();
        var domain=CableRoutes.rigidDomain(placed);
        boolean network=domain==CableRoutes.Domain.NETWORK || CableRoutes.endpoint(placed,CableRoutes.Domain.NETWORK);
        if(domain==null && !network)return;
        var data=NativeWireData.at(world);
        if(domain==CableRoutes.Domain.NETWORK && CableRoutes.rigidBranch(world,data,event.getPos(),placed)){
            rejectRigidBranch(event);
            return;
        }
        for(var side:Direction.values()){
            var pos=event.getPos().relative(side);
            if(!LoadedWorld.loaded(world,pos))continue;
            var state=world.getBlockState(pos);
            if(network && CableRoutes.rigidNetwork(state) &&
                    CableRoutes.rigidConnection(data,state,side.getOpposite(),event.getPos(),placed) &&
                    CableRoutes.rigidBranch(world,data,pos,state)){
                rejectRigidBranch(event);
                return;
            }
            if(state.getBlock() instanceof JackFixtureBlock fixture && fixture.domain==domain){
                var adjacent=CableRoutes.adjacentPort(placed,side,pos,state,domain);
                if(adjacent==null || !(adjacent.jack() || fixture.freestanding()) || data.at(adjacent)==null)continue;
                event.setCanceled(true);
                if(event.getEntity() instanceof ServerPlayer player)PlayerFeedback.actionBar(player,"mainframe.wire.occupied");
                return;
            }
        }
    }
    private static void rejectRigidBranch(BlockEvent.EntityPlaceEvent event){
        event.setCanceled(true);
        if(event.getEntity() instanceof ServerPlayer player)PlayerFeedback.actionBar(player,"mainframe.wire.rigid_branch");
    }
    static void hostChanged(ServerLevel world,BlockPos pos,net.minecraft.world.level.block.state.BlockState state,WireMap data) {
        if(!data.watches(pos))return;
        for(var lead:data.leadsAt(pos))if(lead.path()!=null){
            lead.path().dirty();
            pending.add(new Change(world,pos.immutable()));
        }
        var hosts=data.atHost(pos);
        var id=CableRoutes.id(state);
        for(var binding:data.bindingsAt(pos))if(!binding.host().equals(id)){
            pending.add(new Change(world,pos.immutable()));break;
        }
        for(var cell:hosts)if(!cell.host().equals(id)) {
            var change=new Change(world,pos.immutable());
            pending.add(change);cutHosts.computeIfAbsent(change,k->new HashSet<>()).add(cell);
        }
    }
    static void loaded(ServerLevel world,net.minecraft.world.level.chunk.ChunkAccess chunk,WireMap data) {
        var p=chunk.getPos();
        int x=p.getMinBlockX()>>4,z=p.getMinBlockZ()>>4;
        for(var lead:data.leadsIn(x,z)){
            if(lead.path()==null)continue;
            lead.path().dirty();
            for(var entry:lead.path().guides.entrySet()){
                var pos=entry.getKey();
                if((pos.getX()>>4)!=x || (pos.getZ()>>4)!=z)continue;
                if(!ClipGrid.mounted(chunk,pos,chunk.getBlockState(pos),entry.getValue()))
                    detach(world,pos,lead);
            }
        }
        for(var cell:data.cellsIn(p.getMinBlockX()>>4,p.getMinBlockZ()>>4)) {
            var change=new Change(world,cell.pos());
            if(cutHosts.containsKey(change))pending.add(change);
            else hostChanged(world,cell.pos(),chunk.getBlockState(cell.pos()),data);
        }
    }
    static void observe(BlockEvent e) {
        if(!(e.getLevel() instanceof ServerLevel world) || !world.getServer().isSameThread())return;
        var pos=e.getPos().immutable();var data=NativeWireData.at(world);
        if(e instanceof BlockEvent.EntityPlaceEvent place && MachineAttachment.part(place.getPlacedBlock())){
            for(var face:Direction.values()){
                var neighbour=pos.relative(face);
                if(!data.leadsAt(neighbour).isEmpty())pending.add(new Change(world,neighbour));
            }
        }
        if(!data.watches(pos))return;
        var change=new Change(world,pos);
        pending.add(change);
        if(!LoadedWorld.loaded(world,pos))return;
        var state=world.getBlockState(pos);
        for(var lead:data.leadsAt(pos)){
            if(lead.path()!=null)lead.path().dirty();
            if((lead.start().pos().equals(pos)||lead.end().pos().equals(pos)) && !CableRoutes.endpoint(state,lead.domain()))
                detached.computeIfAbsent(change,k->new HashSet<>()).add(lead);
        }
    }
    private static void tick(ServerTickEvent.Post e) {
        int reroutes=4;
        var deferredPatches=new LinkedHashSet<Change>();
        for(int i=0;i<64 && !pending.isEmpty();i++) {
            var change=pending.removeFirst();var world=change.world; var pos=change.pos;
            var removed=detached.remove(change);
            if(!LoadedWorld.loaded(world,pos))continue;
            var lost=cutHosts.remove(change);
            var data=NativeWireData.at(world);var state=world.getBlockState(pos);String id=CableRoutes.id(state);
            boolean updated=false;
            for(var cell:List.copyOf(data.atHost(pos))) {
                if((!id.equals(cell.host()) || lost!=null && lost.contains(cell)) && data.remove(cell)){
                    if(cell.paid())Block.popResource(world,pos,material(cell.domain())); updated=true;
                }
            }
            for(var binding:data.bindingsAt(pos)) {
                if(!binding.host().equals(id) && data.unbind(binding)){
                    if(binding.paid())Block.popResource(world,pos,material(binding.domain()));
                    updated=true;
                }
            }
            for(var lead:List.copyOf(data.leadsAt(pos))) {
                var port=lead.start().pos().equals(pos)?lead.start():lead.end();
                boolean end=port.pos().equals(pos);
                boolean broken=removed!=null && removed.contains(lead)
                        || end && !CableRoutes.endpoint(state,lead.domain())
                        || coveredSocket(world,lead.start()) || coveredSocket(world,lead.end());
                if(!broken && lead.path()!=null){
                    if(end)broken=!PortGeometry.installedAnchor(state,port,
                            port.equals(lead.start())?lead.startAnchor():lead.endAnchor());
                    if(!broken && lead.path().blocked(world)!=null){
                        if(lead.kind().patch()){
                            if(!patchEndpointsConnected(world,data,lead))continue;
                            if(reroutes==0){deferredPatches.add(change);continue;}
                            reroutes--;
                            if(reroutePatch(world,data,lead)){updated=true;continue;}
                        }
                        broken=true;
                    }
                }else if(!broken && PatchShape.cells(lead).stream().allMatch(p -> LoadedWorld.loaded(world,p)))broken=!PatchShape.clear(world,lead);
                if(broken && data.remove(lead)) {
                    if(lead.path()!=null)lead.path().refresh(world);
                    refund(lead,stack->Block.popResource(world,pos,stack)); updated=true;
                }
            }
            if(updated)DisplaySystem.wiringChanged(world,pos);
        }
        pending.addAll(deferredPatches);
    }
    private static boolean coveredSocket(ServerLevel world,WireMap.Port port){
        if(!LoadedWorld.loaded(world,port.pos()))return false;
        var state=world.getBlockState(port.pos());
        if(!MachineAttachment.host(state) && !MachineAttachment.part(state))return false;
        var neighbour=port.pos().relative(MachineAttachment.rear(state));
        return LoadedWorld.loaded(world,neighbour) && MachineAttachment.part(world.getBlockState(neighbour));
    }
    private static boolean patchEndpointsConnected(ServerLevel world,WireMap data,WireMap.Lead lead){
        var start=lead.start();
        var end=lead.end();
        if(data.at(start)!=lead || data.at(end)!=lead
                || detached.getOrDefault(new Change(world,start.pos()),Set.of()).contains(lead)
                || detached.getOrDefault(new Change(world,end.pos()),Set.of()).contains(lead))return false;
        if(!LoadedWorld.loaded(world,start.pos()) || !LoadedWorld.loaded(world,end.pos()))return false;
        var first=world.getBlockState(start.pos());
        var last=world.getBlockState(end.pos());
        return CableRoutes.endpoint(first,lead.domain()) && CableRoutes.endpoint(last,lead.domain())
                && PortGeometry.anchor(first,start)>=0 && PortGeometry.anchor(last,end)>=0
                && PortGeometry.installedAnchor(first,start,lead.startAnchor())
                && PortGeometry.installedAnchor(last,end,lead.endAnchor());
    }
    private static boolean reroutePatch(ServerLevel world,WireMap data,WireMap.Lead lead){
        var start=lead.start();
        var end=lead.end();
        if(!patchEndpointsConnected(world,data,lead)
                || !CableRoutes.permitted(world,start.pos(),lead.owner()) || !CableRoutes.permitted(world,end.pos(),lead.owner()))return false;
        var plan=CableGeometry.plan(world,lead.kind(),start,List.of(),end,null);
        if(!plan.error().isEmpty() || plan.points().size()<2)return false;
        var path=new CablePath(lead.kind(),plan.points(),start.pos(),end.pos());
        if(path.cells.stream().anyMatch(p->!LoadedWorld.loaded(world,p) || !AccessPolicy.passiveRouteAllowed(world,p,lead.owner())))return false;
        var replacement=new WireMap.Lead(start,end,lead.domain(),lead.owner(),lead.paid(),
                PortGeometry.anchor(world.getBlockState(start.pos()),start),
                PortGeometry.anchor(world.getBlockState(end.pos()),end),path);
        if(!data.replaceRoute(lead,replacement))return false;
        DisplaySystem.wiringChanged(world,start.pos());
        DisplaySystem.wiringChanged(world,end.pos());
        return true;
    }

    static void breakClip(ServerPlayer player,ServerLevel world,BlockPos pos,BlockState state){
        double reach=Math.min(8,player.blockInteractionRange());
        if(!WireView.rayLoaded(player,world,reach) || !(player.pick(reach,1,false) instanceof BlockHitResult hit)
                || hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK || !pos.equals(hit.getBlockPos())
                || !(world.getBlockEntity(pos) instanceof NativeClips clips))return;
        try(var access=AccessPolicy.interaction(player)){
            if(!AccessPolicy.mayBuild(player,world,pos))return;
            int remaining=clips.sites & ~(1<<ClipGrid.selected(world,state,pos,hit.getLocation()));
            if(remaining==0)return;
            if(world.setBlock(pos,state.setValue(CableFittings.Clip.COUNT,Integer.bitCount(remaining))
                    .setValue(CableFittings.Clip.LAST,Integer.numberOfTrailingZeros(remaining)),3)){
                clips.change(remaining);
                if(!player.getAbilities().instabuild)Block.popResource(world,pos,new ItemStack(state.getBlock()));
            }
        }
    }

    private static void use(PlayerInteractEvent.RightClickBlock e) {
        if(e.isCanceled() || e.getFace()==null || e.getEntity().isSpectator() || !e.getLevel().hasChunkAt(e.getPos()))return;
        try(var access=e.getEntity() instanceof ServerPlayer player?AccessPolicy.interaction(player):null){
            interact(e);
        }
    }
    private static void interact(PlayerInteractEvent.RightClickBlock e) {
        var tool=e.getItemStack();
        var state=e.getLevel().getBlockState(e.getPos());
        var offhand=e.getEntity().getOffhandItem();
        boolean menu=HardwareBlocks.hasMachineMenu(state);
        boolean sneaking=e.getEntity().isShiftKeyDown();
        if(sneaking && reverseTarget(state,e.getHitVec())){
            if(e.getEntity() instanceof ServerPlayer player && e.getLevel() instanceof ServerLevel world){
                var data=NativeWireData.at(world);
                var fault=data.fault();
                finish(e,player,fault==null?reverse(player,world,e.getPos(),state,data):fault);
            }else consume(e);
            return;
        }
        if(menu && !sneaking && e.getHand()==InteractionHand.MAIN_HAND &&
                isCableClick(offhand,state,e.getHitVec()) && !isCableClick(tool,state,e.getHitVec())){
            // Let Minecraft try the offhand cable before using the main-hand item.
            e.setCancellationResult(InteractionResult.PASS);
            e.setCanceled(true);
            return;
        }
        var kind=CableKind.of(tool);
        if(kind!=null){
            var draft=CableDraft.read(tool,e.getLevel());
            boolean socket=targetPort(state,e.getHitVec(),kind.domain)!=null;
            if(menu && !sneaking && !socket)return;
            boolean endpoint=CableRoutes.endpoint(state,CableRoutes.Domain.NETWORK)
                    || CableRoutes.endpoint(state,CableRoutes.Domain.DISPLAY) || PowerSockets.endpoint(state);
            if(!socket && !(draft!=null && endpoint)
                    && !(draft!=null && !kind.patch() && (!state.hasBlockEntity() || state.getBlock() instanceof CableFittings.Clip)
                    && state.getMenuProvider(e.getLevel(),e.getPos())==null))return;
            if(e.getEntity() instanceof ServerPlayer player && e.getLevel() instanceof ServerLevel world){
                finish(e,player,routeClick(player,world,e.getHitVec(),tool,kind));
            }else consume(e);
            return;
        }
        boolean wire=e.getHand()==InteractionHand.MAIN_HAND && tool.is(WireRegistration.TOOL.get());
        if(!wire)return;
        if(HardwareBlocks.coolantPipeClass().isInstance(state.getBlock())){
            if(e.getEntity() instanceof ServerPlayer player && e.getLevel() instanceof ServerLevel world)
                finish(e,player,HardwareBlocks.togglePipe(world,player,e.getHitVec()));
            else consume(e);
            return;
        }
        var family=family(tool,offhand);
        boolean concealedReel=offhand.is(material(family).getItem());
        if(concealedReel && e.getEntity() instanceof ServerPlayer player && e.getLevel() instanceof ServerLevel world){
            var wall=overlayWall(e.getPos(),state);
            var socket=aimedRearSocket(player,world,wall,family);
            if(socket!=null){
                var data=NativeWireData.at(world);
                long before=data.revision;
                var connector=world.getBlockState(socket.pos());
                var result=useRear(player,world,socket.pos(),connector,family,color(tool),offhand,socket.slot());
                if(data.revision!=before)WireView.changed(player);
                finish(e,player,result);
                return;
            }
        }
        if(menu){
            if(sneaking && offhand.getItem() instanceof net.minecraft.world.item.BlockItem)return;
            if(!sneaking){
                var rear=connectorDomain(state);
                if(rear==null || !offhand.is(material(rear).getItem()))return;
            }
        }
        if(wire && HardwareBlocks.isTrace(state)){
            if(e.getHand()==InteractionHand.MAIN_HAND && e.getEntity() instanceof ServerPlayer player
                    && e.getLevel() instanceof ServerLevel world)finish(e,player,HardwareBlocks.toggleTrace(world,player,e.getHitVec()));
            else consume(e);
            return;
        }
        if(wire && HardwareBlocks.isTerminal(state.getBlock())){
            if(!e.getEntity().isShiftKeyDown() || !offhand.isEmpty() || !(e.getLevel() instanceof ServerLevel world)
                    || NativeWireData.at(world).at(new WireMap.Port(e.getPos(),e.getFace()))==null)return;
        }
        boolean exposed=wire && exposedCable(offhand);
        if(wire && offhand.getItem() instanceof net.minecraft.world.item.BlockItem && !exposed)return;
        boolean installing=wire && (exposed || offhand.is(WireRegistration.CONCEALED_NETWORK.get())
                || offhand.is(WireRegistration.CONCEALED_DISPLAY.get()) || offhand.is(WireRegistration.CONCEALED_POWER.get()));
        if (!(e.getEntity() instanceof ServerPlayer player) || !(e.getLevel() instanceof ServerLevel world)) {
            if (installing) consume(e);
            return;
        }
        if (exposed) { finish(e,player,"use_concealed_cable"); return; }
        var p=e.getPos();
        if(!CableRoutes.permitted(world,p,player.getUUID())) {finish(e,player,"denied");return;}
        var data=NativeWireData.at(world);
        if(data.fault()!=null){finish(e,player,data.fault());return;}
        long before=data.revision;
        var hit=e.getHitVec();
        var port=new WireMap.Port(p,e.getFace());
        String result;
        if(state.getBlock() instanceof JackFixtureBlock fixture){
            int jack=fixture.target(state,hit);
            if(jack>=0)port=fixture.domain==CableRoutes.Domain.POWER?PowerSockets.target(state,hit):WireMap.Port.jack(p,jack);
        }
        result=tool(player,world,port,tool);
        if(data.revision!=before)WireView.changed(player);
        if(result!=null)finish(e,player,result);
    }
    private static void finish(PlayerInteractEvent.RightClickBlock e,ServerPlayer p,String result) {
        String key="mainframe.wire."+result;
        switch(result){
            case "" -> { }
            case "save_older","save_newer","save_unreadable","branch","rear_occupied" ->
                    p.sendSystemMessage(Component.translatable(key));
            case "reel","use_concealed_cable" -> {
                var wall=overlayWall(e.getPos(),e.getLevel().getBlockState(e.getPos()));
                if(!WireView.showsReelHint(p,wall))PlayerFeedback.actionBar(p,key);
            }
            default -> PlayerFeedback.actionBar(p,key);
        }
        consume(e);
    }
    static String reverse(ServerPlayer player,ServerLevel world,BlockPos pos,BlockState state,WireMap data){
        var front=JackFixtureBlock.front(state);
        if(!CableRoutes.permitted(world,pos,player.getUUID())
                || !AccessPolicy.mayBuild(player,world,pos) || !AccessPolicy.mayBuild(player,world,pos.relative(front.getOpposite())))
            return "denied";
        if(CableRoutes.fixtureWired(world,pos,state) || !data.bindingsAt(pos).isEmpty() || data.leadsAt(pos).stream().anyMatch(lead->lead.start().pos().equals(pos) || lead.end().pos().equals(pos)))
            return state.getBlock() instanceof PowerDistributor.Plate?"power_connected":state.getBlock() instanceof DisplayJunctionBlock?"display_connected":"switch_connected";
        var reverse=state.cycle(JackFixtureBlock.REVERSED);
        world.setBlockAndUpdate(pos,reverse);
        boolean reversed=reverse.getValue(JackFixtureBlock.REVERSED);
        if(state.getBlock() instanceof PowerDistributor.Plate)return reversed?"power_reversed":"power_normal";
        if(state.getBlock() instanceof DisplayJunctionBlock)return reversed?"display_reversed":"display_normal";
        return reversed?"switch_reversed":"switch_normal";
    }
    private static void consume(PlayerInteractEvent.RightClickBlock e) {
        e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
    }
    private static boolean exposedCable(ItemStack stack) {
        var kind=CableKind.of(stack);
        return kind!=null && !kind.patch();
    }
    public static boolean isCableClick(PlayerInteractEvent.RightClickBlock event,BlockState state){
        var player=event.getEntity();
        return isCableClick(player.getMainHandItem(),state,event.getHitVec()) ||
                isCableClick(player.getOffhandItem(),state,event.getHitVec());
    }
    private static boolean isCableClick(ItemStack stack,BlockState state,BlockHitResult hit){
        var kind=CableKind.of(stack);
        return kind!=null && targetPort(state,hit,kind.domain)!=null;
    }
    private static void text(ItemStack stack,String key,String value) {
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.putString(key,value));
    }
    static int color(ItemStack tool) {
        try {return Math.clamp(Integer.parseInt(StationPlatform.text(tool,"wire_color")),0,15);}
        catch(NumberFormatException ex){return DyeColor.GREEN.getId();}
    }
    static void cycle(ServerPlayer player,int delta) {
        var tool=player.getMainHandItem();
        if(!player.isSpectator() && tool.is(WireRegistration.TOOL.get()) && Math.abs(delta)==1)
            text(tool,"wire_color",Integer.toString(Math.floorMod(color(tool)+delta,16)));
    }
    static CableRoutes.Domain family(ItemStack tool,ItemStack off) {
        if(off.is(WireRegistration.CONCEALED_POWER.get()))return CableRoutes.Domain.POWER;
        if(off.is(WireRegistration.CONCEALED_DISPLAY.get()))return CableRoutes.Domain.DISPLAY;
        if(off.is(WireRegistration.CONCEALED_NETWORK.get()))return CableRoutes.Domain.NETWORK;
        return switch(StationPlatform.text(tool,"wire_domain")){
            case "power" -> CableRoutes.Domain.POWER;
            case "display" -> CableRoutes.Domain.DISPLAY;
            default -> CableRoutes.Domain.NETWORK;
        };
    }
    static String placement(ServerPlayer player,ServerLevel world,BlockPos pos,CableRoutes.Domain domain,int color) {
        var actor=player.getUUID();
        if(!AccessPolicy.mayBuild(player,world,pos) || !CableRoutes.permitted(world,pos,actor))return "denied";
        var data=NativeWireData.at(world);
        if(data.fault()!=null)return data.fault();
        var state=world.getBlockState(pos);
        var connector=connectorDomain(state);
        if(connector!=null)return rearPlacement(player,world,pos,state,connector,color);
        var existing=data.cell(pos,domain,color);
        if(existing!=null && !AccessPolicy.canUse(existing.owner(),actor))return "denied";
        if(player.isShiftKeyDown() && existing!=null)return "";
        if(!concealedHost(world,pos,state))return "host";
        if(player.isShiftKeyDown())return "empty";
        if(!player.getOffhandItem().is(material(domain).getItem()))return "reel";
        if(existing!=null)return "lane_installed";
        for(var tap:CableRoutes.taps(world,data,pos,domain,color))
            if(!CableRoutes.permitted(world,tap.pos(),actor) || !AccessPolicy.canUse(data.binding(tap).owner(),actor))return "denied";
        for(var side:Direction.values()) {
            var n=pos.relative(side);var neighbour=data.cell(n,domain,color);
            if(neighbour!=null) {
                if(!AccessPolicy.allowed(world,n,actor) || !AccessPolicy.canUse(neighbour.owner(),actor))return "denied";
                if(CableRoutes.neighbours(world,data,n,domain,color)>=2)return "branch";
            }
        }
        if(CableRoutes.neighbours(world,data,pos,domain,color)>2)return "branch";
        return domain==CableRoutes.Domain.POWER?PowerSockets.concealedFault(world,data,pos,color,null):"";
    }
    private static String tool(ServerPlayer player,ServerLevel world,WireMap.Port port,ItemStack tool) {
        var data=NativeWireData.at(world);var actor=player.getUUID();var pos=port.pos();var state=world.getBlockState(pos);
        var off=player.getOffhandItem();var dye=DyeColor.getColor(off);
        if(dye!=null){
            text(tool,"wire_color",Integer.toString(dye.getId()));
            PlayerFeedback.actionBar(player,"mainframe.wire.color",
                    Component.translatable("color.minecraft."+dye.getName()));
            return "";
        }
        int color=color(tool);
        var lead=data.at(port);
        if(lead==null && CableRoutes.id(state).equals("mainframe:sensor"))
            lead=data.attachedLead(pos,CableRoutes.Domain.NETWORK);
        if(player.isShiftKeyDown() && lead!=null && off.isEmpty()) {
            return removeLead(player,world,data,lead);
        }
        if(port.jack() && player.isShiftKeyDown() && off.isEmpty())return "empty";
        var connector=connectorDomain(state);
        if(connector!=null)return useRear(player,world,pos,state,connector,color,off);
        var domain=family(tool,off);
        text(tool,"wire_domain",domain.name().toLowerCase(java.util.Locale.ROOT));
        String fault=placement(player,world,pos,domain,color);
        if(!fault.isEmpty())return fault;
        var existing=data.cell(pos,domain,color);
        if(player.isShiftKeyDown()) {
            if(existing==null)return "empty";
            if(!AccessPolicy.canUse(existing.owner(),actor))return "denied";
            if(data.remove(existing) && existing.paid())give(player,material(domain));
            DisplaySystem.wiringChanged(world,pos);return "removed";
        }
        if(!data.add(new WireMap.Cell(pos,domain,color,actor,CableRoutes.id(state),!player.getAbilities().instabuild)))return "lane_installed";
        if(!player.getAbilities().instabuild)off.shrink(1);
        DisplaySystem.wiringChanged(world,pos);return "installed";
    }
    static CableRoutes.Domain targetDomain(BlockGetter world,BlockPos pos,BlockState state,CableRoutes.Domain selected){
        var connector=connectorDomain(state);
        return connector!=null?connector:concealedHost(world,pos,state)?selected:null;
    }

    static boolean mountedDistributor(BlockState state){
        return state.getBlock() instanceof JackFixtureBlock fixture && !fixture.freestanding();
    }

    static boolean reverseTarget(BlockState state,BlockHitResult hit){
        return state.getBlock() instanceof JackFixtureBlock fixture && !fixture.freestanding()
                && fixture.target(state,hit)<0;
    }

    static BlockPos overlayWall(BlockPos aimed,BlockState state){
        return mountedDistributor(state)?aimed.relative(CableRoutes.back(state)):aimed;
    }

    static JackFixtureBlock rearFixture(ServerPlayer player,ServerLevel world,BlockPos wall,Direction face,CableRoutes.Domain domain){
        var pos=wall.relative(face);
        if(!LoadedWorld.loaded(world,pos))return null;
        var state=world.getBlockState(pos);
        if(!(state.getBlock() instanceof JackFixtureBlock fixture) || fixture.freestanding()
                || fixture.domain!=domain || JackFixtureBlock.front(state)!=face
                || !CableRoutes.permitted(world,pos,player.getUUID()) || !AccessPolicy.mayBuild(player,world,pos))return null;
        return fixture;
    }

    record RearSocket(BlockPos pos,Direction mount,int slot) {}

    static RearSocket aimedRearSocket(ServerPlayer player,ServerLevel world,BlockPos wall,CableRoutes.Domain domain){
        if(!LoadedWorld.loaded(world,wall) || !concealedHost(world,wall,world.getBlockState(wall))
                || !AccessPolicy.mayBuild(player,world,wall) || !CableRoutes.permitted(world,wall,player.getUUID()))return null;
        var eye=player.getEyePosition();
        var view=player.getViewVector(1);
        double reach=Math.min(8,player.blockInteractionRange());
        RearSocket closest=null;
        double nearest=Double.POSITIVE_INFINITY;
        for(var face:Direction.values()){
            var fixture=rearFixture(player,world,wall,face,domain);
            if(fixture==null)continue;
            var pos=wall.relative(face);
            int total=fixture.rearCount(world.getBlockState(pos));
            int slot=RearSocketLayout.hit(wall,face,total,eye,view,reach);
            if(slot<0)continue;
            double distance=RearSocketLayout.centre(wall,face,total,slot).distanceToSqr(eye);
            if(distance<nearest){closest=new RearSocket(pos,face,slot);nearest=distance;}
        }
        return closest;
    }

    static boolean concealedHost(BlockGetter world,BlockPos pos,BlockState state){
        return !state.hasBlockEntity()
                && !SOLID_MACHINERY.contains(state.getBlock())
                && !net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("mainframe")
                && state.isCollisionShapeFullBlock(world,pos);
    }

    private static CableRoutes.Domain connectorDomain(BlockState state){
        if(state.getBlock() instanceof JackFixtureBlock fixture && fixture.freestanding())return null;
        for(var domain:CableRoutes.Domain.values())if(CableRoutes.socket(state,domain) || CableRoutes.distributor(state,domain))return domain;
        return null;
    }

    private static WireMap.Port rearPort(BlockPos pos,net.minecraft.world.level.block.state.BlockState state,CableRoutes.Domain domain,int color){
        return CableRoutes.socket(state,domain)?new WireMap.Port(pos,CableRoutes.back(state)):WireMap.Port.rear(pos,color);
    }

    private static String rearPlacement(ServerPlayer player,ServerLevel world,BlockPos pos,
            net.minecraft.world.level.block.state.BlockState state,CableRoutes.Domain domain,int color){
        return rearPlacement(player,world,pos,state,domain,color,-1);
    }

    static String rearPlacement(ServerPlayer player,ServerLevel world,BlockPos pos,
            BlockState state,CableRoutes.Domain domain,int color,int slot){
        var data=NativeWireData.at(world);
        if(data.fault()!=null)return data.fault();
        var actor=player.getUUID();var wall=pos.relative(CableRoutes.back(state));
        if(!AccessPolicy.mayBuild(player,world,pos) || !AccessPolicy.mayBuild(player,world,wall)
                || !CableRoutes.permitted(world,pos,actor))return "denied";
        if(mountedDistributor(state) && slot<0)return "rear_aim";
        if(slot>=0){
            var occupied=data.rearBinding(pos,slot);
            if(player.isShiftKeyDown()){
                if(occupied==null)return "empty";
                if(!AccessPolicy.canUse(occupied.owner(),actor))return "denied";
                color=occupied.color();
            }else if(occupied!=null){
                if(occupied.color()==color && data.cell(wall,domain,color)==null
                        && AccessPolicy.canUse(occupied.owner(),actor))return "rear_stub_place";
                return "rear_slot_occupied";
            }
        }
        var prior=data.binding(rearPort(pos,state,domain,color));
        if(prior!=null && !AccessPolicy.canUse(prior.owner(),actor))return "denied";
        if(!player.getOffhandItem().isEmpty() && !player.getOffhandItem().is(material(domain).getItem()))return "rear_reel";
        if(player.isShiftKeyDown())return prior==null || prior.color()!=color?"unmapped":"";
        if(!player.getOffhandItem().is(material(domain).getItem()))return "rear_reel";
        if(prior!=null)return slot>=0?"rear_colour_connected":prior.color()==color?"":"rear_occupied";
        var cell=data.cell(wall,domain,color);
        if(state.getBlock() instanceof JackFixtureBlock fixture){
            if(data.bindingsAt(pos).size()>=fixture.rearCount(state))
                return domain==CableRoutes.Domain.POWER?"power_rear_full":domain==CableRoutes.Domain.DISPLAY?"display_rear_full":"switch_rear_full";
            if(!LoadedWorld.loaded(world,wall) || !concealedHost(world,wall,world.getBlockState(wall)))
                return "host";
            if(cell!=null && !CableRoutes.hostMatches(world,wall,cell))
                return domain==CableRoutes.Domain.POWER?"power_no_wire":domain==CableRoutes.Domain.DISPLAY?"display_no_wire":"switch_no_wire";
        }
        if(cell==null)return "";
        if(!AccessPolicy.canUse(cell.owner(),actor))return "denied";
        if(CableRoutes.neighbours(world,data,wall,domain,color)>=2)return "branch";
        return domain==CableRoutes.Domain.POWER?PowerSockets.concealedFault(world,data,wall,color,pos):"";
    }

    private static String useRear(ServerPlayer player,ServerLevel world,BlockPos pos,net.minecraft.world.level.block.state.BlockState state,
            CableRoutes.Domain domain,int color,ItemStack off){
        return useRear(player,world,pos,state,domain,color,off,-1);
    }

    private static String useRear(ServerPlayer player,ServerLevel world,BlockPos pos,BlockState state,
            CableRoutes.Domain domain,int color,ItemStack off,int slot){
        var data=NativeWireData.at(world);
        if(slot<0 && mountedDistributor(state) && off.isEmpty())return "";
        if(slot<0 && !mountedDistributor(state) && off.isEmpty() && !player.isShiftKeyDown()){
            if(!AccessPolicy.allowed(world,pos.relative(CableRoutes.back(state)),player.getUUID()))return "denied";
            var port=rearPort(pos,state,domain,color);
            var prior=data.binding(port);
            if(prior==null)return "rear_reel";
            if(!AccessPolicy.canUse(prior.owner(),player.getUUID()))return "denied";
            reportRear(player,world,port,domain,prior.color());return "";
        }
        String error=rearPlacement(player,world,pos,state,domain,color,slot);
        if(!error.isEmpty())return error;
        if(player.isShiftKeyDown()){
            var prior=slot>=0?data.rearBinding(pos,slot):data.binding(rearPort(pos,state,domain,color));
            if(data.unbind(prior) && prior.paid())give(player,material(domain));
            DisplaySystem.wiringChanged(world,pos);return "unmapped";
        }
        var port=rearPort(pos,state,domain,color);
        var prior=data.binding(port);
        if(prior==null){
            boolean paid=!(state.getBlock() instanceof JackFixtureBlock) && !player.getAbilities().instabuild;
            if(!data.bind(new WireMap.Binding(port,domain,color,player.getUUID(),CableRoutes.id(state),paid,slot)))return "rear_occupied";
            if(paid)off.shrink(1);
            DisplaySystem.wiringChanged(world,pos);
        }
        text(player.getMainHandItem(),"wire_domain",domain.name().toLowerCase(java.util.Locale.ROOT));
        reportRear(player,world,port,domain,color);
        return "";
    }

    private static void reportRear(ServerPlayer player,ServerLevel world,WireMap.Port connector,CableRoutes.Domain domain,int color){
        var tint=Component.translatable("color.minecraft."+DyeColor.byId(color).getName());
        var data=NativeWireData.at(world);
        BlockPos wall=connector.pos().relative(CableRoutes.back(world.getBlockState(connector.pos())));
        if(data.cell(wall,domain,color)==null){
            var binding=data.binding(connector);
            PlayerFeedback.actionBar(player,binding!=null && binding.slot()>=0?"mainframe.wire.rear_stub":"mainframe.wire.rear_missing",tint);
            return;
        }
        var link=CableRoutes.link(world,connector.pos(),connector.index(),player.getUUID(),domain,p->{});
        if(link==null){
            player.sendSystemMessage(Component.translatable("mainframe.wire.rear_open",tint));
            return;
        }
        switch(link.status()){
            case READY -> PlayerFeedback.actionBar(player,"mainframe.wire.rear_connected",tint,link.destination().toShortString());
            case BRANCHED -> player.sendSystemMessage(Component.translatable("mainframe.wire.branch"));
            default -> player.sendSystemMessage(Component.translatable("mainframe.wire.rear_unavailable",tint));
        }
    }

    static boolean directNeighbour(ServerLevel world,WireMap.Port port,BlockState state,CableRoutes.Domain domain) {
        if(port.jack())return false;
        var n=port.pos().relative(port.face());
        if(!LoadedWorld.loaded(world,n))return false;
        var neighbour=world.getBlockState(n);
        if(domain==CableRoutes.Domain.NETWORK){
            if(CableRoutes.rigidNetwork(neighbour))return true;
            return CableRoutes.endpoint(neighbour,domain) && PortGeometry.allows(neighbour,port.face().getOpposite(),domain)
                    && CableRoutes.adjacentPort(state,port.face(),n,neighbour,domain)!=null;
        }
        if(CableRoutes.id(state).equals("mainframe:display_panel") && state.getBlock()==neighbour.getBlock())return false;
        return CableRoutes.displayPhysical(neighbour,port.face().getOpposite());
    }
    static boolean patchFree(ServerLevel world,WireMap data,WireMap.Port port,BlockState state,CableRoutes.Domain domain,UUID actor){
        if(domain==CableRoutes.Domain.POWER)return PortGeometry.anchor(state,port)>=0 && data.at(port)==null;
        if(domain==CableRoutes.Domain.NETWORK && (MachineAttachment.host(state) || MachineAttachment.part(state))){
            var assembly=MachineAttachment.connection(world,port.pos(),actor);
            if(assembly==null || !CableRoutes.networkSocketAvailable(world,port.pos(),assembly.host()))return false;
        }
        if(LegacySockets.single(state)){
            if(data.attachedLead(port.pos(),domain)!=null)return false;
            for(var face:Direction.values()){
                if(PortGeometry.allows(state,face,domain)
                        && directNeighbour(world,new WireMap.Port(port.pos(),face),state,domain))return false;
            }
        }
        return !(state.getBlock() instanceof NetworkSwitchBlock fixture && !fixture.freestanding() && port.physical())
                && CableRoutes.direct(data,port,state,domain) && !directNeighbour(world,port,state,domain);
    }
    static WireMap.Port targetPort(BlockState state,BlockHitResult hit,CableRoutes.Domain domain){
        if(domain==CableRoutes.Domain.POWER)return PowerSockets.target(state,hit);
        if(!CableRoutes.endpoint(state,domain) || CableRoutes.rigidDomain(state)!=null)return null;
        var face=hit.getDirection();var pos=hit.getBlockPos();
        if(state.getBlock() instanceof JackFixtureBlock fixture){
            if(fixture.domain!=domain)return null;
            if(fixture.freestanding() && face!=JackFixtureBlock.front(state))
                return fixture.rearTarget(state,hit)?new WireMap.Port(pos,face):null;
            if(face==JackFixtureBlock.front(state)){
                int jack=fixture.target(state,hit);
                return jack<0?null:WireMap.Port.jack(pos,jack);
            }
            if(domain==CableRoutes.Domain.NETWORK || !PortGeometry.allows(state,face))return null;
        }else if(!PortGeometry.allows(state,face,domain))return null;
        if(CableRoutes.machine(state) || LegacySockets.precision(state)){
            var port=new WireMap.Port(pos,face);
            var center=PortGeometry.tip(port,CableGeometry.socketAnchor(state,port));
            var delta=hit.getLocation().subtract(center);
            if(Math.abs(delta.dot(JackFixtureBlock.right(face)))>1.25/16
                    || Math.abs(delta.dot(JackFixtureBlock.up(face)))>1.25/16)return null;
        }
        return new WireMap.Port(pos,face);
    }

    static WireMap.Port exposedTarget(BlockState state,BlockHitResult hit){
        var power=PowerSockets.target(state,hit);
        if(power!=null)return power;
        var network=targetPort(state,hit,CableRoutes.Domain.NETWORK);
        return network!=null ? network : targetPort(state,hit,CableRoutes.Domain.DISPLAY);
    }

    static void disconnect(ServerPlayer player,DisconnectCable request){
        if(player.isSpectator() || !(player.level() instanceof ServerLevel world))return;
        double reach=Math.min(8,player.blockInteractionRange());
        if(!WireView.rayLoaded(player,world,reach) || !(player.pick(reach,1,false) instanceof BlockHitResult hit)
                || hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK
                || !request.block().equals(hit.getBlockPos()))return;
        var state=world.getBlockState(hit.getBlockPos());
        var data=NativeWireData.at(world);
        String result=data.fault();
        if(result==null)try(var access=AccessPolicy.interaction(player)){
            result=request.socket()>=DisconnectCable.REAR
                    ? disconnectRear(player,world,data,hit,state,request.socket()-DisconnectCable.REAR)
                    : disconnectExposed(player,world,data,hit,state,request.socket());
        }
        if(result!=null)PlayerFeedback.actionBar(player,"mainframe.wire."+result);
    }

    private static String disconnectExposed(ServerPlayer player,ServerLevel world,WireMap data,BlockHitResult hit,
                                            BlockState state,int socket){
        var port=exposedTarget(state,hit);
        if(port==null || port.index()!=socket)return null;
        var actor=player.getUUID();
        if(!AccessPolicy.mayBuild(player,world,port.pos()) || !CableRoutes.permitted(world,port.pos(),actor))return "denied";
        var lead=data.at(port);
        if(lead!=null && port.equals(targetPort(state,hit,lead.domain()))){
            var far=lead.other(port).pos();
            if(LoadedWorld.loaded(world,far)
                    && (!AccessPolicy.mayBuild(player,world,far) || !CableRoutes.permitted(world,far,actor)))return "denied";
            return removeLead(player,world,data,lead);
        }

        // Older saves can have a cable block attached to a socket instead of a routed lead.
        var cablePos=port.pos().relative(hit.getDirection());
        if(!LoadedWorld.loaded(world,cablePos))return "socket_empty";
        var cable=world.getBlockState(cablePos);
        var domain=CableRoutes.rigidDomain(cable);
        if(domain==null || !port.equals(targetPort(state,hit,domain))
                || !port.equals(CableRoutes.adjacentPort(cable,hit.getDirection().getOpposite(),port.pos(),state,domain))
                || !CableRoutes.direct(data,port,state,domain))return "socket_empty";
        if(!AccessPolicy.mayBuild(player,world,cablePos) || !CableRoutes.permitted(world,cablePos,actor))return "denied";
        return player.gameMode.destroyBlock(cablePos) ? "removed" : "denied";
    }

    private static String disconnectRear(ServerPlayer player,ServerLevel world,WireMap data,BlockHitResult hit,
                                         BlockState state,int socket){
        if(socket>=Direction.values().length*RearSocketLayout.MAX_SLOTS)return null;
        var mount=Direction.values()[socket/RearSocketLayout.MAX_SLOTS];
        int slot=socket%RearSocketLayout.MAX_SLOTS;
        var wall=overlayWall(hit.getBlockPos(),state);
        var pos=wall.relative(mount);
        if(!LoadedWorld.loaded(world,pos) || !LoadedWorld.loaded(world,wall)
                || !(world.getBlockState(pos).getBlock() instanceof JackFixtureBlock fixture))return null;
        if(!AccessPolicy.mayBuild(player,world,pos) || !AccessPolicy.mayBuild(player,world,wall)
                || !CableRoutes.permitted(world,pos,player.getUUID()))return "denied";
        var actual=aimedRearSocket(player,world,wall,fixture.domain);
        if(actual==null || !actual.pos().equals(pos) || actual.slot()!=slot)return null;
        var binding=data.rearBinding(pos,slot);
        if(binding==null)return "socket_empty";
        if(!AccessPolicy.canUse(binding.owner(),player.getUUID()))return "denied";
        if(!data.unbind(binding))return "socket_empty";
        if(binding.paid())give(player,material(binding.domain()));
        DisplaySystem.wiringChanged(world,pos);
        WireView.changed(player);
        return "removed";
    }

    private static String removeLead(ServerPlayer player,ServerLevel world,WireMap data,WireMap.Lead lead){
        var actor=player.getUUID();
        if(!AccessPolicy.canUse(lead.owner(),actor))return "denied";
        for(var pos:PatchShape.cells(lead)){
            if(!AccessPolicy.passiveRouteAllowed(world,pos,actor)
                    || LoadedWorld.loaded(world,pos) && !AccessPolicy.mayBuild(player,world,pos))return "denied";
        }
        if(!data.remove(lead))return "socket_empty";
        if(lead.path()!=null)lead.path().refresh(world);
        refund(lead,stack->give(player,stack));
        DisplaySystem.wiringChanged(world,lead.start().pos());
        DisplaySystem.wiringChanged(world,lead.end().pos());
        WireView.changed(player);
        return "removed";
    }

    static void cancelDraft(ServerPlayer player,InteractionHand hand){
        var stack=player.getItemInHand(hand);
        if(CableDraft.active(player,stack)==null)return;
        CableDraft.clear(player,stack);
        PlayerFeedback.actionBar(player,"mainframe.wire.cancel");
    }

    private static String routeClick(ServerPlayer player,ServerLevel world,BlockHitResult hit,ItemStack stack,CableKind kind){
        var pos=hit.getBlockPos();var state=world.getBlockState(pos);var actor=player.getUUID();
        var data=NativeWireData.at(world);
        if(data.fault()!=null)return data.fault();
        if(!AccessPolicy.mayBuild(player,world,pos) || !CableRoutes.permitted(world,pos,actor))return "denied";
        var draft=CableDraft.active(player,stack);
        var end=targetPort(state,hit,kind.domain);
        if(end==null && (draft==null || kind.patch() || CableRoutes.endpoint(state,CableRoutes.Domain.NETWORK)
                || CableRoutes.endpoint(state,CableRoutes.Domain.DISPLAY) || PowerSockets.endpoint(state))){
            return CableRoutes.endpoint(state,kind.domain)?"aim_socket":
                    kind.domain==CableRoutes.Domain.POWER?"requires_power":kind.domain==CableRoutes.Domain.DISPLAY?"requires_display":"requires_network";
        }
        if(end!=null && (!patchFree(world,data,end,state,kind.domain,actor)
                || !CableRoutes.assemblySocket(world,end,actor)))return "occupied";
        if(draft==null){
            var fresh=new CableDraft(UUID.randomUUID(),StationPlatform.clientDimension(world),kind,end,PortGeometry.anchor(state,end),List.of());
            fresh.sync(player,stack);
            CableTerrain.observe(world,player,fresh);
            return "socket_selected";
        }
        var start=draft.start();
        if(end!=null && end.pos().equals(start.pos()))return "same_socket";
        if(LoadedWorld.loaded(world,start.pos())){
            var origin=world.getBlockState(start.pos());
            if(!CableRoutes.endpoint(origin,kind.domain) || PortGeometry.anchor(origin,start)!=draft.anchor())return "unavailable_route";
            if(!AccessPolicy.mayBuild(player,world,start.pos()) || !CableRoutes.permitted(world,start.pos(),actor))return "denied";
            if(!patchFree(world,data,start,origin,kind.domain,actor) || !CableRoutes.assemblySocket(world,start,actor))return "occupied";
            if(end!=null && kind.domain==CableRoutes.Domain.NETWORK){
                var first=MachineAttachment.connection(world,start.pos(),actor);
                var last=MachineAttachment.connection(world,end.pos(),actor);
                if(first!=null && last!=null && first.host().equals(last.host()))return "same_socket";
            }
        }else if(!CableTerrain.approved(world,draft,start.pos()) || !AccessPolicy.passiveRouteAllowed(world,start.pos(),actor)
                || CableRoutes.machine(CableTerrain.get(world,draft).origin()))return "unavailable_route";
        else if(data.at(start)!=null || data.binding(start)!=null
                || LegacySockets.single(CableTerrain.get(world,draft).origin())
                && data.attachedLead(start.pos(),kind.domain)!=null)return "occupied";
        var pin=end==null?GuidedRoute.target(world,hit,draft,kind,player.getOffhandItem()):null;
        if(pin!=null && !draft.pins().isEmpty() && draft.pins().getLast().position().distanceToSqr(pin.position())<.0025)return "pin_saved";
        if(pin!=null && draft.pins().size()>=CableDraft.MAX_PINS)return "too_many_bends";
        var plan=CableGeometry.plan(world,draft,end,pin);
        if(!plan.error().isEmpty())return kind.patch() && plan.error().equals("hits_wall")?"patch_blocked":plan.error();
        if(plan.points().size()<2)return "unavailable_route";
        // Only previously inspected, server-owned sections may continue through an unloaded chunk.
        for(var cell:CableGeometry.cells(plan.leg(),kind.radius)){
            if(LoadedWorld.loaded(world,cell)){
                if(!AccessPolicy.mayBuild(player,world,cell) || !CableRoutes.permitted(world,cell,actor))return "denied";
            }else{
                if(!CableTerrain.approved(world,draft,cell))return "unavailable_route";
                if(!AccessPolicy.passiveRouteAllowed(world,cell,actor))return "denied";
            }
        }
        if(pin!=null){
            int saved=draft.pins().stream().mapToInt(p->p.approach().size()).sum()+plan.leg().size();
            if(saved>1700)return "too_many_bends";
            int guide=pin.guide();
            if(GuidedRoute.placing(pin)){
                var mount=BlockPos.containing(pin.position());
                if(!AccessPolicy.mayBuild(player,world,mount)
                        || !player.mayUseItemAt(mount,hit.getDirection(),player.getOffhandItem()))return "denied";
                player.getOffhandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player,InteractionHand.OFF_HAND,hit));
                var placed=world.getBlockState(mount);
                if(!(placed.getBlock() instanceof CableFittings.Clip)
                        || placed.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)!=pin.face())return "unavailable_route";
                if(!ClipGrid.mounted(world,mount,placed,GuidedRoute.membership(pin)))return "unavailable_route";
                guide&=~ClipGrid.PENDING;
            }
            var pins=new ArrayList<>(draft.pins());pins.add(new CableGeometry.Pin(pin.position(),pin.face(),plan.leg(),guide));
            new CableDraft(draft.token(),draft.dimension(),kind,start,draft.anchor(),List.copyOf(pins)).sync(player,stack);
            return "pin_saved";
        }
        var path=new CablePath(kind,plan.points(),start.pos(),end.pos(),GuidedRoute.guides(draft.pins()));
        for(var cell:path.cells)if(!AccessPolicy.passiveRouteAllowed(world,cell,actor)
                || LoadedWorld.loaded(world,cell) && !AccessPolicy.mayBuild(player,world,cell))return "denied";
        var lead=new WireMap.Lead(start,end,kind.domain,actor,!player.getAbilities().instabuild,draft.anchor(),PortGeometry.anchor(state,end),path);
        int needed=kind.itemsFor(plan.length());
        if(lead.paid() && inventoryUnits(player,stack,needed,false)<needed){
            PlayerFeedback.actionBar(player,"mainframe.wire.more_cable",needed);return "";
        }
        if(!data.add(lead))return "occupied";
        path.refresh(world);
        CableDraft.clear(player,stack);
        if(lead.paid())inventoryUnits(player,stack,needed,true);
        DisplaySystem.wiringChanged(world,start.pos());DisplaySystem.wiringChanged(world,end.pos());WireView.changed(player);
        return "joined";
    }

    static int inventoryUnits(net.minecraft.world.entity.player.Player player,ItemStack hand,int needed,boolean charge){
        var item=hand.getItem();
        int used=takeUnits(hand,needed,charge);
        var offhand=player.getOffhandItem();
        if(offhand!=hand && offhand.is(item))used+=takeUnits(offhand,needed-used,charge);
        var inventory=player.getInventory();
        for(int slot=0;slot<inventory.getContainerSize() && used<needed;slot++){
            var stack=inventory.getItem(slot);
            if(stack!=hand && stack!=offhand && stack.is(item))used+=takeUnits(stack,needed-used,charge);
        }
        return used;
    }

    private static int takeUnits(ItemStack stack,int limit,boolean charge){
        int count=Math.min(limit,stack.getCount());
        if(charge && count>0)stack.shrink(count);
        return count;
    }
    private static void refund(WireMap.Lead lead,java.util.function.Consumer<ItemStack> deliver){
        if(!lead.paid())return;
        var item=lead.kind().item();
        for(int left=lead.units();left>0;left-=item.getMaxStackSize())
            deliver.accept(item.copyWithCount(Math.min(left,item.getMaxStackSize())));
    }
    private static void give(ServerPlayer player,ItemStack material) {
        player.addItem(material);
        if(!material.isEmpty())player.drop(material,false);
    }
    static ItemStack material(CableRoutes.Domain d) {return new ItemStack(WireRegistration.reel(d));}
}
