package net.sprocketgames.mainframe.hardware.wiring;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

public final class NetworkSwitchBlock extends JackFixtureBlock {
    static final BooleanProperty REAR_RIGID = BooleanProperty.create("rear_rigid");

    public NetworkSwitchBlock(Properties properties,String id){
        super(properties,id,CableRoutes.Domain.NETWORK);
        registerDefaultState(defaultBlockState().setValue(REAR_RIGID,false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(REAR_RIGID);
    }
}
