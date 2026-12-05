package net.sprocketgames.mainframe.runtime;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.sprocketgames.mainframe.core.DeviceLinks;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.terminal.StationPlatform;

public final class RadioLinks {
    public record Located(ServerLevel level,BlockPos pos,WiredDevice device) {}
    private RadioLinks() {}

    public static void install(){
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event)->WirelessBridges.stop());
    }

    public static Located resolve(MinecraftServer server,DeviceLinks.Peer peer) {
        for(var level:server.getAllLevels()) if(StationPlatform.dimension(level).equals(peer.dimension())) {
            var pos=BlockPos.of(peer.pos());
            if(LoadedWorld.loaded(level,pos) && level.getBlockEntity(pos) instanceof WiredDevice device && device.deviceId().equals(peer.device()))
                return new Located(level,pos,device);
        }
        return null;
    }

    public static Located partner(ServerLevel level,BlockPos pos,WiredDevice device,DeviceLinks.Peer peer,UUID actor) {
        if(peer.kind()!=DeviceLinks.Kind.BRIDGE || !(device instanceof CpuEntity bridge)
                || !AccessPolicy.allowed(level,pos,actor) || !AccessPolicy.teammate(device.ownerId(),actor))return null;
        var far=WirelessBridges.peer(bridge,actor);
        return far!=null && far.deviceId().equals(peer.device()) && far.getBlockPos().asLong()==peer.pos()
                ?new Located(level,far.getBlockPos(),far):null;
    }
}
