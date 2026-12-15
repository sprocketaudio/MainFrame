package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

public final class FieldModulatorBlock extends NativeInjector.Housing {
    private static final int GLOW_TICKS=8;

    public FieldModulatorBlock(Properties properties) {
        super(properties,Kind.FIELD);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT,false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.LIT);
    }

    static void glow(ServerLevel world,BlockPos pos,BlockState state) {
        if(state.getValue(BlockStateProperties.LIT))return;
        world.setBlock(pos,state.setValue(BlockStateProperties.LIT,true),UPDATE_CLIENTS);
        world.scheduleTick(pos,state.getBlock(),GLOW_TICKS);
    }

    @Override protected void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random) {
        if(!state.getValue(BlockStateProperties.LIT))return;
        if(world.getBlockEntity(pos) instanceof InjectorEntity field){
            long remaining=GLOW_TICKS-(world.getGameTime()-field.lastFieldPowerUsed());
            if(remaining>0){
                world.scheduleTick(pos,this,(int)remaining);
                return;
            }
        }
        world.setBlock(pos,state.setValue(BlockStateProperties.LIT,false),UPDATE_CLIENTS);
    }
}
