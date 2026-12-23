package net.sprocketgames.mainframe.wear;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class Outgoing {
    private Outgoing(){}

    static Vec3 launch(float pitch,float yaw,float offset,float speed,Vec3 movement,boolean grounded){
        float radians=(float)(Math.PI/180);
        float horizontal=Mth.cos(pitch*radians);
        Vec3 aim=new Vec3(-Mth.sin(yaw*radians)*horizontal,-Mth.sin((pitch+offset)*radians),
                Mth.cos(yaw*radians)*horizontal);
        return aim.normalize().scale(speed).add(movement.x,grounded?0:movement.y,movement.z);
    }

    // ProjectileUtil's pick-ray overload uses the selection radius. Intersect
    // the projectile damage margin and retain the entry point for projection.
    static Vec3 hit(Player shooter,Vec3 from,Vec3 end,float margin){
        Vec3 nearest=null;
        double best=from.distanceToSqr(end);
        for(var other:shooter.level().getEntities(shooter,new AABB(from,end).inflate(1),
                e->e.canBeHitByProjectile() && !e.isInvisibleTo(shooter) && !e.isPassengerOfSameVehicle(shooter))){
            var point=other.getBoundingBox().inflate(margin).clip(from,end).orElse(null);
            if(point==null)continue;
            double distance=from.distanceToSqr(point);
            if(distance<best){
                nearest=point;
                best=distance;
            }
        }
        return nearest;
    }
}
