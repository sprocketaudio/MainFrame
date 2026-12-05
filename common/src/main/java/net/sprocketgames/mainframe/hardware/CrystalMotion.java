package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

final class CrystalMotion {
    private CrystalMotion() {}
    record Spark(Vec3 from,Vec3 to,int tint) {}
    static float phase(QuantumAntenna.Crystal crystal,float partial) {
        if(crystal.getLevel()==null || !crystal.getBlockState().getValue(BlockStateProperties.LIT))return -1;
        return (Math.floorMod(crystal.getLevel().getGameTime()+crystal.getBlockPos().hashCode(),240)+partial)/240f;
    }
    static void apply(PoseStack pose,float phase) {
        pose.translate(.5,.5+lift(phase),.5);
        pose.mulPose(Axis.YP.rotationDegrees(360*phase));
        pose.translate(-.5,-.5,-.5);
    }
    private static double lift(float phase) {return .026*Math.sin(4*Math.PI*phase);}

    static List<Spark> sparks(float phase,boolean reduced,float strength) {
        var sparks=new ArrayList<Spark>(12);
        double turn=2*Math.PI*phase;
        for(int i=0;i<(reduced?2:4);i++){
            double angle=turn*(i%2==0?1:-1)+i*2.4;
            double radius=.204+.008*Math.sin(turn+i);
            var centre=new Vec3(.5+radius*Math.cos(angle),.5+.11*Math.sin(2*turn+i),.5+radius*Math.sin(angle));
            int tint=tint(strength*(.58+.15*Math.sin(turn+i)));
            sparks.add(new Spark(centre.add(0,-.008,0),centre.add(0,.008,0),tint));
            var cross=new Vec3(-Math.sin(angle)*.006,0,Math.cos(angle)*.006);
            sparks.add(new Spark(centre.subtract(cross),centre.add(cross),tint));
        }
        if(!reduced){
            for(int direction:new int[]{-1,1}){
                double age=(phase+(direction<0?.41:.07))%1;
                if(age>.075)continue;
                int tint=tint(strength*.77*Math.sin(Math.PI*age/.075));
                var emitter=new Vec3(.5,.5+direction*.249,.5);
                var crystal=new Vec3(.5,.5+lift(phase)+direction*.178,.5);
                var elbow=emitter.lerp(crystal,.38).add(direction*.022,0,.012);
                var knee=emitter.lerp(crystal,.72).add(-direction*.013,0,-.009);
                sparks.add(new Spark(emitter,elbow,tint));
                sparks.add(new Spark(elbow,knee,tint));
                sparks.add(new Spark(knee,crystal,tint));
            }
        }
        return List.copyOf(sparks);
    }

    private static int tint(double brightness) {
        return ((int)(233*brightness)<<24) | 0x89cabb;
    }
}
