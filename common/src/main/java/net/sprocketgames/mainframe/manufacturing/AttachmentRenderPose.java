package net.sprocketgames.mainframe.manufacturing;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class AttachmentRenderPose {
    private AttachmentRenderPose() {}

    static void orient(PoseStack pose,BlockState state){
        var facing=state.getValue(BlockStateProperties.FACING);
        var yaw=facing==Direction.DOWN?MachineAttachment.mountedTop(state):facing.getAxis().isHorizontal()?facing:Direction.NORTH;
        pose.translate(.5,.5,.5);
        pose.mulPose(Axis.YP.rotationDegrees(180-yaw.toYRot()));
        if(facing.getAxis().isVertical())pose.mulPose(Axis.XP.rotationDegrees(facing==Direction.UP?90:-90));
        pose.translate(-.5,-.5,-.5);
    }
}
