package net.sprocketgames.mainframe.hardware.wiring;

import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.hardware.CpuEntity;

public final class BroadcastHubBlock extends JackFixtureBlock implements EntityBlock {
    private final BiFunction<BlockPos,BlockState,BlockEntity> create;

    public BroadcastHubBlock(Properties properties,BiFunction<BlockPos,BlockState,BlockEntity> create) {
        super(properties,"group_hub",CableRoutes.Domain.NETWORK);
        this.create=create;
        registerDefaultState(defaultBlockState().setValue(NetworkSwitchBlock.REAR_RIGID,false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(NetworkSwitchBlock.REAR_RIGID);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) {
        return create.apply(pos,state);
    }

    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack item) {
        super.setPlacedBy(level,pos,state,placer,item);
        if (level instanceof net.minecraft.server.level.ServerLevel && level.getBlockEntity(pos) instanceof CpuEntity hub)
            hub.placed(placer instanceof Player player ? player.getUUID() : null);
    }

    public static boolean isInput(BlockState state,int port) {
        return isInput(front(state),port);
    }
    static boolean isInput(Direction facing,int port) {return port==facing.getOpposite().ordinal();}

    // Saved routes from the previous 14-by-12-by-12 housing keep their original socket IDs.
    static int previousAnchor(Direction facing,int port) {
        if (!facing.getAxis().isHorizontal()) return -1;
        var normal=PortGeometry.normal(facing);
        if (isInput(facing,port))
            return PortGeometry.faceAnchor(new Vec3(.5,6/16d,.5).subtract(normal.scale(6/16d)));
        int jack=port-WireMap.Port.FRONT;
        if (jack<0 || jack>=4) return -1;
        double x=jack%2==0 ? -3/16d : 3/16d;
        double y=jack<2 ? 8.5/16 : 3.5/16;
        var centre=new Vec3(.5,y,.5).add(normal.scale(6/16d)).add(right(facing).scale(x));
        return PortGeometry.pack(centre,facing);
    }
}
