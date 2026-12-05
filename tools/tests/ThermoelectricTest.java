package net.sprocketgames.mainframe.hardware.wiring;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.core.PowerAssembly;
import net.sprocketgames.mainframe.core.StarterPower;
import net.sprocketgames.mainframe.core.Thermoelectric;

public final class ThermoelectricTest {
    public static void main(String[] args){
        assert Thermoelectric.generation(Thermoelectric.LAVA,Thermoelectric.AIR,false)==0;
        assert Thermoelectric.generation(Thermoelectric.LAVA,Thermoelectric.AIR,true)==64;
        assert Thermoelectric.CAPACITY==1280;
        assert Thermoelectric.generation(30,40,true)==0;
        double air=output(3*Thermoelectric.AIR_FACE,Thermoelectric.AIR);
        double one=output(2*Thermoelectric.AIR_FACE+series(Thermoelectric.COLD_CONTACT,Thermoelectric.FIN_FACE),Thermoelectric.AIR);
        double three=output(3*series(Thermoelectric.COLD_CONTACT,Thermoelectric.FIN_FACE),Thermoelectric.AIR);
        double packed=output(3*series(Thermoelectric.COLD_CONTACT,Thermoelectric.PACKED_FACE),0);
        double blue=output(3*series(Thermoelectric.COLD_CONTACT,Thermoelectric.BLUE_FACE),0);
        assert air<one && one<three && three<packed && packed<blue;
        assert one>StarterPower.EVALUATION_COST/8.0+StarterPower.MANUFACTURING_MIPS;
        double six=expanded(2), twelve=expanded(4);
        assert twelve>blue && six>three && twelve>=six;
        double hotBridge=series(Thermoelectric.HOT_CONTACT,Thermoelectric.CONDUCTOR);
        assert output(hotBridge,3*Thermoelectric.FIN_FACE,Thermoelectric.AIR)>0;
        assert output(hotBridge,3*Thermoelectric.FIN_FACE,Thermoelectric.AIR)<three;
        assert output(Thermoelectric.FIN_FACE/2,Thermoelectric.AIR)<output(Thermoelectric.FIN_FACE,Thermoelectric.AIR);
        assert cabinet(Part.POWER_CONTROLLER,Part.POWER_INPUT).formed();
        assert cabinet(Part.ADVANCED_POWER_CONTROLLER,Part.ADVANCED_POWER_INPUT).formed();
        assert cabinet(Part.ADVANCED_POWER_CONTROLLER,Part.POWER_INPUT).fault()==PowerAssembly.Fault.WRONG_INPUT_TIER;
        assert cabinet(Part.POWER_CONTROLLER,Part.ADVANCED_POWER_INPUT).fault()==PowerAssembly.Fault.WRONG_INPUT_TIER;
        assert PowerAssembly.STANDARD_RATE==256 && PowerAssembly.ADVANCED_RATE==1024;
        var reserve=new StarterPower();
        reserve.spend(20);
        assert reserve.accept(64,true)==20 && reserve.stored()==StarterPower.CAPACITY-20;
        reserve.received(40,12);
        reserve.consumed(40,StarterPower.EVALUATION_COST);
        reserve.worked(40,1,true);
        assert reserve.availableWork(40)==3;
        reserve.worked(40,3,false);
        assert reserve.availableWork(40)==0;
        assert reserve.usage(40).equals(new StarterPower.Usage(12,32,3,1,true));
        assert reserve.availableWork(41)==4;
        assert reserve.usage(60).equals(new StarterPower.Usage(0,0,0,0,true));
        assert reserve.accept(64,false)==20 && reserve.accept(64,false)==0;
        persistentRoute();
        System.out.printf("PASS thermal equilibrium air %.1f, one fin %.1f, three fins %.1f, packed ice %.1f, blue ice %.1f, six fins %.1f, twelve fins %.1f, cabinet tiers, reserve and saved power cables%n",
                air,one,three,packed,blue,six,twelve);
    }

    private static double expanded(int finsPerFace){
        double fin=series(Thermoelectric.COLD_CONTACT,Thermoelectric.FIN_FACE);
        double branch=2*Thermoelectric.AIR_FACE+2*fin;
        if(finsPerFace==4)branch+=series(Thermoelectric.CONDUCTOR,branch);
        return output(3*series(Thermoelectric.COLD_CONTACT,branch),Thermoelectric.AIR);
    }

    private static double series(double a,double b){return 1/(1/a+1/b);}

    private static double output(double cooling,double sink){
        return output(Thermoelectric.HOT_CONTACT,cooling,sink);
    }

    private static double output(double hotContact,double cooling,double sink){
        double flow=(Thermoelectric.LAVA-sink)/(1/hotContact+1/Thermoelectric.INTERNAL+1/cooling);
        return Thermoelectric.generation(Thermoelectric.LAVA-flow/hotContact,sink+flow/cooling,true);
    }

    private static PowerAssembly cabinet(Part tier,Part input){
        var core=new Pos(0,0,0);
        var cells=Map.of(core,tier,new Pos(0,0,1),Part.HARDWARE_CONNECTOR,
                new Pos(0,0,-1),Part.HARDWARE_CONNECTOR,new Pos(0,0,2),input);
        return PowerAssembly.inspect(core,p->cells.getOrDefault(p,Part.OTHER));
    }

    private static void persistentRoute(){
        var map=new WireMap(()->{});
        var start=new WireMap.Port(BlockPos.ZERO,WireMap.Port.POWER+Direction.SOUTH.ordinal()*4);
        var end=new WireMap.Port(new BlockPos(0,0,8),WireMap.Port.POWER+Direction.NORTH.ordinal()*4+1);
        int a=PortGeometry.pack(new Vec3(.75,.75,.94),Direction.SOUTH);
        int b=PortGeometry.pack(new Vec3(.25,.75,.02),Direction.NORTH);
        var path=new CablePath(CableKind.POWER,List.of(CableGeometry.plugTip(start,a),CableGeometry.plugTip(end,b)),start.pos(),end.pos());
        var lead=new WireMap.Lead(start,end,CableRoutes.Domain.POWER,UUID.randomUUID(),true,a,b,path);
        assert map.add(lead) && !map.add(lead);
        var loaded=WireMap.load(map.bytes(),()->{});
        var copy=loaded.at(end);
        assert copy!=null && copy.kind()==CableKind.POWER && copy.startAnchor()==a && copy.endAnchor()==b;
        assert loaded.remove(copy) && loaded.at(start)==null && loaded.at(end)==null;
    }
}
