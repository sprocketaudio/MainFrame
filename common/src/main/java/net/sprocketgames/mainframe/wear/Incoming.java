package net.sprocketgames.mainframe.wear;

import java.util.ArrayList;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Client prediction only. Re-evaluate from actual entity motion each tick. */
final class Incoming {
    private static final int HORIZON=24, LIMIT=32;
    private static final EntityTypeTest<Entity,Projectile> PROJECTILES=EntityTypeTest.forClass(Projectile.class);
    private Incoming(){}

    record Flight(double drag,double acceleration,boolean powered,boolean accelerateFirst){}

    static void scan(Minecraft mc,BiConsumer<Projectile,Double> warning){
        var player=mc.player;
        if(player==null || mc.level==null || player.isSpectator())return;
        var shots=new ArrayList<Projectile>();
        mc.level.getEntities(PROJECTILES,player.getBoundingBox().inflate(40),
                shot->shot.isAlive() && !shot.noPhysics && shot.getDeltaMovement().lengthSqr()>.0001
                        && shot.getOwner()!=player && NativeIncoming.flight(shot)!=null,shots,LIMIT);
        if(shots.isEmpty())return;
        var body=player.getBoundingBox().inflate(.3);
        var movement=player.position().subtract(player.getPosition(0));
        if(movement.lengthSqr()>16)movement=Vec3.ZERO;
        var path=new Vec3[HORIZON+1];
        for(var shot:shots){
            var flight=NativeIncoming.flight(shot);
            double impact=predict(body,movement,shot.position(),shot.getDeltaMovement(),shot.getGravity(),flight,path);
            if(impact>0 && clear(shot,path,impact))warning.accept(shot,impact);
        }
    }

    // Intersect the swept projectile with the player's box in relative coordinates.
    // Limit extrapolation since input changes and landing are not predictable.
    static double predict(AABB body,Vec3 movement,Vec3 at,Vec3 velocity,double gravity,Flight flight,Vec3[] path){
        path[0]=at;
        Vec3 relative=at;
        for(int i=1;i<=HORIZON;i++){
            if(flight.accelerateFirst)velocity=accelerate(velocity,flight);
            Vec3 next=at.add(velocity);
            path[i]=next;
            Vec3 end=next.subtract(movement.scale(Math.min(i,10)));
            if(body.contains(relative)){
                return i==1 && relative.subtract(body.getCenter()).dot(velocity)<0?.01:-1;
            }
            var hit=body.clip(relative,end);
            if(hit.isPresent()){
                double fraction=relative.distanceTo(hit.get())/relative.distanceTo(end);
                path[i]=at.lerp(next,fraction);
                return i-1+fraction;
            }
            if(!flight.accelerateFirst)
                velocity=flight.powered?accelerate(velocity,flight):velocity.scale(flight.drag).add(0,-gravity,0);
            relative=end;
            at=next;
        }
        return -1;
    }

    private static Vec3 accelerate(Vec3 v,Flight flight){
        return v.add(v.normalize().scale(flight.acceleration)).scale(flight.drag);
    }

    // Check terrain only on trajectories that intersect. Clip the final segment
    // at player contact so a wall behind the player cannot suppress a warning.
    private static boolean clear(Projectile shot,Vec3[] path,double impact){
        for(int i=1;i<=Math.ceil(impact);i++){
            var hit=shot.level().clip(new ClipContext(path[i-1],path[i],ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,shot));
            if(hit.getType()!=HitResult.Type.MISS)return false;
        }
        return true;
    }
}
