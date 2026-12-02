package net.sprocketgames.basecontrol.runtime;

import java.util.List;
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
import net.sprocketgames.basecontrol.core.DeviceLinks;
import net.sprocketgames.basecontrol.hardware.NetworkHardware;
import net.sprocketgames.basecontrol.terminal.StationPlatform;

public final class RadioLinks {
    public record Located(ServerLevel level,BlockPos pos,WiredDevice device) {}
    private static final String SELECTION="basecontrol_link_start";
    private RadioLinks() {}
    public static void install(){NeoForge.EVENT_BUS.addListener(RadioLinks::use);}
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
        var far=resolve(level.getServer(),peer);
        if(far==null || !AccessPolicy.allowed(far.level,far.pos,actor) || !AccessPolicy.teammate(far.device.ownerId(),actor)
                || !far.device.links().contains(device.deviceId())) return null;
        return far;
    }
    private static DeviceLinks.Peer ref(Located point,DeviceLinks.Kind kind) {
        return new DeviceLinks.Peer(StationPlatform.dimension(point.level),point.pos.asLong(),point.device.deviceId(),kind);
    }
    private static WiredNetwork.Node kind(Located p) {return NetworkHardware.kind(p.level.getBlockState(p.pos).getBlock());}
    private static boolean peripheral(Located p) {
        var key=BuiltInRegistries.BLOCK.getKey(p.level.getBlockState(p.pos).getBlock());
        return key.getNamespace().equals("basecontrol") && (key.getPath().equals("actuator") || key.getPath().equals("sensor"));
    }
    private static boolean management(WiredNetwork.Node kind) {
        return kind==WiredNetwork.Node.ROUTER || kind==WiredNetwork.Node.BRIDGE || kind==WiredNetwork.Node.WAP;
    }
    private static void use(PlayerInteractEvent.RightClickBlock e) {
        if(e.getHand()!=InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level) || !LoadedWorld.loaded(level,e.getPos())
                || !(level.getBlockEntity(e.getPos()) instanceof WiredDevice device)) return;
        var here=new Located(level,e.getPos(),device);var role=kind(here);
        if(!AccessPolicy.teammate(device.ownerId(),player.getUUID()) || !AccessPolicy.allowed(level,here.pos,player.getUUID()))return;
        if(role==WiredNetwork.Node.ROUTER && e.getItemStack().isEmpty() && player.isShiftKeyDown()) {
            device.links().master(!device.links().master());
            ((BlockEntity)device).setChanged();finish(e,player,device.links().master()?"master":"local");return;
        }
        ItemStack tool=e.getItemStack();var key=BuiltInRegistries.ITEM.getKey(tool.getItem());
        if(!key.getNamespace().equals("basecontrol") || !key.getPath().equals("wiring_tool")) return;
        String pending=StationPlatform.text(tool,SELECTION);
        if(!management(role) && (pending.isEmpty() || !peripheral(here))) return;
        if(player.isShiftKeyDown()) {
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
                    UUID.fromString(fields[2]),DeviceLinks.Kind.RADIO));
        } catch(IllegalArgumentException invalid){finish(e,player,"lost");return;}
        if(first==null || first.device.deviceId().equals(device.deviceId()) || !AccessPolicy.teammate(first.device.ownerId(),player.getUUID())
                || !AccessPolicy.allowed(first.level,first.pos,player.getUUID())){finish(e,player,"lost");return;}
        var type=kind(first);DeviceLinks.Kind link;
        if(type==WiredNetwork.Node.WAP && peripheral(here) && first.level==level && first.pos.distSqr(here.pos)<=32*32) link=DeviceLinks.Kind.RADIO;
        else if(type==WiredNetwork.Node.ROUTER && role==type && first.level==level) link=DeviceLinks.Kind.ROUTER;
        else if(type==WiredNetwork.Node.BRIDGE && role==type && (first.level==level && first.pos.distSqr(here.pos)<=1024L*1024
                || NetworkHardware.quantum(first.level.getBlockState(first.pos).getBlock()) && NetworkHardware.quantum(level.getBlockState(here.pos).getBlock()))) link=DeviceLinks.Kind.BRIDGE;
        else {finish(e,player,"incompatible");return;}
        int capacity=type==WiredNetwork.Node.WAP?8:type==WiredNetwork.Node.ROUTER?4:1;
        int other=role==WiredNetwork.Node.ROUTER?4:1;
        if((!first.device.links().contains(device.deviceId()) && first.device.links().size()>=capacity)
                || (!device.links().contains(first.device.deviceId()) && device.links().size()>=other)) {finish(e,player,"full");return;}
        first.device.links().put(ref(here,link),capacity);device.links().put(ref(first,link),other);
        ((BlockEntity)first.device).setChanged();((BlockEntity)device).setChanged();finish(e,player,"paired");
    }
    private static void select(ItemStack tool,String value) {
        CustomData.update(DataComponents.CUSTOM_DATA,tool,t->{if(value.isEmpty())t.remove(SELECTION);else t.putString(SELECTION,value);});
    }
    private static void finish(PlayerInteractEvent.RightClickBlock e,ServerPlayer player,String key) {
        PlayerFeedback.actionBar(player,"basecontrol.link."+key);
        e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
    }
}
