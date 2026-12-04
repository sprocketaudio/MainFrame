package net.sprocketgames.mainframe.hardware;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Computer-local numbering survives topology changes. Custom labels share the device name book. */
public final class AssemblyIdentity {
    private static final List<String> KINDS=List.of("cpu","ram","power","storage","graphics","networking",
            "communications","reservoir","circuit","platter");
    static void discover(CpuEntity cpu,net.sprocketgames.mainframe.core.HardwareSurvey.Result result){
        if(result==null)return;
        register(cpu,"ram",result.bankMemoryMb().keySet());
        register(cpu,"graphics",result.graphicsControllers().keySet());
        register(cpu,"power",result.powerControllers());
        register(cpu,"networking",result.networkControllers());
        register(cpu,"communications",result.communications().keySet());
        register(cpu,"storage",result.drives().keySet());
    }
    private static void register(CpuEntity cpu,String kind,java.util.Collection<net.sprocketgames.mainframe.core.HardwareSurvey.Pos> anchors){
        anchors.stream().map(p->new BlockPos(p.x(),p.y(),p.z())).sorted().forEach(p->number(cpu,kind,p));
    }
    public static UUID target(String kind,BlockPos pos){
        return new UUID(KINDS.indexOf(kind)+1,pos.asLong());
    }
    public static String targetKind(UUID target){
        long code=target.getMostSignificantBits();
        return code>0 && code<=KINDS.size()?KINDS.get((int)code-1):"";
    }
    public static UUID id(CpuEntity cpu,String kind,BlockPos pos){
        return cpu.bindingId("hardware/"+kind+"/"+pos.asLong());
    }
    public static String name(CpuEntity cpu,String kind,BlockPos pos){
        String label=Component.translatable("mainframe.hardware.ui.assembly."+kind).getString();
        UUID id=id(cpu,kind,pos);
        if(kind.equals("cpu")){
            String custom=cpu.programs().name(id);
            return custom.isEmpty()?label:custom;
        }
        return deviceName(cpu,kind,id,label);
    }
    public static String deviceName(CpuEntity cpu,String kind,UUID device,String typeName){
        int number=number(cpu,kind,device);
        String custom=cpu.programs().name(device);
        return custom.isEmpty()?typeName+" "+number:custom;
    }
    public static int number(CpuEntity cpu,String kind,BlockPos pos){
        return number(cpu,kind,id(cpu,kind,pos));
    }
    private static int number(CpuEntity cpu,String kind,UUID device){
        String key=kind+"/"+device;
        int number=cpu.hardwareNumber(key);
        if(number==0){
            String counter="counter/"+kind;
            number=cpu.hardwareNumber(counter)+1;
            cpu.hardwareNumbers.putInt(counter,number);
            cpu.hardwareNumbers.putInt(key,number);
            cpu.setChanged();
        }
        return number;
    }
    private AssemblyIdentity(){}
}
