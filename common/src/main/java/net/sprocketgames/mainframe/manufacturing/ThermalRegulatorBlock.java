package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

/** The indicator pulses while the host processes recovery work. */
public final class ThermalRegulatorBlock extends MachineAttachment {
    private static final int CYCLE_TICKS = 20;

    public ThermalRegulatorBlock(Properties properties) {
        super(properties, Kind.THERMAL);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.LIT);
    }

    static void pulse(ServerLevel world, BlockPos pos) {
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof ThermalRegulatorBlock)) return;
        boolean lit = world.getGameTime() % CYCLE_TICKS < CYCLE_TICKS / 2;
        if (state.getValue(BlockStateProperties.LIT) != lit)
            world.setBlock(pos, state.setValue(BlockStateProperties.LIT, lit), UPDATE_CLIENTS);
        world.scheduleTick(pos, state.getBlock(), CYCLE_TICKS);
    }

    @Override protected void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        if (!state.getValue(BlockStateProperties.LIT)) return;
        var connection = path(world, pos);
        if (connection == null || !(world.getBlockEntity(connection.host()) instanceof MachineEntity host)
                || world.getGameTime() - host.lastProductiveTick() >= CYCLE_TICKS)
            world.setBlock(pos, state.setValue(BlockStateProperties.LIT, false), UPDATE_CLIENTS);
    }
}
