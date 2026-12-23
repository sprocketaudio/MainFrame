package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.shapes.*;
import net.sprocketgames.mainframe.runtime.AdvancedNetwork;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

public final class RecallPad extends CpuControlBlock {
    private static final VoxelShape SHAPE=Shapes.box(0,0,0,1,.25,1);
    RecallPad(Properties props){
        super(props.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(LIT,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(LIT);}
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){return SHAPE;}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world,BlockState initial,BlockEntityType<T> type){
        if(world.isClientSide())return null;
        return (level,pos,state,entity)->{
            if((level.getGameTime()+pos.hashCode())%20!=0 || !(entity instanceof CpuEntity pad))return;
            boolean powered=pad.ownerId()!=null && AdvancedNetwork.softwareHost(pad,pad.ownerId())!=null;
            if(powered!=state.getValue(LIT))level.setBlock(pos,state.setValue(LIT,powered),2);
        };
    }
}
