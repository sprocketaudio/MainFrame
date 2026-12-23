package net.sprocketgames.mainframe.wear;

import net.minecraft.world.phys.Vec3;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid="mainframe",value=Dist.CLIENT)
final class NativeOutgoing {
    private static float focal;

    @SubscribeEvent static void projection(RenderLevelStageEvent event){
        // Bow draw, sprinting and FOV effects change the world projection.
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)
            focal=event.getProjectionMatrix().m11();
    }

    static Overlay.Projection view(Overlay.Projection v){
        if(!(focal>0))return v;
        return new Overlay.Projection(v.eye(),v.front(),v.right(),v.up(),v.h()*.5*focal,v.w(),v.h(),v.paint());
    }
    static float margin(int tick){return .3f;}
    static Vec3 before(Vec3 v,boolean arrow,boolean wet,double drag,double gravity){return v;}
    static Vec3 after(Vec3 v,boolean arrow,boolean wet,double drag,double gravity){
        return v.scale(drag).add(0,-gravity,0);
    }
}
