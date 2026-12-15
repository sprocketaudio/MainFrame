package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.Vec3;

public final class FloorPlacement {
    private FloorPlacement() {}

    /** The far half of a floor tile aims the front horizontally toward the player. */
    public static Direction facing(BlockPlaceContext context){
        return facePlayer(context,0,context.getClickedFace());
    }

    public static Direction mounted(BlockPlaceContext context){
        var face=facing(context);
        if(face==context.getClickedFace())return face;
        var support=context.getClickedPos().relative(face.getOpposite());
        var world=context.getLevel();
        return world.hasChunkAt(support) && !world.getBlockState(support).getCollisionShape(world,support).isEmpty()
                ?face:context.getClickedFace();
    }

    public static Direction facePlayer(BlockPlaceContext context,double threshold,Direction fallback){
        var offset=context.getClickLocation().subtract(context.getClickedPos().getCenter());
        return facePlayer(context.getClickedFace(),context.getHorizontalDirection(),offset,threshold,fallback);
    }

    static Direction facePlayer(Direction clicked,Direction look,Vec3 offset,double threshold,Direction fallback){
        double forward=offset.x*look.getStepX()+offset.z*look.getStepZ();
        return clicked==Direction.UP && forward>threshold?look.getOpposite():fallback;
    }
}
