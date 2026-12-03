package net.sprocketgames.mainframe.hardware.power;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;

public class SupplyBlock extends Block implements EntityBlock {
    final Part role;

    SupplyBlock(Properties properties, Part role) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
        this.role = role;
        HardwareBlocks.identify(this, role);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.LIT);
    }

    @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level,
            BlockPos pos, net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (HardwareBlocks.holdingBlock(player)) return net.minecraft.world.InteractionResult.PASS;
        if (player instanceof ServerPlayer sender && level.getBlockEntity(pos) instanceof PowerNode node) {
            var values = node.inspection(sender.getUUID());
            if (values.length > 0) {
                var report = new net.sprocketgames.mainframe.hardware.HardwareReadout(state.getBlock().getName());
                PowerNode.describe(values, report::line);
                report.send(sender);
            }
        }
        return net.minecraft.world.InteractionResult.SUCCESS;
    }

    public static final class Input extends SupplyBlock {
        enum Face implements StringRepresentable {
            SOCKET, CLOSED, JOINED;

            @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
        }

        static final BooleanProperty ADVANCED = BooleanProperty.create("advanced");
        static final Map<Direction, EnumProperty<Face>> FACES = new EnumMap<>(Direction.class);
        static {
            for (Direction side : Direction.values())
                FACES.put(side, EnumProperty.create(side.getSerializedName(), Face.class));
        }

        public static int joinedSides(BlockState state) {
            int mask = 0;
            for (var entry : FACES.entrySet())
                if (state.getValue(entry.getValue()) == Face.JOINED) mask |= 1 << entry.getKey().ordinal();
            return mask;
        }

        public Input(Properties properties) {
            super(properties, Part.POWER_INPUT);
            var state = defaultBlockState().setValue(ADVANCED, false);
            for (var face : FACES.values()) state = state.setValue(face, Face.SOCKET);
            registerDefaultState(state);
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(ADVANCED);
            for (var face : FACES.values()) builder.add(face);
        }
    }

    public static final class Battery extends SupplyBlock {
        public Battery(Properties properties, Part tier) {
            super(properties, tier);
            registerDefaultState(defaultBlockState().setValue(net.sprocketgames.mainframe.hardware.HardwarePanels.JOINS, 0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(net.sprocketgames.mainframe.hardware.HardwarePanels.JOINS);
        }
    }

    public static final class Connector extends Block {
        static final net.minecraft.world.level.block.state.properties.IntegerProperty POLE =
                net.minecraft.world.level.block.state.properties.IntegerProperty.create("pole", 0, 2);
        public Connector(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(POLE, 0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(POLE);
        }
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NativePowerNode(pos, state);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof net.minecraft.server.level.ServerLevel && level.getBlockEntity(pos) instanceof PowerNode node)
            node.place(placer instanceof ServerPlayer player ? player.getUUID() : null);
    }

    static final class CoolingFin extends Block {
        private static final VoxelShape[] SHAPES = {box(0, 10, 0, 16, 16, 16), box(0, 0, 0, 16, 6, 16),
                box(0, 0, 10, 16, 16, 16), box(0, 0, 0, 16, 16, 6), box(10, 0, 0, 16, 16, 16), box(0, 0, 0, 6, 16, 16)};
        CoolingFin(Properties properties) {
            super(properties.noOcclusion());
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
            HardwareBlocks.identify(this, Part.COOLING_FIN);
        }
        static VoxelShape shape(BlockState state) { return SHAPES[state.getValue(BlockStateProperties.FACING).ordinal()]; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(BlockStateProperties.FACING);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(BlockStateProperties.FACING, context.getClickedFace());
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
            return shape(state);
        }
    }
}
