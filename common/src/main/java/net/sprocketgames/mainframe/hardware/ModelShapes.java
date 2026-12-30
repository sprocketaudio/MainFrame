package net.sprocketgames.mainframe.hardware;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Physical parts baked by generate_block_shapes.py. Both sides use the same geometry. */
public final class ModelShapes {
    private static final Map<String,List<Part>> PARTS = load();
    private static final Map<BlockState,VoxelShape> STATES = new ConcurrentHashMap<>();
    private static final Map<BlockState,VoxelShape> STATIONARY = new ConcurrentHashMap<>();
    private static final Map<BlockState,VoxelShape> OUTLINES = new ConcurrentHashMap<>();
    private static final Map<List<Part>,VoxelShape> TARGETS = new ConcurrentHashMap<>();
    private static final Map<List<Part>,VoxelShape> SHAPES = new ConcurrentHashMap<>();

    private ModelShapes() {}

    public static VoxelShape of(BlockState state) {
        var shape = STATES.get(state);
        return shape != null ? shape : STATES.computeIfAbsent(state, s -> resolve(s, Geometry.PHYSICAL));
    }

    public static VoxelShape outline(BlockState state) {
        return OUTLINES.computeIfAbsent(state, s -> resolve(s, Geometry.TARGET));
    }

    public static VoxelShape stationaryOutline(BlockState state) {
        return STATIONARY.computeIfAbsent(state, s -> resolve(s, Geometry.STATIONARY));
    }

    private enum Geometry { PHYSICAL, STATIONARY, TARGET }

    private static VoxelShape resolve(BlockState state, Geometry geometry) {
        boolean outline = geometry == Geometry.TARGET;
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        var parts = PARTS.get(id);
        if (parts == null) throw new IllegalStateException("Missing block profile for " + id);
        var active = new ArrayList<Part>();
        for (var part : parts) {
            if (geometry != Geometry.PHYSICAL && part.moving) continue;
            if (part.matches(state)) active.add(part);
        }
        if (active.isEmpty()) throw new IllegalStateException("Empty block profile for " + state);
        // Lighting, flow and unused connections can all share one physical shape.
        return (outline ? TARGETS : SHAPES).computeIfAbsent(active, partsKey -> combine(partsKey, outline));
    }

    private static VoxelShape combine(List<Part> parts, boolean outline) {
        var shape = Shapes.empty();
        for (var part : parts) {
            shape = Shapes.joinUnoptimized(shape, outline ? part.outline : part.shape, BooleanOp.OR);
        }
        return shape;
    }

    private record Profile(Map<String,String> when, double[][] boxes, boolean moving) {
        Part bake(String id) {
            var conditions = new HashMap<String,Set<String>>();
            when.forEach((key, value) -> conditions.put(key, Set.of(value.split("\\|"))));
            var shape = Shapes.empty();
            for (var box : boxes) {
                var next = Shapes.box(box[0]/16, box[1]/16, box[2]/16, box[3]/16, box[4]/16, box[5]/16);
                shape = Shapes.joinUnoptimized(shape, next, BooleanOp.OR);
            }
            return new Part(conditions, shape, moving ? shape : selection(id, shape), moving);
        }

        // Fill enclosed work areas and gaps within a bank, leaving the physical boxes intact.
        private VoxelShape selection(String id, VoxelShape shape) {
            String facing = when.get("facing");
            return switch (id) {
                case "ram", "dense_ram" -> {
                    // The full-width base sits below the narrower bank of memory sticks.
                    var bank = Shapes.empty();
                    for (var b : boxes) {
                        if (b[1] > 0) bank = Shapes.joinUnoptimized(bank,
                                Shapes.box(b[0]/16, b[1]/16, b[2]/16, b[3]/16, b[4]/16, b[5]/16), BooleanOp.OR);
                    }
                    yield bank.isEmpty() ? shape : Shapes.or(shape, Shapes.create(bank.bounds()));
                }
                // Each fin profile describes one bank, its mounting rails or an exposed edge.
                case "cooling_fin" -> Shapes.create(shape.bounds());
                case "quantum_antenna" -> when.isEmpty() ? Shapes.create(shape.bounds()) : shape;
                case "antenna_element" -> when.isEmpty()
                        ? Shapes.or(shape, Block.box(6.5, 2, 6.5, 9.5, 14, 9.5),
                                Block.box(.5, 3.25, 6.5, 15.5, 12.75, 9.5),
                                Block.box(6.5, 3.25, .5, 9.5, 12.75, 15.5))
                        : shape;
                case "thermoelectric_cell", "thermoelectric_controller", "thermoelectric_output" ->
                        facing == null ? Shapes.create(shape.bounds()) : id.equals("thermoelectric_cell")
                                ? Shapes.or(shape, Block.box(2, 2, 2, 14, 14, 14)) : shape;
                case "resource_interface" -> Shapes.or(shape, switch (facing) {
                    case "up", "down" -> Block.box(3, 0, 3, 13, 16, 13);
                    case "east", "west" -> Block.box(0, 3, 3, 16, 13, 13);
                    default -> Block.box(3, 3, 0, 13, 13, 16);
                });
                case "mineral_extractor" -> fill(shape, facing, 4, 2.5, 2, 12, 12, 11);
                case "induction_furnace" -> fill(shape, facing, 1, 3, 4, 15, 15, 11);
                case "material_synthesiser", "bio_synthesiser" -> fill(shape, facing, 1, 3, 0, 15, 12, 14);
                case "device_dock" -> fill(shape, facing, 2, 7, 5, 14, 9, 12);
                case "software_expansion_bay" -> fill(shape, facing, 1, 2, 1, 15, 14, 3.5);
                case "terminal" -> when.size() != 1 ? shape : fill(shape, facing, 2, 3, 6, 14, 5, 13);
                default -> shape;
            };
        }

        private static VoxelShape fill(VoxelShape shape, String facing, double x, double y, double z,
                                       double endX, double endY, double endZ) {
            var gap = switch (facing) {
                case "north" -> Block.box(x, y, z, endX, endY, endZ);
                case "south" -> Block.box(16-endX, y, 16-endZ, 16-x, endY, 16-z);
                case "east" -> Block.box(16-endZ, y, x, 16-z, endY, endX);
                case "west" -> Block.box(z, y, 16-endX, endZ, endY, 16-x);
                default -> throw new IllegalArgumentException("Invalid horizontal facing " + facing);
            };
            return Shapes.or(shape, gap);
        }
    }

    private record Part(Map<String,Set<String>> when, VoxelShape shape, VoxelShape outline, boolean moving) {
        boolean matches(BlockState state) {
            for (var test : when.entrySet()) {
                var property = state.getBlock().getStateDefinition().getProperty(test.getKey());
                if (property == null || !test.getValue().contains(value(state, property))) return false;
            }
            return true;
        }

        private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) {
            return property.getName(state.getValue(property));
        }
    }

    private static Map<String,List<Part>> load() {
        try (var stream = ModelShapes.class.getResourceAsStream("/assets/mainframe/construction/block_shapes.json")) {
            if (stream == null) throw new IOException("Missing block shapes");
            var reader = new InputStreamReader(stream, StandardCharsets.UTF_8);
            Map<String,List<Profile>> profiles = new Gson().fromJson(reader,
                    new TypeToken<Map<String,List<Profile>>>() {}.getType());
            var result = new HashMap<String,List<Part>>();
            profiles.forEach((id, parts) -> result.put(id, parts.stream().map(profile -> profile.bake(id)).toList()));
            return result;
        } catch (IOException error) {
            throw new ExceptionInInitializerError(error);
        }
    }
}
