package net.sprocketgames.mainframe.hardware.power;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.core.HardwareSurvey.Status;
import net.sprocketgames.mainframe.core.PowerAssembly;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis;
import net.sprocketgames.mainframe.hardware.HardwareReadout;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.sprocketgames.mainframe.core.Thermoelectric;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.charge.ChargingStation;
import net.sprocketgames.mainframe.hardware.wiring.PowerInterface;
import net.sprocketgames.mainframe.manufacturing.InjectorEntity;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.software.Dock;

/** Side-independent snapshots for Jade's energy view. No transfer capabilities are changed. */
public final class ChargeReadout {
    private ChargeReadout(){}
    public static java.util.List<Class<? extends BlockEntity>> types(){
        return java.util.List.of(GeneratorNode.class,PowerNode.class,ThermalStationNode.class,
                PowerInterface.Buffer.class,ChargingStation.class,InjectorEntity.class,CpuEntity.class);
    }
    static Component inspectionStatus(int[] data,boolean jade){
        var fault=PowerAssembly.Fault.values()[data[0]];
        if(fault!=PowerAssembly.Fault.NONE){
            if(fault==PowerAssembly.Fault.WRONG_INPUT_TIER)
                return HardwareReadout.status(jade?"mainframe.jade.fault.wrong_input_tier":"mainframe.diagnostics.wrong_input_tier",ChatFormatting.RED);
            var reason=switch(fault){
                case POLES -> Status.POWER_CONTACT;
                case GAP -> Status.POWER_GAP;
                case EXTRA_CONNECTOR -> Status.POWER_EXTRA_CONNECTOR;
                case INTERIOR_INPUT -> Status.POWER_INPUT_INTERIOR;
                case STANDARD_BATTERY_REQUIRED -> Status.POWER_STANDARD_BATTERY_REQUIRED;
                case ADVANCED_BATTERY_REQUIRED -> Status.POWER_ADVANCED_BATTERY_REQUIRED;
                default -> null;
            };
            if(reason!=null)return (jade?HardwareDiagnosis.jade(reason):HardwareDiagnosis.text(reason)).copy().withStyle(ChatFormatting.RED);
            return HardwareReadout.status((jade?"mainframe.jade.fault.":"mainframe.power.")+fault.name().toLowerCase(java.util.Locale.ROOT),
                    ChatFormatting.RED,data[9],data[10],data[11]);
        }
        if(data[14]>0)return HardwareReadout.status("mainframe.diagnostics.power_delivering",ChatFormatting.GREEN);
        if(data[13]>0)return HardwareReadout.status("mainframe.diagnostics.power_charging",ChatFormatting.GREEN);
        return data[4]>0?HardwareReadout.status("mainframe.diagnostics.idle",ChatFormatting.GRAY)
                :HardwareReadout.status("mainframe.diagnostics.no_reserve",ChatFormatting.YELLOW);
    }

    public static void describeJade(int[] data,Consumer<Component> line){
        if(data.length!=15 || data[0]<0 || data[0]>=PowerAssembly.Fault.values().length)return;
        var fault=PowerAssembly.Fault.values()[data[0]];
        if(fault!=PowerAssembly.Fault.NONE){
            line.accept(inspectionStatus(data,true));
            return;
        }
        line.accept(Component.translatable("mainframe.diagnostics.power_input",String.format(java.util.Locale.US,"%,d",data[13])));
        line.accept(Component.translatable("mainframe.jade.output_limit",String.format(java.util.Locale.US,"%,d",data[14]),
                String.format(java.util.Locale.US,"%,d",data[3])));
    }

    public static int[] read(BlockEntity entity,ServerPlayer player){
        var viewer=player.getUUID();
        if(entity instanceof ChargingStation station && station.allowed(player))
            return new int[]{station.stored(),station.capacity()};
        if(entity instanceof PowerInterface.Buffer buffer)return buffer.charge(viewer);
        if(entity instanceof InjectorEntity module)return module.fieldCharge(viewer);
        if(entity instanceof GeneratorNode generator)return new int[]{generator.stored,Thermoelectric.CAPACITY};
        if(entity instanceof ThermalStationNode node && node.kind()==ThermalStationBlock.Kind.ARRAY && node.permitted(viewer))
            return new int[]{node.stored,ThermalPlant.BUFFER};
        if(entity instanceof PowerNode power){
            if(power.canReadBackupCharge(viewer))return new int[]{power.stored(),power.capacity()};
            if(power.role().powerController()){
                var data=power.inspection(viewer);
                if(data.length==15 && data[0]==0)return new int[]{data[4],data[5]};
            }
        }
        if(entity instanceof CpuEntity cpu && Dock.isDock(cpu.getBlockState()) && AccessPolicy.canUse(cpu.ownerId(),viewer)){
            var input=new Dock.Input(cpu);
            if(input.capacity()>0)return new int[]{input.stored(),input.capacity()};
        }
        return null;
    }
}
