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
    private static final Direction[] DIRECTIONS=Direction.values();
    private static final Map<Kind,VoxelShape[]> SHAPES=load();

    private AttachmentShapes(){}

    public static VoxelShape shape(Kind kind,Direction front,int topRotation){
        int index=front==Direction.DOWN && topRotation!=0?DIRECTIONS.length+topRotation-1:front.ordinal();
        return SHAPES.get(kind)[index];
    }

    private static Map<Kind,VoxelShape[]> load(){
        try(var stream=AttachmentShapes.class.getResourceAsStream("/assets/mainframe/construction/attachment_shapes.json")){
            if(stream==null)throw new IOException("Missing attachment shapes");
            var reader=new InputStreamReader(stream,StandardCharsets.UTF_8);
            Map<String,double[][]> boxes=new Gson().fromJson(reader,new TypeToken<Map<String,double[][]>>(){}.getType());
            var shapes=new EnumMap<Kind,VoxelShape[]>(Kind.class);
            for(var kind:Kind.values()){
                if(kind==Kind.HOST)continue;
                var cuboids=boxes.get(kind.id);
                var facings=java.util.Arrays.copyOf(rotate(cuboids),DIRECTIONS.length+3);
                for(int turn=1;turn<=3;turn++)
                    facings[DIRECTIONS.length+turn-1]=shape(cuboids,Direction.DOWN,turn);
                shapes.put(kind,facings);
            }
            return shapes;
        }catch(IOException error){
            throw new ExceptionInInitializerError(error);
        }
    }

    static VoxelShape[] rotate(double[][] boxes){
        var result=new VoxelShape[DIRECTIONS.length];
        for(var front:DIRECTIONS)result[front.ordinal()]=shape(boxes,front,0);
        return result;
    }

    private static VoxelShape shape(double[][] boxes,Direction front,int turn){
        VoxelShape shape=Shapes.empty();
        for(var bounds:boxes){
            var a=point(front,bounds[0],bounds[1],bounds[2]);
            var b=point(front,bounds[3],bounds[4],bounds[5]);
            if(turn!=0){
                var yaw=Direction.from2DDataValue(turn).getOpposite();
                a=point(yaw,a[0],a[1],a[2]);
                b=point(yaw,b[0],b[1],b[2]);
            }
            shape=Shapes.or(shape,Shapes.box(Math.min(a[0],b[0])/16,Math.min(a[1],b[1])/16,Math.min(a[2],b[2])/16,
                    Math.max(a[0],b[0])/16,Math.max(a[1],b[1])/16,Math.max(a[2],b[2])/16));
        }
        return shape.optimize();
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
