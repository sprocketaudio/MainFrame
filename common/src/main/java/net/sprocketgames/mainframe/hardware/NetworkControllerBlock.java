package net.sprocketgames.mainframe.hardware;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The controller remains a solid machine, with a focused hit target at each network socket. */
final class NetworkControllerBlock extends CpuControlBlock {
    private static final double HALF = 1.25 / 16d;
    private static final double SOCKET_FACE = 1 / 16d;
    private static final double SOCKET_BACK = 1.75 / 16d;
    private static final VoxelShape[] SOCKETS = socketShapes();
    private static final VoxelShape OUTLINE = outlineShape();

    NetworkControllerBlock(Properties properties) {
        super(properties);
    }

    private static VoxelShape[] socketShapes() {
        var shapes = new VoxelShape[Direction.values().length];
        for (var face : Direction.values()) {
            double low = .5 - HALF;
            double high = .5 + HALF;
            shapes[face.ordinal()] = switch (face) {
                case DOWN -> Shapes.box(low, SOCKET_FACE, low, high, SOCKET_BACK, high);
                case UP -> Shapes.box(low, 1 - SOCKET_BACK, low, high, 1 - SOCKET_FACE, high);
                case NORTH -> Shapes.box(low, low, SOCKET_FACE, high, high, SOCKET_BACK);
                case SOUTH -> Shapes.box(low, low, 1 - SOCKET_BACK, high, high, 1 - SOCKET_FACE);
                case WEST -> Shapes.box(SOCKET_FACE, low, low, SOCKET_BACK, high, high);
                case EAST -> Shapes.box(1 - SOCKET_BACK, low, low, 1 - SOCKET_FACE, high, high);
            };
        }
        return shapes;
    }

    private static VoxelShape outlineShape() {
        var shape = Shapes.empty();
        for (var socket : SOCKETS) shape = Shapes.or(shape, socket);
        return shape.optimize();
    }

    @Override
    protected VoxelShape getShape(net.minecraft.world.level.block.state.BlockState state,
                                  BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE;
    }

    @Override
    protected VoxelShape getCollisionShape(net.minecraft.world.level.block.state.BlockState state,
                                           BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.block();
    }
}
