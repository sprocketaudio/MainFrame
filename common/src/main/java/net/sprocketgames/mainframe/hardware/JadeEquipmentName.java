package net.sprocketgames.mainframe.hardware;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.manufacturing.MachineEntity;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import net.sprocketgames.mainframe.runtime.ControlEndpoint;

/** Names for the Jade body. The block title is still supplied by Jade. */
public final class JadeEquipmentName {
    private JadeEquipmentName(){}

    public static String read(ServerLevel world,BlockPos pos,BlockEntity entity,UUID viewer){
        if(entity instanceof MachineEntity machine){
            if(!machine.allowed(viewer))return "";
            String name=machine.displayName(null);
            return name.equals(machine.getBlockState().getBlock().getName().getString())?"":name;
        }
        if(entity instanceof CpuEntity cpu && cpu.inspectionVisible(viewer) && AccessPolicy.canUse(cpu.ownerId(),viewer)){
            var host=AdvancedNetwork.softwareHost(cpu,viewer);
            if(host!=null && host.cpu()!=null){
                String label=host.cpu().programs().name(cpu.deviceId());
                if(!label.isBlank())return label;
            }
            String name=cpu.programs().name(cpu.computerId());
            if(!name.isBlank())return name;
            name=cpu.programs().name(cpu.deviceId());
            if(!name.isBlank())return name;
        }
        if(entity instanceof ControlEndpoint endpoint && endpoint.inspectionVisible(viewer)
                && AccessPolicy.canUse(endpoint.ownerId(),viewer)){
            var name=endpoint.peripheralName();
            if(name!=null && !name.custom().isBlank())return name.custom();
            var network=AdvancedNetwork.atPeripheral(world,pos,viewer,true);
            if(network==null)network=AdvancedNetwork.atPeripheral(world,pos,viewer,false);
            if(network!=null && network.cpu()!=null){
                String label=network.cpu().programs().name(endpoint.deviceId());
                if(!label.isBlank())return label;
            }
        }
        var part=HardwareBlocks.part(world.getBlockState(pos));
        var point=new net.sprocketgames.mainframe.core.HardwareSurvey.Pos(pos.getX(),pos.getY(),pos.getZ());
        if(entity instanceof GraphicsNode){
            var host=CpuLifecycle.graphicsHost(world,point,viewer);
            if(host!=null)return host.programs().name(AssemblyIdentity.id(host,"graphics",pos));
        }
        if(part!=null){
            String kind=switch(part){
                case DRIVE_CONTROLLER -> "storage";
                case NETWORK_CONTROLLER -> "networking";
                case COMMUNICATIONS_ARRAY -> "communications";
                case POWER_CONTROLLER,ADVANCED_POWER_CONTROLLER -> "power";
                default -> "";
            };
            if(!kind.isEmpty()){
                var host=CpuLifecycle.peripheralHost(world,point,part,viewer);
                if(host!=null)return host.programs().name(AssemblyIdentity.id(host,kind,pos));
            }
        }
        return "";
    }
}
