package net.sprocketgames.mainframe.wear;

import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.AbstractWindCharge;

final class NativeIncoming {
    private NativeIncoming(){}

    // Damage-capable base classes include modded arrows and fireballs. A generic
    // throwable alone does not establish whether the payload can harm the player.
    static Incoming.Flight flight(Projectile shot){
        if(shot instanceof AbstractArrow arrow){
            if(arrow.isNoPhysics())return null;
            double drag=arrow.isInWater() && !(arrow instanceof ThrownTrident)?.6:.99;
            return new Incoming.Flight(drag,0,false,false);
        }
        if(shot instanceof AbstractHurtingProjectile fire){
            double drag=fire instanceof AbstractWindCharge?1:fire.isInWater()?.8:.95;
            return new Incoming.Flight(drag,fire.accelerationPower,true,true);
        }
        if(shot instanceof ShulkerBullet || shot instanceof LlamaSpit)
            return new Incoming.Flight(.99,0,false,false);
        return null;
    }
}
