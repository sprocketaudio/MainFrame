package net.sprocketgames.mainframe.manufacturing;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;

final class FabricationShapes {
    private static final String PRESS_OUTLINE="press_outline";
    private static final Map<String,VoxelShape[]> SHAPES=load();

    static VoxelShape shape(MachineKind kind,Direction front){return SHAPES.get(kind.id)[front.ordinal()];}
    static VoxelShape outline(MachineKind kind,Direction front){
        return kind==MachineKind.PRESS?SHAPES.get(PRESS_OUTLINE)[front.ordinal()]:shape(kind,front);
    }

    private static Map<String,VoxelShape[]> load(){
        try(var stream=FabricationShapes.class.getResourceAsStream("/assets/mainframe/construction/fabrication_shapes.json")){
            if(stream==null)throw new IOException("Missing fabrication shapes");
            var reader=new InputStreamReader(stream,StandardCharsets.UTF_8);
            Map<String,double[][]> boxes=new Gson().fromJson(reader,new TypeToken<Map<String,double[][]>>(){}.getType());
            var press=boxes.get(MachineKind.PRESS.id);
            // The shaft and head move through the open work area and do not contribute a selection outline.
            var outline=java.util.Arrays.stream(press).filter(box->!pressRam(box)).toArray(double[][]::new);
            return Map.of(MachineKind.PRESS.id,AttachmentShapes.rotate(press),PRESS_OUTLINE,AttachmentShapes.rotate(outline),
                    MachineKind.LASER.id,AttachmentShapes.rotate(boxes.get(MachineKind.LASER.id)));
        }catch(IOException error){
            throw new ExceptionInInitializerError(error);
        }
    }
    private static boolean pressRam(double[] box){
        return box[0]>=5 && box[3]<=11 && box[2]>=4 && box[5]<=10 && box[1]>=8;
    }
    private FabricationShapes(){}
}
