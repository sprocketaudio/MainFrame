package net.sprocketgames.basecontrol.hardware;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Construction anchor. Hardware identity and executable programs belong to the CPU. */
abstract class BoardEntity extends BlockEntity {
    private UUID owner;
    int layout,orientation;
    BoardEntity(BlockPos pos, BlockState state) { super(CpuPlatform.boardType(),pos,state); }
    UUID owner() { return owner; }
    void restore(UUID owner, int layout,int orientation) {
        this.owner = owner;
        this.orientation=orientation>=2 && orientation<=5?orientation:0;
        this.layout = Math.clamp(layout, 0, BoardLayout.values().length - 1);
    }
    void select(int selection) { layout = selection; setChanged(); }
}
