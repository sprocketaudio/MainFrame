package net.sprocketgames.mainframe.hardware;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;
import net.sprocketgames.mainframe.hardware.wiring.Wiring;

public final class Motherboard {
    static Block tile;
    private record Area(ServerLevel world, BlockPos first, BlockPos last, BlockPos anchor) {}
    private static final class Job {
        final Area area; final List<BlockPos> cells; final Set<BlockPos> owners, watched;
        int cursor,placed; BlockPos conflict,writing;
        Job(Area area,List<BlockPos> cells,Ownership ownership){this.area=area;this.cells=cells;this.owners=ownership.controls();this.watched=ownership.watched();}
        boolean contains(BlockPos p){
            var a=area.first();var b=area.last();
            return p.getY()==a.getY() && p.getX()>=Math.min(a.getX(),b.getX()) && p.getX()<=Math.max(a.getX(),b.getX())
                    && p.getZ()>=Math.min(a.getZ(),b.getZ()) && p.getZ()<=Math.max(a.getZ(),b.getZ());
        }
    }
    private record Watch(ServerLevel world,BlockPos anchor,int layout,int stage,int orientation){}
    private static final Map<UUID,Watch> guidance=new HashMap<>();
    private static final Map<UUID,Area> selections=new HashMap<>();
    private static final LinkedHashMap<UUID,Job> jobs=new LinkedHashMap<>();
    private static final Map<UUID,Long> requests=new HashMap<>();
    private Motherboard() {}
    static Block tile(Properties properties) { return tile=new Block(properties); }
    static int patternIndex(BlockPos pos) { return (pos.getZ() & 7) * 8 + (pos.getX() & 7); }
    static void install(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar("1").playBidirectional(BoardPacket.TYPE,BoardPacket.CODEC,
                (packet,ctx)->{if(ctx.player() instanceof ServerPlayer p) request(p,packet); else BoardGuide.receive(packet);}));
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,Motherboard::use);
        NeoForge.EVENT_BUS.addListener(Motherboard::tick);
        net.sprocketgames.mainframe.hardware.wiring.PhysicalChanges.listen((world,pos,state)->{
            for(var job:jobs.values())if(job.area.world()==world && !pos.equals(job.writing)) {
                int plane=job.area.first().getY();
                if (job.contains(pos) || pos.getY()==plane && job.watched.contains(pos)
                        || HardwareBlocks.isControl(state.getBlock()) && pos.getY()>plane && pos.getY()<=plane+HardwareSurvey.MAX_CPU_WIDTH
                        && job.watched.contains(new BlockPos(pos.getX(),plane,pos.getZ()))) job.conflict=pos.immutable();
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{selections.clear();jobs.clear();requests.clear();guidance.clear();});
    }
    private static void forget(UUID player) {selections.remove(player);jobs.remove(player);requests.remove(player);guidance.remove(player);}
    private static void msg(ServerPlayer p,String key,Object...args) {p.sendSystemMessage(Component.translatable("mainframe.board."+key,args));}
    private static boolean authorised(ServerPlayer player,ServerLevel level,BlockPos pos) {
        return player.level()==level && level.hasChunkAt(pos) && AccessPolicy.allowed(level,pos,player.getUUID())
                && HardwareBlocks.isControl(level.getBlockState(pos).getBlock())
                && level.getBlockEntity(pos) instanceof CpuEntity cpu && AccessPolicy.teammate(cpu.ownerId(),player.getUUID());
    }
    private static void use(PlayerInteractEvent.RightClickBlock e) {
        if(e.isCanceled() || e.getHand()!=InteractionHand.MAIN_HAND || e.getEntity().isSpectator() || e.getFace()==null)return;
        var p=e.getEntity(); var pos=e.getPos(); var state=e.getLevel().getBlockState(pos);
        boolean open=HardwareBlocks.isControl(state.getBlock()) && p.isShiftKeyDown() && HardwareBlocks.bothHandsEmpty(p);
        boolean corner=p.isShiftKeyDown() && p.getMainHandItem().is(tile.asItem()) && !HardwareBlocks.hasMachineMenu(state);
        if(!open && !corner)return;
        e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
        if(!(p instanceof ServerPlayer actor) || !(actor.level() instanceof ServerLevel world))return;
        if(open){
            if(!authorised(actor,world,pos)){msg(actor,"denied",pos.toShortString());return;}
            var cpu=(CpuEntity)world.getBlockEntity(pos);
            PacketDistributor.sendToPlayer(actor,new BoardPacket(BoardPacket.Action.OPEN,pos,pos,cpu.guideLayout,0,cpu.guideOrientation));
            return;
        }
        if(!actor.getAbilities().mayBuild || jobs.containsKey(actor.getUUID()))return;
        var target=state.is(tile)?pos:pos.relative(e.getFace());
        var area=selections.get(actor.getUUID());
        if(area==null || area.world()!=world){
            selections.put(actor.getUUID(),new Area(world,target,null,null));
            send(actor,BoardPacket.Action.FOOTPRINT,target,target,0,0);
            PlayerFeedback.actionBar(actor,"mainframe.board.first",target.toShortString());return;
        }
        if(area.last()!=null && target.equals(area.last())){confirm(actor,area);return;}
        if(target.getY()!=area.first().getY() || Math.abs(target.getX()-area.first().getX())>=32 || Math.abs(target.getZ()-area.first().getZ())>=32){
            selections.remove(actor.getUUID());send(actor,BoardPacket.Action.HIDE,pos,pos,0,0);msg(actor,"bounds");return;
        }
        preview(actor,new Area(world,area.first(),target,null));
    }
    static void send(ServerPlayer player,BoardPacket.Action action,BlockPos pos,BlockPos end,int layout,int stage) {
        PacketDistributor.sendToPlayer(player,new BoardPacket(action,pos,end,layout,stage));
    }
    private static void request(ServerPlayer player,BoardPacket packet) {
        if(!(player.level() instanceof ServerLevel world) || player.isSpectator() || !player.getAbilities().mayBuild
                || player.distanceToSqr(packet.anchor().getCenter())>64 || !authorised(player,world,packet.anchor())
                || packet.layout()>=BoardLayout.values().length || packet.stage()>BoardLayout.Stage.values().length)return;
        long now=world.getGameTime();
        if(Objects.equals(requests.put(player.getUUID(),now),now))return;
        var cpu=(CpuEntity)world.getBlockEntity(packet.anchor()); var layout=BoardLayout.values()[packet.layout()];
        var origin=packet.anchor();
        switch(packet.action()){
            case APPLY -> {
                var watch=new Watch(world,origin,layout.ordinal(),packet.stage(),cpu.guideOrientation);
                boolean hide=layout==BoardLayout.CUSTOM || watch.equals(guidance.get(player.getUUID()));
                if(!hide && !visible(player,watch)){msg(player,"denied",origin.toShortString());return;}
                if(hide)guidance.remove(player.getUUID());else guidance.put(player.getUUID(),watch);
                cpu.guideLayout=layout.ordinal(); cpu.setChanged();
                PacketDistributor.sendToPlayer(player,new BoardPacket(hide?BoardPacket.Action.HIDE:BoardPacket.Action.GUIDE,
                        origin,origin,layout.ordinal(),packet.stage(),cpu.guideOrientation));
            }
            case PREVIEW -> {
                if(layout!=BoardLayout.CUSTOM)preview(player,guidedArea(world,origin,layout,cpu.guideOrientation));
            }
            case CONFIRM -> {
                var area=selections.get(player.getUUID());
                if(layout!=BoardLayout.CUSTOM && guidedArea(world,origin,layout,cpu.guideOrientation).equals(area))confirm(player,area);
                else msg(player,"preview_first");
            }
            default -> {}
        }
    }
    private static Area guidedArea(ServerLevel world,BlockPos control,BoardLayout layout,int orientation){
        var a=layout.worldPosition(control,BlockPos.ZERO,orientation);
        var b=layout.worldPosition(control,new BlockPos(layout.width-1,0,layout.depth-1),orientation);
        return new Area(world,a,b,control);
    }
    private static boolean visible(ServerPlayer player,Watch watch){
        if(!authorised(player,watch.world(),watch.anchor()) || player.distanceToSqr(watch.anchor().getCenter())>4096)return false;
        var layout=BoardLayout.values()[watch.layout()];
        var area=guidedArea(watch.world(),watch.anchor(),layout,watch.orientation());
        int x=Math.min(area.first().getX(),area.last().getX()),z=Math.min(area.first().getZ(),area.last().getZ());
        int maxX=Math.max(area.first().getX(),area.last().getX()),maxZ=Math.max(area.first().getZ(),area.last().getZ());
        for(int cx=x>>4;cx<=maxX>>4;cx++)for(int cz=z>>4;cz<=maxZ>>4;cz++){
            if(!AccessPolicy.allowed(watch.world(),new BlockPos(Math.max(x,cx<<4),watch.anchor().getY(),Math.max(z,cz<<4)),player.getUUID()))return false;
        }
        return true;
    }
    private static String fault(ServerPlayer p,Area area,BlockPos pos) {
        var world=area.world();
        if(world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)
                || !AccessPolicy.mayBuild(p,world,pos))return "denied";
        var state=world.getBlockState(pos);
        if(state.is(tile))return null;
        if(!state.isAir() || world.getBlockEntity(pos)!=null || Wiring.occupied(world,pos))return "occupied";
        return null;
    }
    private static List<BlockPos> preflight(ServerPlayer p,Area area) {
        if(p.level()!=area.world() || !p.getAbilities().mayBuild || p.isSpectator() ||
                area.anchor()!=null && !authorised(p,area.world(),area.anchor()))return null;
        var cells=new ArrayList<BlockPos>();
        for(var pos:BlockPos.betweenClosed(area.first(),area.last())){
            String error=fault(p,area,pos);
            if(error!=null){msg(p,error,pos.toShortString());return null;}
            if(area.world().getBlockState(pos).isAir())cells.add(pos.immutable());
        }
        return cells;
    }
    private static void preview(ServerPlayer p,Area area) {
        selections.put(p.getUUID(),area);
        send(p,BoardPacket.Action.FOOTPRINT,area.first(),area.last(),0,0);
        var cells=preflight(p,area);
        if(cells!=null && boardOwners(p,area)!=null){msg(p,"preview",cells.size(),count(p));if(area.anchor()!=null)msg(p,"review");}
    }
    private static int count(ServerPlayer p) {
        int count=0;
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            var stack=p.getInventory().getItem(i);
            if(stack.is(tile.asItem()))count+=stack.getCount();
        }
        return count;
    }
    private record Ownership(Set<BlockPos> controls, Set<BlockPos> watched) {}

    private static Ownership boardOwners(ServerPlayer player,Area area){
        var world=area.world();var seen=new HashSet<BlockPos>();var pending=new ArrayDeque<BlockPos>();var owners=new HashSet<BlockPos>();
        var columns=new HashSet<BlockPos>();
        var chunks=new HashSet<BlockPos>();
        for(var p:BlockPos.betweenClosed(area.first(),area.last())){
            pending.add(p.immutable());
            for(var side:net.minecraft.core.Direction.Plane.HORIZONTAL)pending.add(p.relative(side));
        }
        while(!pending.isEmpty()){
            var p=pending.pop();if(!seen.add(p))continue;
            if(seen.size()>8192 || !world.hasChunkAt(p)){msg(player,"denied",p.toShortString());return null;}
            var state=world.getBlockState(p);
            boolean proposed = p.getX()>=Math.min(area.first().getX(),area.last().getX()) && p.getX()<=Math.max(area.first().getX(),area.last().getX())
                    && p.getZ()>=Math.min(area.first().getZ(),area.last().getZ()) && p.getZ()<=Math.max(area.first().getZ(),area.last().getZ());
            if(!state.is(tile) && !proposed)continue;
            if(!AccessPolicy.mayBuild(player,world,p)){msg(player,"denied",p.toShortString());return null;}
            columns.add(p);
            chunks.add(new BlockPos(p.getX()>>4,0,p.getZ()>>4));
            for(var side:net.minecraft.core.Direction.Plane.HORIZONTAL)pending.addLast(p.relative(side));
        }
        int plane=area.first().getY();
        for(var chunkPos:chunks){
            var chunk=world.getChunkSource().getChunkNow(chunkPos.getX(),chunkPos.getZ());
            if(chunk==null){msg(player,"denied",area.first().toShortString());return null;}
            for(var pos:chunk.getBlockEntitiesPos()){
                if(pos.getY()<=plane || pos.getY()>plane+HardwareSurvey.MAX_CPU_WIDTH || !columns.contains(new BlockPos(pos.getX(),plane,pos.getZ()))
                        || !HardwareBlocks.isControl(world.getBlockState(pos).getBlock()))continue;
                boolean separate=false;
                for(int y=plane+1;y<pos.getY();y++){
                    if(world.getBlockState(new BlockPos(pos.getX(),y,pos.getZ())).is(tile)){separate=true;break;}
                }
                if(separate)continue;
                if(!authorised(player,world,pos)){msg(player,"denied",pos.toShortString());return null;}
                owners.add(pos.immutable());
                if(owners.size()>1){msg(player,"joined",pos.toShortString());return null;}
            }
        }
        return new Ownership(owners,seen);
    }
    private static void confirm(ServerPlayer p,Area area) {
        if(jobs.containsKey(p.getUUID()))return;
        var cells=preflight(p,area);
        if(cells==null)return;
        if(!p.getAbilities().instabuild && count(p)<cells.size()){msg(p,"short",cells.size(),count(p));return;}
        var owners=boardOwners(p,area);if(owners==null)return;
        selections.remove(p.getUUID());
        jobs.put(p.getUUID(),new Job(area,cells,owners));
    }
    private static void tick(ServerTickEvent.Post event) {
        if(event.getServer().getTickCount()%20==0)guidance.entrySet().removeIf(entry->{
            var player=event.getServer().getPlayerList().getPlayer(entry.getKey());var watch=entry.getValue();
            if(player==null)return true;
            if(visible(player,watch))return false;
            send(player,BoardPacket.Action.HIDE,watch.anchor(),watch.anchor(),0,0);return true;
        });
        int budget=64;
        for(int turn=jobs.size();turn>0 && budget>0;turn--){
            var entry=jobs.pollFirstEntry(); var job=entry.getValue(); var area=job.area;
            var p=event.getServer().getPlayerList().getPlayer(entry.getKey());
            if(p==null || p.level()!=area.world())continue;
            boolean stopped=job.conflict!=null;
            if(stopped)msg(p,"occupied",job.conflict.toShortString());
            if(job.owners.stream().anyMatch(owner->!authorised(p,area.world(),owner))){msg(p,"denied",area.first().toShortString());stopped=true;}
            for(int n=0;!stopped && n<16 && budget>0 && job.cursor<job.cells.size();n++,budget--){
                var pos=job.cells.get(job.cursor++);
                String error=fault(p,area,pos);
                if(p.isSpectator() || !p.getAbilities().mayBuild || area.anchor()!=null && !authorised(p,area.world(),area.anchor()))error="denied";
                if(error!=null){msg(p,error,pos.toShortString());stopped=true;break;}
                if(!area.world().getBlockState(pos).isAir()){msg(p,"occupied",pos.toShortString());stopped=true;break;}
                ItemStack stack=ItemStack.EMPTY;
                if(!p.getAbilities().instabuild) {
                    for(int i=0;i<p.getInventory().getContainerSize();i++)
                        if(p.getInventory().getItem(i).is(tile.asItem())){stack=p.getInventory().getItem(i);break;}
                    if(stack.isEmpty()){msg(p,"short",1,0);stopped=true;break;}
                }
                job.writing=pos;
                if(!area.world().setBlockAndUpdate(pos,tile.defaultBlockState())){msg(p,"occupied",pos.toShortString());stopped=true;break;}
                if(!p.getAbilities().instabuild)stack.shrink(1);
                job.placed++;job.writing=null;
            }
            if(!stopped && job.cursor<job.cells.size())jobs.put(entry.getKey(),job);
            else {
                PlayerFeedback.actionBar(p,"mainframe.board.placed",job.placed);
                send(p,BoardPacket.Action.HIDE,area.first(),area.last(),0,0);
            }
        }
    }
}
