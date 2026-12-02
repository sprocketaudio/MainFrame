package net.sprocketgames.basecontrol.hardware.wiring;

import net.sprocketgames.basecontrol.runtime.LoadedWorld;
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
import net.sprocketgames.basecontrol.hardware.HardwareBlocks;
import net.sprocketgames.basecontrol.hardware.display.DisplaySystem;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;
import net.sprocketgames.basecontrol.runtime.PlayerFeedback;
import net.sprocketgames.basecontrol.terminal.StationPlatform;

public final class Wiring {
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
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW,Wiring::use);
        NeoForge.EVENT_BUS.addListener((BlockEvent.NeighborNotifyEvent e)->observe(e));
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e)->observe(e));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH,Wiring::validateRigidPlacement);
        NeoForge.EVENT_BUS.addListener(Wiring::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.ChunkEvent.Load e)->{
            if(e.getLevel() instanceof ServerLevel level && level.getServer().isSameThread())PhysicalChanges.loaded(level,e.getChunk());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{pending.clear();detached.clear();cutHosts.clear();PhysicalChanges.stopped();});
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
        var domain=CableRoutes.rigidDomain(event.getPlacedBlock());
        if(domain==null)return;
        var data=NativeWireData.at(world);
        for(var side:Direction.values()){
            var pos=event.getPos().relative(side);
            if(!LoadedWorld.loaded(world,pos))continue;
            var state=world.getBlockState(pos);
            if(state.getBlock() instanceof JackFixtureBlock fixture && fixture.domain==domain
                    && JackFixtureBlock.front(state)==side.getOpposite()
                    && data.at(WireMap.Port.jack(pos,0))!=null){
                event.setCanceled(true);
                if(event.getEntity() instanceof ServerPlayer player)PlayerFeedback.actionBar(player,"basecontrol.wire.occupied");
                return;
            }
        }
    }
    static void hostChanged(ServerLevel world,BlockPos pos,net.minecraft.world.level.block.state.BlockState state,WireMap data) {
        var hosts=data.atHost(pos);
        if(!data.watches(pos))return;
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
        for(var cell:data.cellsIn(p.getMinBlockX()>>4,p.getMinBlockZ()>>4)) {
            var change=new Change(world,cell.pos());
            if(cutHosts.containsKey(change))pending.add(change);
            else hostChanged(world,cell.pos(),chunk.getBlockState(cell.pos()),data);
        }
    }
    static void observe(BlockEvent e) {
        if(!(e.getLevel() instanceof ServerLevel world) || !world.getServer().isSameThread())return;
        var pos=e.getPos().immutable();var data=NativeWireData.at(world);
        if(!data.watches(pos))return;
        var change=new Change(world,pos);
        pending.add(change);
        if(!LoadedWorld.loaded(world,pos))return;
        var state=world.getBlockState(pos);
        for(var lead:data.leadsAt(pos))
            if((lead.start().pos().equals(pos)||lead.end().pos().equals(pos)) && !CableRoutes.endpoint(state,lead.domain()))
                detached.computeIfAbsent(change,k->new HashSet<>()).add(lead);
    }
    private static void tick(ServerTickEvent.Post e) {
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
                boolean end=lead.start().pos().equals(pos)||lead.end().pos().equals(pos);
                boolean broken=removed!=null && removed.contains(lead) || end && !CableRoutes.endpoint(state,lead.domain());
                if(!broken && PatchShape.cells(lead).stream().allMatch(p -> LoadedWorld.loaded(world,p)))broken=!PatchShape.clear(world,lead);
                if(broken && data.remove(lead)) {
                    if(lead.paid())Block.popResource(world,pos,leadItem(lead.domain())); updated=true;
                }
            }
            if(updated)DisplaySystem.wiringChanged(world,pos);
        }
    }
    private static void use(PlayerInteractEvent.RightClickBlock e) {
        if(e.isCanceled() || e.getFace()==null || e.getEntity().isSpectator())return;
        var tool=e.getEntity().getMainHandItem();
        var rigid=rigidStack(tool);
        if(rigid!=null && e.getHand()==InteractionHand.MAIN_HAND && e.getLevel().hasChunkAt(e.getPos())){
            var state=e.getLevel().getBlockState(e.getPos());
            if(state.getBlock() instanceof JackFixtureBlock fixture && fixture.domain==rigid && e.getFace()==JackFixtureBlock.front(state)
                    && fixture.target(state,e.getHitVec())!=0)consume(e);
            return;
        }
        boolean wire=tool.is(WireRegistration.TOOL.get());
        boolean patch=tool.is(WireRegistration.PATCH.get())||tool.is(WireRegistration.DISPLAY_PATCH.get());
        if(!wire && !patch)return;
        if(!e.getLevel().hasChunkAt(e.getPos()))return;
        var state=e.getLevel().getBlockState(e.getPos());
        if(wire && HardwareBlocks.isTrace(state)){
            if(e.getHand()==InteractionHand.MAIN_HAND && e.getEntity() instanceof ServerPlayer player
                    && e.getLevel() instanceof ServerLevel world)finish(e,player,HardwareBlocks.toggleTrace(world,player,e.getHitVec()));
            else consume(e);
            return;
        }
        var offhand=e.getEntity().getOffhandItem();
        if(wire && HardwareBlocks.isTerminal(state.getBlock())){
            if(!e.getEntity().isShiftKeyDown() || !offhand.isEmpty() || !(e.getLevel() instanceof ServerLevel world)
                    || NativeWireData.at(world).at(new WireMap.Port(e.getPos(),e.getFace()))==null)return;
        }
        boolean exposed=wire && exposedCable(offhand);
        if(wire && offhand.getItem() instanceof net.minecraft.world.item.BlockItem && !exposed)return;
        boolean installing=wire && (exposed || offhand.is(WireRegistration.CONCEALED_NETWORK.get())
                || offhand.is(WireRegistration.CONCEALED_DISPLAY.get()));
        if (!installing && e.getHand()!=InteractionHand.MAIN_HAND) return;
        if (!(e.getEntity() instanceof ServerPlayer player) || !(e.getLevel() instanceof ServerLevel world)) {
            if (installing) consume(e);
            return;
        }
        if (e.getHand()!=InteractionHand.MAIN_HAND) { consume(e); return; }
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
            if(patch && !player.isShiftKeyDown() && jack<0){consume(e);return;}
            if(jack>=0)port=WireMap.Port.jack(p,jack);
            if(wire && player.isShiftKeyDown() && offhand.isEmpty() && jack<0){
                finish(e,player,reverse(player,world,p,state,data));
                return;
            }
        }
        result=patch?attach(player,world,port,tool):tool(player,world,port,tool);
        if(data.revision!=before)WireView.changed(player);
        if(result!=null)finish(e,player,result);
    }
    private static void finish(PlayerInteractEvent.RightClickBlock e,ServerPlayer p,String result) {
        String key="basecontrol.wire."+result;
        switch(result){
            case "" -> { }
            case "save_older","save_newer","save_unreadable","branch","rear_occupied" ->
                    p.sendSystemMessage(Component.translatable(key));
            default -> PlayerFeedback.actionBar(p,key);
        }
        consume(e);
    }
    private static String reverse(ServerPlayer player,ServerLevel world,BlockPos pos,BlockState state,WireMap data){
        var front=JackFixtureBlock.front(state);
        if(!AccessPolicy.mayBuild(player,world,pos) || !AccessPolicy.mayBuild(player,world,pos.relative(front.getOpposite())))
            return "denied";
        if(CableRoutes.fixtureWired(world,pos,state) || !data.bindingsAt(pos).isEmpty() || data.leadsAt(pos).stream().anyMatch(lead->lead.start().pos().equals(pos) || lead.end().pos().equals(pos)))
            return state.getBlock() instanceof DisplayJunctionBlock?"display_connected":"switch_connected";
        var reverse=state.cycle(JackFixtureBlock.REVERSED);
        world.setBlockAndUpdate(pos,reverse);
        boolean reversed=reverse.getValue(JackFixtureBlock.REVERSED);
        if(state.getBlock() instanceof DisplayJunctionBlock)return reversed?"display_reversed":"display_normal";
        return reversed?"switch_reversed":"switch_normal";
    }
    private static void consume(PlayerInteractEvent.RightClickBlock e) {
        e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
    }
    private static boolean exposedCable(ItemStack stack) {
        if (!(stack.getItem() instanceof net.minecraft.world.item.BlockItem block)) return false;
        return switch (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString()) {
            case "basecontrol:network_cable", "basecontrol:display_cable", "basecontrol:fibre_cable" -> true;
            default -> false;
        };
    }
    static CableRoutes.Domain rigidStack(ItemStack stack){
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem block
                ?CableRoutes.rigidDomain(block.getBlock().defaultBlockState()):null;
    }
    private static void text(ItemStack stack,String key,String value) {
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.putString(key,value));
    }
    static int color(ItemStack tool) {
        try {return Math.clamp(Integer.parseInt(StationPlatform.text(tool,"wire_color")),0,15);}
        catch(NumberFormatException ex){return 0;}
    }
    static void cycle(ServerPlayer player,int delta) {
        var tool=player.getMainHandItem();
        if(!player.isSpectator() && tool.is(WireRegistration.TOOL.get()) && Math.abs(delta)==1)
            text(tool,"wire_color",Integer.toString(Math.floorMod(color(tool)+delta,16)));
    }
    static CableRoutes.Domain family(ItemStack tool,ItemStack off) {
        if(off.is(WireRegistration.CONCEALED_DISPLAY.get()))return CableRoutes.Domain.DISPLAY;
        if(off.is(WireRegistration.CONCEALED_NETWORK.get()))return CableRoutes.Domain.NETWORK;
        return "display".equals(StationPlatform.text(tool,"wire_domain"))?CableRoutes.Domain.DISPLAY:CableRoutes.Domain.NETWORK;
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
        if(existing!=null && !AccessPolicy.teammate(existing.owner(),actor))return "denied";
        if(player.isShiftKeyDown() && existing!=null)return "";
        if(!concealedHost(world,pos,state))return "host";
        if(player.isShiftKeyDown())return "empty";
        if(!player.getOffhandItem().is(material(domain).getItem()))return "reel";
        if(existing!=null)return "occupied";
        for(var side:Direction.values()) {
            var n=pos.relative(side);var neighbour=data.cell(n,domain,color);
            if(neighbour!=null) {
                if(!AccessPolicy.allowed(world,n,actor) || !AccessPolicy.teammate(neighbour.owner(),actor))return "denied";
                if(CableRoutes.neighbours(world,data,n,domain,color)>=2)return "branch";
            }
        }
        return CableRoutes.neighbours(world,data,pos,domain,color)>2?"branch":"";
    }
    private static String tool(ServerPlayer player,ServerLevel world,WireMap.Port port,ItemStack tool) {
        var data=NativeWireData.at(world);var actor=player.getUUID();var pos=port.pos();var state=world.getBlockState(pos);
        var off=player.getOffhandItem();var dye=DyeColor.getColor(off);
        if(dye!=null){
            text(tool,"wire_color",Integer.toString(dye.getId()));
            PlayerFeedback.actionBar(player,"basecontrol.wire.color",
                    Component.translatable("color.minecraft."+dye.getName()));
            return "";
        }
        int color=color(tool);
        var lead=data.at(port);
        if(lead==null && PortGeometry.sensor(state))lead=sensorLead(data,state,pos);
        if(player.isShiftKeyDown() && lead!=null && off.isEmpty()) {
            if(!AccessPolicy.teammate(lead.owner(),actor) || PatchShape.cells(lead).stream().anyMatch(p->!AccessPolicy.allowed(world,p,actor)))return "denied";
            if(data.remove(lead) && lead.paid())give(player,leadItem(lead.domain()));
            DisplaySystem.wiringChanged(world,pos);return "removed";
        }
        if(port.jack() && player.isShiftKeyDown() && off.isEmpty())return "empty";
        var connector=connectorDomain(state);
        if(connector!=null)return useRear(player,world,pos,state,connector,color,off);
        var domain=family(tool,off);
        text(tool,"wire_domain",domain==CableRoutes.Domain.DISPLAY?"display":"network");
        String fault=placement(player,world,pos,domain,color);
        if(!fault.isEmpty())return fault;
        var existing=data.cell(pos,domain,color);
        if(player.isShiftKeyDown()) {
            if(existing==null)return "empty";
            if(!AccessPolicy.teammate(existing.owner(),actor))return "denied";
            if(data.remove(existing) && existing.paid())give(player,material(domain));
            DisplaySystem.wiringChanged(world,pos);return "removed";
        }
        if(!data.add(new WireMap.Cell(pos,domain,color,actor,CableRoutes.id(state),!player.getAbilities().instabuild)))return "occupied";
        if(!player.getAbilities().instabuild)off.shrink(1);
        DisplaySystem.wiringChanged(world,pos);return "installed";
    }
    static CableRoutes.Domain targetDomain(BlockGetter world,BlockPos pos,BlockState state,CableRoutes.Domain selected){
        var connector=connectorDomain(state);
        return connector!=null?connector:concealedHost(world,pos,state)?selected:null;
    }

    private static boolean concealedHost(BlockGetter world,BlockPos pos,BlockState state){
        return !state.hasBlockEntity()
                && !SOLID_MACHINERY.contains(state.getBlock())
                && !net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("basecontrol")
                && state.isCollisionShapeFullBlock(world,pos);
    }

    private static CableRoutes.Domain connectorDomain(BlockState state){
        for(var domain:CableRoutes.Domain.values())if(CableRoutes.socket(state,domain) || CableRoutes.distributor(state,domain))return domain;
        return null;
    }

    private static WireMap.Port rearPort(BlockPos pos,net.minecraft.world.level.block.state.BlockState state,CableRoutes.Domain domain,int color){
        return CableRoutes.socket(state,domain)?new WireMap.Port(pos,CableRoutes.back(state)):WireMap.Port.rear(pos,color);
    }

    private static String rearPlacement(ServerPlayer player,ServerLevel world,BlockPos pos,
            net.minecraft.world.level.block.state.BlockState state,CableRoutes.Domain domain,int color){
        var data=NativeWireData.at(world);
        if(data.fault()!=null)return data.fault();
        var actor=player.getUUID();var wall=pos.relative(CableRoutes.back(state));
        if(!AccessPolicy.mayBuild(player,world,pos) || !AccessPolicy.mayBuild(player,world,wall)
                || !CableRoutes.permitted(world,pos,actor))return "denied";
        var prior=data.binding(rearPort(pos,state,domain,color));
        if(prior!=null && !AccessPolicy.teammate(prior.owner(),actor))return "denied";
        if(!player.getOffhandItem().isEmpty() && !player.getOffhandItem().is(material(domain).getItem()))return "rear_reel";
        if(player.isShiftKeyDown())return prior==null || prior.color()!=color?"unmapped":"";
        if(!player.getOffhandItem().is(material(domain).getItem()))return "rear_reel";
        if(prior!=null)return prior.color()==color?"":"rear_occupied";
        var cell=data.cell(wall,domain,color);
        if(state.getBlock() instanceof JackFixtureBlock fixture){
            if(data.bindingsAt(pos).size()>=fixture.rearCount(state))
                return domain==CableRoutes.Domain.DISPLAY?"display_rear_full":"switch_rear_full";
            if(!LoadedWorld.loaded(world,wall) || cell==null || !CableRoutes.hostMatches(world,wall,cell))
                return domain==CableRoutes.Domain.DISPLAY?"display_no_wire":"switch_no_wire";
        }
        if(cell==null)return "";
        if(!AccessPolicy.teammate(cell.owner(),actor))return "denied";
        return CableRoutes.neighbours(world,data,wall,domain,color)>=2?"branch":"";
    }

    private static String useRear(ServerPlayer player,ServerLevel world,BlockPos pos,net.minecraft.world.level.block.state.BlockState state,
            CableRoutes.Domain domain,int color,ItemStack off){
        var data=NativeWireData.at(world);
        var port=rearPort(pos,state,domain,color);
        var prior=data.binding(port);
        if(off.isEmpty() && !player.isShiftKeyDown()){
            if(prior==null)return "rear_reel";
            if(!AccessPolicy.teammate(prior.owner(),player.getUUID()))return "denied";
            reportRear(player,world,port,domain,prior.color());return "";
        }
        String error=rearPlacement(player,world,pos,state,domain,color);
        if(!error.isEmpty())return error;
        if(player.isShiftKeyDown()){
            if(data.unbind(prior) && prior.paid())give(player,material(domain));
            DisplaySystem.wiringChanged(world,pos);return "unmapped";
        }
        if(prior==null){
            boolean paid=!(state.getBlock() instanceof JackFixtureBlock) && !player.getAbilities().instabuild;
            if(!data.bind(new WireMap.Binding(port,domain,color,player.getUUID(),CableRoutes.id(state),paid)))return "rear_occupied";
            if(paid)off.shrink(1);
            DisplaySystem.wiringChanged(world,pos);
        }
        text(player.getMainHandItem(),"wire_domain",domain==CableRoutes.Domain.DISPLAY?"display":"network");
        reportRear(player,world,port,domain,color);
        return "";
    }

    private static void reportRear(ServerPlayer player,ServerLevel world,WireMap.Port connector,CableRoutes.Domain domain,int color){
        var tint=Component.translatable("color.minecraft."+DyeColor.byId(color).getName());
        var data=NativeWireData.at(world);
        BlockPos wall=connector.pos().relative(CableRoutes.back(world.getBlockState(connector.pos())));
        if(data.cell(wall,domain,color)==null){
            PlayerFeedback.actionBar(player,"basecontrol.wire.rear_missing",tint);
            return;
        }
        var link=CableRoutes.link(world,connector.pos(),connector.index(),player.getUUID(),domain,p->{});
        if(link==null){
            player.sendSystemMessage(Component.translatable("basecontrol.wire.rear_open",tint));
            return;
        }
        switch(link.status()){
            case READY -> PlayerFeedback.actionBar(player,"basecontrol.wire.rear_connected",tint,link.destination().toShortString());
            case BRANCHED -> player.sendSystemMessage(Component.translatable("basecontrol.wire.branch"));
            default -> player.sendSystemMessage(Component.translatable("basecontrol.wire.rear_unavailable",tint));
        }
    }

    private static boolean directNeighbour(ServerLevel world,WireMap.Port port,BlockState state,CableRoutes.Domain domain) {
        if(port.jack())return port.jackIndex()==0 && CableRoutes.rigidAttached(world,port.pos(),state);
        var n=port.pos().relative(port.face());
        if(!LoadedWorld.loaded(world,n))return false;
        var neighbour=world.getBlockState(n);
        if(domain==CableRoutes.Domain.NETWORK){
            if(CableRoutes.rigidNetwork(neighbour))return true;
            return CableRoutes.endpoint(neighbour,domain)
                    && CableRoutes.adjacentPort(state,port.face(),n,neighbour,domain)!=null;
        }
        return CableRoutes.endpoint(neighbour,domain) || CableRoutes.id(neighbour).equals("basecontrol:display_cable");
    }
    private static WireMap.Lead sensorLead(WireMap data,BlockState state,BlockPos pos){
        var fixed=data.at(new WireMap.Port(pos,PortGeometry.sensorExit(state)));
        if(fixed!=null)return fixed;
        for(var face:Direction.values()){
            var existing=data.at(new WireMap.Port(pos,face));
            if(existing!=null)return existing;
        }
        return null;
    }
    private static boolean patchFree(ServerLevel world,WireMap data,WireMap.Port port,BlockState state,CableRoutes.Domain domain){
        return CableRoutes.direct(data,port,state,domain) && !directNeighbour(world,port,state,domain)
                && (!PortGeometry.sensor(state) || sensorLead(data,state,port.pos())==null);
    }
    private static String attach(ServerPlayer player,ServerLevel world,WireMap.Port end,ItemStack stack) {
        var data=NativeWireData.at(world);var domain=stack.is(WireRegistration.PATCH.get())?CableRoutes.Domain.NETWORK:CableRoutes.Domain.DISPLAY;
        if(player.isShiftKeyDown()){text(stack,"patch_start","");return "cancel";}
        var state=world.getBlockState(end.pos());
        if(!CableRoutes.endpoint(state,domain))return "endpoint";
        end=PortGeometry.patchPort(state,end);
        if(!patchFree(world,data,end,state,domain))return "occupied";
        String selected=StationPlatform.text(stack,"patch_start"),dimension=StationPlatform.dimension(world);
        if(selected.isEmpty()){
            text(stack,"patch_start",dimension+"|"+end.pos().asLong()+"|"+end.index());
            if(end.jack()){
                PlayerFeedback.actionBar(player,"basecontrol.wire.jack_selected",end.jackIndex()+1);
                return "";
            }
            if(PortGeometry.sensor(state)){
                PlayerFeedback.actionBar(player,"basecontrol.wire.sensor_selected");
                return "";
            }
            PlayerFeedback.actionBar(player,"basecontrol.wire.first",
                    Component.translatable("basecontrol.wire.face."+end.face().getName()),end.pos().toShortString());
            return "";
        }
        var pieces=selected.split("\\|",-1);
        if(pieces.length!=3 || !pieces[0].equals(dimension)){text(stack,"patch_start","");return "cancel";}
        WireMap.Port start;
        try{start=new WireMap.Port(BlockPos.of(Long.parseLong(pieces[1])),Integer.parseInt(pieces[2]));}
        catch(IllegalArgumentException ex){text(stack,"patch_start","");return "cancel";}
        if(start.index()<0 || start.index()>=WireMap.Port.COUNT){text(stack,"patch_start","");return "cancel";}
        if(start.pos().distSqr(end.pos())>100 || !LoadedWorld.loaded(world,start.pos()))return "range";
        if(!CableRoutes.permitted(world,start.pos(),player.getUUID())
                || !AccessPolicy.mayBuild(player,world,start.pos()) || !AccessPolicy.mayBuild(player,world,end.pos()))return "denied";
        var from=world.getBlockState(start.pos());
        if(!CableRoutes.endpoint(from,domain))return "endpoint";
        start=PortGeometry.patchPort(from,start);
        if(!patchFree(world,data,start,from,domain))return "occupied";
        var lead=new WireMap.Lead(start,end,domain,player.getUUID(),!player.getAbilities().instabuild,
                PortGeometry.anchor(from,start),PortGeometry.anchor(state,end));
        if(!PatchShape.inRange(lead))return "range";
        for(var p:PatchShape.cells(lead))if(!LoadedWorld.loaded(world,p) || !CableRoutes.permitted(world,p,player.getUUID()))return "denied";
        var obstruction=PatchShape.obstruction(world,lead);
        if(obstruction!=null){
            player.sendSystemMessage(Component.translatable("basecontrol.wire.blocked",
                    world.getBlockState(obstruction).getBlock().getName(),obstruction.toShortString()));
            return "";
        }
        if(!data.add(lead))return "occupied";
        text(stack,"patch_start","");if(lead.paid())stack.shrink(1);
        DisplaySystem.wiringChanged(world,start.pos());DisplaySystem.wiringChanged(world,end.pos());
        return "joined";
    }
    private static void give(ServerPlayer player,ItemStack material) {
        if(!player.addItem(material))player.drop(material,false);
    }
    static ItemStack material(CableRoutes.Domain d) {return WireRegistration.cable(d);}
    static ItemStack leadItem(CableRoutes.Domain d) {return new ItemStack(d==CableRoutes.Domain.DISPLAY?WireRegistration.DISPLAY_PATCH.get():WireRegistration.PATCH.get());}
}
