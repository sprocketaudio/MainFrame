package net.sprocketgames.mainframe.watch;

import net.minecraft.core.BlockPos;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Only trace loaded sections. Always stop at the first collision, including on the server. */
final class AbilityAim {
    record Hit(Vec3 point,LivingEntity target){}
    private static BlockHitResult trace(Player p,Vec3 start,Vec3 end){
        var level=p.level();
        var a=BlockPos.containing(start);
        var b=BlockPos.containing(end);
        if(!level.hasChunksAt(Math.min(a.getX(),b.getX()),Math.min(a.getZ(),b.getZ()),
                Math.max(a.getX(),b.getX()),Math.max(a.getZ(),b.getZ())))return null;
        return level.clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
    }
    static Hit aim(Player p,Ability ability){
        Vec3 start=p.getEyePosition(),dir=p.getLookAngle();
        int range=ability.range();
        Vec3 end=start.add(dir.scale(range));
        BlockHitResult block=null;
        for(int i=0;i<range;i+=8){
            Vec3 next=start.add(dir.scale(Math.min(range,i+8)));
            var result=trace(p,start.add(dir.scale(i)),next);
            if(result==null){end=start.add(dir.scale(i));break;}
            if(result.getType()!=HitResult.Type.MISS){block=result;end=result.getLocation();break;}
        }
        if(ability==Ability.DISCHARGE){
            Hit closest=null;
            for(var e:p.level().getEntities(p,new AABB(start,end).inflate(.1),e->e instanceof LivingEntity && e.isAlive() && e.isPickable() && !e.isSpectator())){
                var point=e.getBoundingBox().clip(start,end).orElse(null);
                if(point==null || point.distanceToSqr(start)>=end.distanceToSqr(start))continue;
                closest=new Hit(point,(LivingEntity)e);
                end=point;
            }
            return closest;
        }
        if(ability!=Ability.BLINK || block==null || block.getDirection()==Direction.DOWN)return null;
        // A side hit may land on the near ledge or the top lip, never behind the hit face.
        var face=block.getDirection();
        var pos=block.getBlockPos();
        for(int i=0;i<2;i++){
            BlockPos floor=i==0?pos:pos.relative(face).below();
            if(!p.level().hasChunkAt(floor))continue;
            var shape=p.level().getBlockState(floor).getCollisionShape(p.level(),floor);
            if(shape.isEmpty())continue;
            Vec3 feet=new Vec3(floor.getX()+.5,floor.getY()+shape.max(Direction.Axis.Y),floor.getZ()+.5);
            if(p.position().distanceTo(feet)>range || p.position().distanceToSqr(feet)<.25 || !safe(p,p.level(),feet))continue;
            var sight=trace(p,start,feet.add(0,p.getEyeHeight(Pose.STANDING),0));
            if(sight!=null && sight.getType()==HitResult.Type.MISS)return new Hit(feet,null);
        }
        return null;
    }
    static Vec3 recall(ServerPlayer player,ServerLevel level,CpuEntity cpu,CpuEntity pad){
        if(pad!=null){
            var landing=landing(player,level,pad.getBlockPos());
            if(landing!=null)return landing;
        }
        var board=cpu.formation().inspection().motherboard();
        if(board==null)return null;
        var centre=cpu.getBlockPos();
        var tiles=cpu.formation().hardwarePositions().stream().filter(p->p.y()==board.y())
                .map(p->new BlockPos(p.x(),p.y(),p.z())).sorted(java.util.Comparator.comparingDouble(centre::distSqr)).toList();
        for(var pos:tiles){
            if(!level.hasChunkAt(pos) || !id(level,pos).equals("mainframe:motherboard_tile"))continue;
            var point=landing(player,level,pos);
            if(point!=null)return point;
        }
        for(int radius=1;radius<=8;radius++)for(int y=board.y();y>=board.y()-2;y--)
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
                var pos=new BlockPos(centre.getX()+x,y,centre.getZ()+z);
                if(!level.hasChunkAt(pos) || level.getBlockState(pos).isAir() || level.getBlockState(pos).hasBlockEntity()
                        || id(level,pos).startsWith("mainframe:"))continue;
                var point=landing(player,level,pos);
                if(point!=null)return point;
            }
        return null;
    }
    private static String id(Level level,BlockPos pos){
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
    }
    private static Vec3 landing(ServerPlayer player,ServerLevel level,BlockPos pos){
        var shape=level.getBlockState(pos).getCollisionShape(level,pos);
        if(shape.isEmpty())return null;
        var feet=pos.getBottomCenter().add(0,shape.max(Direction.Axis.Y),0);
        if(!safe(player,level,feet))return null;
        var box=player.getDimensions(Pose.STANDING).makeBoundingBox(feet);
        if(!level.getEntities(player,box,e->e.isAlive() && !e.isSpectator() && (e instanceof LivingEntity || e.isPickable())).isEmpty())return null;
        for(var at:BlockPos.betweenClosed(BlockPos.containing(feet),BlockPos.containing(feet.x,box.maxY,feet.z))){
            if(!AccessPolicy.allowed(level,at,player.getUUID()) || !at.equals(pos) && !level.getBlockState(at).canBeReplaced())return null;
        }
        return feet;
    }
    static boolean safe(Player player,Level level,Vec3 feet){
        var box=player.getDimensions(Pose.STANDING).makeBoundingBox(feet);
        var pos=BlockPos.containing(feet.add(0,-.001,0));
        var lo=BlockPos.containing(box.minX,box.minY-.01,box.minZ);
        var hi=BlockPos.containing(box.maxX,box.maxY,box.maxZ);
        if(!level.isInWorldBounds(lo)||!level.isInWorldBounds(hi)||!level.getWorldBorder().isWithinBounds(lo)
                ||!level.getWorldBorder().isWithinBounds(hi)||!level.hasChunksAt(lo.getX()-1,lo.getZ()-1,hi.getX()+1,hi.getZ()+1))return false;
        var state=level.getBlockState(pos);
        if(state.isAir() || state.getCollisionShape(level,pos).isEmpty() || !state.getCollisionShape(level,pos).bounds().move(pos).intersects(box.move(0,-.02,0)))return false;
        if(!level.noCollision(player,box) || level.noCollision(player,box.move(0,-.02,0)))return false;
        for(var at:BlockPos.betweenClosed(lo,hi)){
            var candidate=level.getBlockState(at);
            if(!candidate.getFluidState().isEmpty() || candidate.is(Blocks.FIRE)||candidate.is(Blocks.SOUL_FIRE)
                    ||candidate.is(Blocks.CACTUS)||candidate.is(Blocks.MAGMA_BLOCK)||candidate.is(Blocks.POWDER_SNOW)
                    ||candidate.is(Blocks.CAMPFIRE)||candidate.is(Blocks.SOUL_CAMPFIRE)||candidate.is(Blocks.SWEET_BERRY_BUSH)
                    ||candidate.is(Blocks.NETHER_PORTAL)||candidate.is(Blocks.END_PORTAL)||candidate.is(Blocks.WITHER_ROSE))return false;
        }
        return !(level instanceof ServerLevel server) || AccessPolicy.allowed(server,pos,player.getUUID());
    }
}
