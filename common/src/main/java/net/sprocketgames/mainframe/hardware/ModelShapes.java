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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Physical parts baked by generate_block_shapes.py. Both sides use the same geometry. */
public final class ModelShapes {
    private static final Map<String,List<Part>> PARTS = load();
    private static final Map<BlockState,VoxelShape> STATES = new ConcurrentHashMap<>();
    private static final Map<BlockState,VoxelShape> OUTLINES = new ConcurrentHashMap<>();
    private static final Map<List<Part>,VoxelShape> SHAPES = new ConcurrentHashMap<>();

    private ModelShapes() {}

    public static VoxelShape of(BlockState state) {
        var shape = STATES.get(state);
        return shape != null ? shape : STATES.computeIfAbsent(state, s -> resolve(s, false));
    }

    public static VoxelShape stationaryOutline(BlockState state) {
        return OUTLINES.computeIfAbsent(state, s -> resolve(s, true));
    }

    private static VoxelShape resolve(BlockState state, boolean stationaryOnly) {
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        var parts = PARTS.get(id);
        if (parts == null) throw new IllegalStateException("Missing block profile for " + id);
        var active = new ArrayList<Part>();
        for (var part : parts) {
            if (stationaryOnly && part.moving) continue;
            if (part.matches(state)) active.add(part);
        }
        if (active.isEmpty()) throw new IllegalStateException("Empty block profile for " + state);
        // Lighting, flow and unused connections can all share one physical shape.
        return SHAPES.computeIfAbsent(active, ModelShapes::combine);
    }

    private static VoxelShape combine(List<Part> parts) {
        var shape = Shapes.empty();
        for (var part : parts) {
            shape = Shapes.joinUnoptimized(shape, part.shape, BooleanOp.OR);
        }
        return shape;
    }

    private record Profile(Map<String,String> when, double[][] boxes, boolean moving) {
        Part bake() {
            var conditions = new HashMap<String,Set<String>>();
            when.forEach((key, value) -> conditions.put(key, Set.of(value.split("\\|"))));
            var shape = Shapes.empty();
            for (var box : boxes) {
                var next = Shapes.box(box[0]/16, box[1]/16, box[2]/16, box[3]/16, box[4]/16, box[5]/16);
                shape = Shapes.joinUnoptimized(shape, next, BooleanOp.OR);
            }
            return new Part(conditions, shape, moving);
        }
    }

    private record Part(Map<String,Set<String>> when, VoxelShape shape, boolean moving) {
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
            profiles.forEach((id, parts) -> result.put(id, parts.stream().map(Profile::bake).toList()));
            return result;
        } catch (IOException error) {
            throw new ExceptionInInitializerError(error);
        }
    }
}
