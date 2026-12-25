package net.sprocketgames.mainframe.watch;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.CpuLifecycle;
import net.sprocketgames.mainframe.hardware.power.PowerSystem;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.terminal.ConfigurationFloppy;
import net.sprocketgames.mainframe.terminal.WirelessPairing;

/** Read only the resource totals needed for an active wrist inspection. */
public final class WatchLink {
    private WatchLink() {}

    public static WatchReading read(ServerPlayer player,ItemStack watch) {
        if(!Watches.isWatch(watch))return WatchReading.offline("unpaired");
        try(var access=AccessPolicy.inspection(player)){
            var cpu=WirelessPairing.paired(player,watch);
            if(cpu==null)return WatchReading.offline(WirelessPairing.bound(watch)?"offline":"unpaired");
            var network=AdvancedNetwork.forCpu(cpu);
            if(network==null)return WatchReading.offline("offline");
            if(!CpuLifecycle.structureAllowed(cpu,player.getUUID()))return WatchReading.offline("denied");
            return switch(network.wirelessSignal(player)){
                case DENIED -> WatchReading.offline("denied");
                case OUT_OF_RANGE -> WatchReading.offline("range");
                case OFFLINE -> WatchReading.offline(cpu.getPersistentData().contains("thermalTrip")?"hot":"offline");
                case CONNECTED -> sample(player,cpu,watch);
            };
        }
    }

    private static WatchReading sample(ServerPlayer player,CpuEntity cpu,ItemStack watch) {
        var power=PowerSystem.headroom(cpu);
        if(power==null)return WatchReading.offline("offline");
        var level=(ServerLevel)cpu.getLevel();
        int signal=player.level()==level?1:3;
        for(var entry:cpu.formation().communications().entrySet()){
            if(signal==3)break;
            var p=entry.getKey();
            var pos=new net.minecraft.core.BlockPos(p.x(),p.y(),p.z());
            if(!AccessPolicy.allowed(level,pos,player.getUUID()))continue;
            double range=AdvancedNetwork.tabletRange(entry.getValue());
            if(range>0){
                double ratio=Math.sqrt(player.distanceToSqr(pos.getCenter()))/range;
                signal=Math.max(signal,ratio<.5?3:ratio<.8?2:1);
            }
        }
        return new WatchReading("connected",ConfigurationFloppy.computerName(cpu),
                power.rating(),power.free(),power.stored(),power.capacity(),power.deliverable(),
                power.throttled(),signal,Abilities.diagnostics(player,watch,power.stored(),cpu));
    }
}
