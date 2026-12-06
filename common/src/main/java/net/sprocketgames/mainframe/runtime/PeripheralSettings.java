package net.sprocketgames.mainframe.runtime;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.sprocketgames.mainframe.core.PlayerDetectionRange;
import net.sprocketgames.mainframe.core.StarterRule;

/** Shared physical settings for local and network device configuration. */
public final class PeripheralSettings {
    public static final String RANGE_LABEL = "mainframe.station.detection_range";
    public static final String RANGE_TOOLTIP = "mainframe.station.detection_range_tip";
    public static net.minecraft.network.chat.Component rangeText(int blocks) {
        return net.minecraft.network.chat.Component.translatable(blocks==1 ? "mainframe.station.detection_range_one"
                : "mainframe.station.detection_range_value",blocks);
    }

    public interface Proximity {
        PlayerDetectionRange playerDetectionRange();
        boolean supportsPlayerDetection();
    }

    private PeripheralSettings() {}

    public static int range(ControlEndpoint endpoint) {
        return endpoint instanceof Proximity sensor && sensor.supportsPlayerDetection()
                ? sensor.playerDetectionRange().blocks() : 0;
    }

    public static String updateRange(ControlEndpoint endpoint, ServerPlayer player, int blocks) {
        if (!(endpoint instanceof Proximity sensor) || !sensor.supportsPlayerDetection()
                || !(endpoint instanceof BlockEntity block) || !canConfigure(endpoint,block,player))
            return "device_inaccessible";
        var range = sensor.playerDetectionRange();
        int old = range.blocks();
        if (!range.set(blocks)) return "invalid_detection_range";
        if (old != blocks) {
            AdvancedNetwork.invalidateProximity(endpoint);
            block.setChanged();
        }
        return "";
    }

    private static boolean canConfigure(ControlEndpoint endpoint,BlockEntity block,ServerPlayer player) {
        return block.getLevel() instanceof ServerLevel world && !block.isRemoved()
                && LoadedWorld.blockEntity(world,block.getBlockPos())==block
                && endpoint.inspectionVisible(player.getUUID())
                && AccessPolicy.teammate(endpoint.ownerId(),player.getUUID())
                && AccessPolicy.mayConfigure(player,world,block.getBlockPos());
    }

    public static String updatePolling(AdvancedNetwork network, ControlEndpoint endpoint, ServerPlayer player, int interval) {
        if (network==null || endpoint==null || !endpoint.inspectionVisible(player.getUUID())
                || endpoint instanceof BlockEntity block && !canConfigure(endpoint,block,player))
            return "device_inaccessible";
        var host = network.sensorSettingsHost(endpoint.deviceId(),player.getUUID());
        if(host==null || host.cpu()==null)return "device_inaccessible";
        var result=host.cpu().programs().setPollInterval(endpoint.deviceId(),interval);
        if(result!=net.sprocketgames.mainframe.core.ProgramBook.EditResult.APPLIED)return result.noticeKey();
        host.settingsChanged();
        return "";
    }

    public static ConfiguredPort attachedPort(ControlEndpoint endpoint, UUID actor) {
        if (!(endpoint instanceof BlockEntity device) || !(device.getLevel() instanceof ServerLevel world)
                || endpoint.peripheralName()==null || !endpoint.inspectionVisible(actor)) return null;
        var state = device.getBlockState();
        var facing = BlockStateProperties.FACING;
        if (!state.hasProperty(facing)) return null;
        var target = device.getBlockPos().relative(state.getValue(facing).getOpposite());
        return LoadedWorld.loaded(world,target) ? PortProbe.at(world,target,actor) : null;
    }

    public static String renamePort(ControlEndpoint endpoint,ServerPlayer actor,UUID target,String name) {
        var port = attachedPort(endpoint,actor.getUUID());
        if (!(endpoint instanceof BlockEntity device) || !canConfigure(endpoint,device,actor)
                || !(port instanceof BlockEntity block) || target!=null && !port.deviceId().equals(target)
                || !(block.getLevel() instanceof ServerLevel world) || !AccessPolicy.mayConfigure(actor,world,block.getBlockPos()))
            return "device_inaccessible";
        return port.portName().rename(name,block::setChanged) ? "" : "invalid_device_name";
    }

    public static AABB detectionBox(BlockPos sensor, int range) {
        return new AABB(sensor).inflate(range);
    }

    public static StarterRule.Reading samplePlayers(ServerLevel world, BlockPos sensor, int range, long now) {
        return StarterRule.Reading.of(world.getEntitiesOfClass(ServerPlayer.class,detectionBox(sensor,range),
                player -> !player.isSpectator()).size(),now);
    }
}
