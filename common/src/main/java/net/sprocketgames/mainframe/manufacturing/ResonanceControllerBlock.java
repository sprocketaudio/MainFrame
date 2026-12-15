package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

/** The tuning heads follow paid work. No attachment ticker or persistent work state. */
public final class ResonanceControllerBlock extends MachineAttachment {
    private static final int PULSE_TICKS = 12;

    public ResonanceControllerBlock(Properties properties) {
        super(properties, Kind.RESONANCE);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.LIT);
    }

    static void pulse(ServerLevel world, BlockPos pos) {
        var state = world.getBlockState(pos);
        if (state.getBlock() instanceof ResonanceControllerBlock && !state.getValue(BlockStateProperties.LIT)) {
            world.setBlock(pos, state.setValue(BlockStateProperties.LIT, true), UPDATE_CLIENTS);
            world.scheduleTick(pos, state.getBlock(), PULSE_TICKS);
        }
    }

    @Override protected void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        if (!state.getValue(BlockStateProperties.LIT)) return;
        var link = path(world, pos);
        if (link != null && world.getBlockEntity(link.host()) instanceof MachineEntity host) {
            long remaining = PULSE_TICKS - host.ticksSinceResonance(pos, world.getGameTime());
            if (remaining > 0) {
                world.scheduleTick(pos, this, (int) remaining);
                return;
            }
        }
        world.setBlock(pos, state.setValue(BlockStateProperties.LIT, false), UPDATE_CLIENTS);
    }
}
