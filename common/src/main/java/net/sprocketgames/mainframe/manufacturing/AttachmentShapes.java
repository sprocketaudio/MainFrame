package net.sprocketgames.mainframe.manufacturing;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;

/** Shapes baked from the same cuboids as the six-facing attachment models. */
public final class AttachmentShapes {
    private static final Map<Kind,VoxelShape[]> SHAPES=load();

    private AttachmentShapes(){}

    public static VoxelShape shape(Kind kind,Direction front){
        return SHAPES.get(kind)[front.ordinal()];
    }

    private static Map<Kind,VoxelShape[]> load(){
        try(var stream=AttachmentShapes.class.getResourceAsStream("/assets/mainframe/construction/attachment_shapes.json")){
            if(stream==null)throw new IOException("Missing attachment shapes");
            var reader=new InputStreamReader(stream,StandardCharsets.UTF_8);
            Map<String,double[][]> boxes=new Gson().fromJson(reader,new TypeToken<Map<String,double[][]>>(){}.getType());
            var shapes=new EnumMap<Kind,VoxelShape[]>(Kind.class);
            shapes.put(Kind.CONNECTOR,rotate(boxes.get("attachment_connector")));
            shapes.put(Kind.THERMAL,rotate(boxes.get("thermal_regulator")));
            shapes.put(Kind.RESONANCE,rotate(boxes.get("resonance_controller")));
            shapes.put(Kind.REAGENT,rotate(boxes.get("reagent_injector")));
            return shapes;
        }catch(IOException error){
            throw new ExceptionInInitializerError(error);
        }
    }

    private static VoxelShape[] rotate(double[][] boxes){
        var directions=Direction.values();
        var result=new VoxelShape[directions.length];
        for(var front:directions){
            VoxelShape shape=Shapes.empty();
            for(var bounds:boxes){
                var a=point(front,bounds[0],bounds[1],bounds[2]);
                var b=point(front,bounds[3],bounds[4],bounds[5]);
                shape=Shapes.or(shape,Shapes.box(Math.min(a[0],b[0])/16,Math.min(a[1],b[1])/16,Math.min(a[2],b[2])/16,
                        Math.max(a[0],b[0])/16,Math.max(a[1],b[1])/16,Math.max(a[2],b[2])/16));
            }
            result[front.ordinal()]=shape.optimize();
        }
        return result;
    }

    private static double[] point(Direction front,double x,double y,double z){
        return switch(front){
            case NORTH -> new double[]{x,y,z};
            case EAST -> new double[]{16-z,y,x};
            case SOUTH -> new double[]{16-x,y,16-z};
            case WEST -> new double[]{z,y,16-x};
            case UP -> new double[]{x,16-z,y};
            case DOWN -> new double[]{x,z,16-y};
        };
    }
}
