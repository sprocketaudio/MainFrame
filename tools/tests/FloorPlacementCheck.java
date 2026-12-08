package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

public final class FloorPlacementCheck {
    public static void main(String[] args){
        for(var look:Direction.Plane.HORIZONTAL){
            var far=new Vec3(look.getStepX()*.4,0,look.getStepZ()*.4);
            var middle=far.scale(.25);
            if(FloorPlacement.facePlayer(Direction.UP,look,far,1/6d,Direction.DOWN)!=look.getOpposite()
                    || FloorPlacement.facePlayer(Direction.UP,look,middle,1/6d,Direction.DOWN)!=Direction.DOWN
                    || FloorPlacement.facePlayer(Direction.UP,look,far.scale(-1),1/6d,Direction.DOWN)!=Direction.DOWN
                    || FloorPlacement.facePlayer(Direction.NORTH,look,far,1/6d,Direction.SOUTH)!=Direction.SOUTH
                    || FloorPlacement.facePlayer(Direction.UP,look,middle,0,Direction.UP)!=look.getOpposite())
                throw new AssertionError("Incorrect floor placement facing "+look);
        }
        System.out.println("Far-third placement, wall placement and existing connector rule passed in all four directions");
    }
}
