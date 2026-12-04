package net.sprocketgames.mainframe.runtime;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.sprocketgames.mainframe.core.DeviceLinks;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.hardware.NetworkHardware;
import net.sprocketgames.mainframe.terminal.StationPlatform;

public final class RadioLinks {
    public record Located(ServerLevel level,BlockPos pos,WiredDevice device) {}
    private static final String SELECTION="mainframe_link_start";
    private RadioLinks() {}
    public static void install(){NeoForge.EVENT_BUS.addListener(RadioLinks::use);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent event)->WirelessBridges.stop());}
    public static Located resolve(MinecraftServer server,DeviceLinks.Peer peer) {
        for(var level:server.getAllLevels()) if(StationPlatform.dimension(level).equals(peer.dimension())) {
            var pos=BlockPos.of(peer.pos());
            if(LoadedWorld.loaded(level,pos) && level.getBlockEntity(pos) instanceof WiredDevice device && device.deviceId().equals(peer.device()))
                return new Located(level,pos,device);
        }
        return null;
    }
    public static Located partner(ServerLevel level,BlockPos pos,WiredDevice device,DeviceLinks.Peer peer,UUID actor) {
        if(!AccessPolicy.allowed(level,pos,actor) || !AccessPolicy.teammate(device.ownerId(),actor)) return null;
        if(peer.kind()==DeviceLinks.Kind.BRIDGE && device instanceof net.sprocketgames.mainframe.hardware.CpuEntity bridge){
            var far=WirelessBridges.peer(bridge,actor);
            return far!=null && far.deviceId().equals(peer.device()) && far.getBlockPos().asLong()==peer.pos()
                    ?new Located(level,far.getBlockPos(),far):null;
        }
        if(peer.kind()!=DeviceLinks.Kind.ROUTER || NetworkHardware.kind(level.getBlockState(pos).getBlock())!=WiredNetwork.Node.ROUTER)return null;
        var far=resolve(level.getServer(),peer);
        if(far==null || kind(far)!=WiredNetwork.Node.ROUTER || !AccessPolicy.allowed(far.level,far.pos,actor) || !AccessPolicy.teammate(far.device.ownerId(),actor)
                || !far.device.links().contains(device.deviceId())) return null;
        return far;
    }
    private static DeviceLinks.Peer ref(Located point,DeviceLinks.Kind kind) {
        return new DeviceLinks.Peer(StationPlatform.dimension(point.level),point.pos.asLong(),point.device.deviceId(),kind);
    }
    private static WiredNetwork.Node kind(Located p) {return NetworkHardware.kind(p.level.getBlockState(p.pos).getBlock());}
    private static void use(PlayerInteractEvent.RightClickBlock e) {
        if(e.getHand()!=InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level) || !LoadedWorld.loaded(level,e.getPos())
                || !(level.getBlockEntity(e.getPos()) instanceof WiredDevice device)) return;
        var here=new Located(level,e.getPos(),device);var role=kind(here);
        if(!AccessPolicy.teammate(device.ownerId(),player.getUUID()) || !AccessPolicy.allowed(level,here.pos,player.getUUID()))return;
        if(role==WiredNetwork.Node.ROUTER && HardwareBlocks.bothHandsEmpty(player) && player.isShiftKeyDown()) {
            device.links().master(!device.links().master());
            ((BlockEntity)device).setChanged();finish(e,player,device.links().master()?"master":"local");return;
        }
        ItemStack tool=e.getItemStack();var key=BuiltInRegistries.ITEM.getKey(tool.getItem());
        if(!key.getNamespace().equals("mainframe") || !key.getPath().equals("wiring_tool")) return;
        String pending=StationPlatform.text(tool,SELECTION);
        if(role!=WiredNetwork.Node.ROUTER)return;
        if(player.isShiftKeyDown()) {
            if(player.getOffhandItem().isEmpty() &&
                    net.sprocketgames.mainframe.hardware.wiring.Wiring.aimsAtRouterLead(level,e.getHitVec()))return;
            for(var peer:device.links().all()) {
                var far=partner(level,here.pos,device,peer,player.getUUID());
                if(far!=null){far.device.links().remove(device.deviceId());((BlockEntity)far.device).setChanged();}
                device.links().remove(peer.device());
            }
            ((BlockEntity)device).setChanged();select(tool,"");finish(e,player,"released");return;
        }
        if(pending.isEmpty()) {
            select(tool,StationPlatform.dimension(level)+"|"+here.pos.asLong()+"|"+device.deviceId());
            finish(e,player,"select");return;
        }
        select(tool,"");
        String[] fields=pending.split("\\|",-1);Located first=null;
        try {
            if(fields.length==3) first=resolve(level.getServer(), new DeviceLinks.Peer(fields[0],Long.parseLong(fields[1]),
                    UUID.fromString(fields[2]),DeviceLinks.Kind.ROUTER));
        } catch(IllegalArgumentException invalid){finish(e,player,"lost");return;}
        if(first==null || first.device.deviceId().equals(device.deviceId()) || !AccessPolicy.teammate(first.device.ownerId(),player.getUUID())
                || !AccessPolicy.allowed(first.level,first.pos,player.getUUID())){finish(e,player,"lost");return;}
        if(kind(first)!=WiredNetwork.Node.ROUTER || first.level!=level){finish(e,player,"incompatible");return;}
        var link=DeviceLinks.Kind.ROUTER;
        int capacity=4,other=4;
        if((!first.device.links().contains(device.deviceId()) && first.device.links().size()>=capacity)
                || (!device.links().contains(first.device.deviceId()) && device.links().size()>=other)) {finish(e,player,"full");return;}
        first.device.links().put(ref(here,link),capacity);device.links().put(ref(first,link),other);
        ((BlockEntity)first.device).setChanged();((BlockEntity)device).setChanged();finish(e,player,"paired");
    }
    private static void select(ItemStack tool,String value) {
        CustomData.update(DataComponents.CUSTOM_DATA,tool,t->{if(value.isEmpty())t.remove(SELECTION);else t.putString(SELECTION,value);});
    }
    private static void finish(PlayerInteractEvent.RightClickBlock e,ServerPlayer player,String key) {
        PlayerFeedback.actionBar(player,"mainframe.link."+key);
        e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
    }
}
