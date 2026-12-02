package net.sprocketgames.basecontrol.hardware.wiring;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

public final class DisplayJunctionBlock extends JackFixtureBlock {
    public DisplayJunctionBlock(Properties properties,String id){
        super(properties,id,CableRoutes.Domain.DISPLAY);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        super.createBlockStateDefinition(builder);
        PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(builder::add);
    }
}
