package net.sprocketgames.mainframe.wear;

import net.minecraft.world.phys.Vec3;

final class NativeOutgoing {
    static Overlay.Projection view(Overlay.Projection v){return v;}
    static float margin(int tick){return Math.clamp((tick-2)/20f,0f,.3f);}
    static Vec3 before(Vec3 v,boolean arrow,boolean wet,double drag,double gravity){
        if(!arrow)return v.add(0,-gravity,0).scale(drag);
        return !wet?v:v.scale(drag);
    }
    static Vec3 after(Vec3 v,boolean arrow,boolean wet,double drag,double gravity){
        if(!arrow)return v;
        return (!wet?v.scale(drag):v).add(0,-gravity,0);
    }
}
