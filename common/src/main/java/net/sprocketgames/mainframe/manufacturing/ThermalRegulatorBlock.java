package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

/** Visual heat follows paid work. The active texture handles the continuous pulse. */
public final class ThermalRegulatorBlock extends MachineAttachment {
    private static final int HOT = 8;
    private static final int IDLE_TICKS = 12;
    private static final int COOL_STEP = 5;
    private static final IntegerProperty HEAT = IntegerProperty.create("fin_heat", 0, HOT);

    public ThermalRegulatorBlock(Properties properties) {
        super(properties, Kind.THERMAL);
        registerDefaultState(defaultBlockState().setValue(HEAT, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HEAT);
    }

    static void pulse(ServerLevel world, BlockPos pos) {
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof ThermalRegulatorBlock)) return;
        int heat = state.getValue(HEAT);
        if (heat != 0) return;
        setHeat(world, pos, state, heat + 1);
    }

    private static void setHeat(ServerLevel world, BlockPos pos, BlockState state, int heat) {
        world.setBlock(pos, state.setValue(HEAT, heat), UPDATE_CLIENTS);
        if (heat > 0) world.scheduleTick(pos, state.getBlock(), heat == HOT ? IDLE_TICKS : 2);
    }

    @Override protected void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        int heat = state.getValue(HEAT);
        if (heat == 0) return;
        var connection = path(world, pos);
        if (connection != null && world.getBlockEntity(connection.host()) instanceof MachineEntity host) {
            long last = host.lastProductiveTick();
            if (last != Long.MIN_VALUE) {
                long remaining = IDLE_TICKS - (world.getGameTime() - last);
                if (remaining > 0) {
                    if (heat < HOT) setHeat(world, pos, state, heat + 1);
                    else world.scheduleTick(pos, this, (int) remaining);
                    return;
                }
            }
        }
        world.setBlock(pos, state.setValue(HEAT, heat - 1), UPDATE_CLIENTS);
        if (heat > 1) world.scheduleTick(pos, this, COOL_STEP);
    }
}
