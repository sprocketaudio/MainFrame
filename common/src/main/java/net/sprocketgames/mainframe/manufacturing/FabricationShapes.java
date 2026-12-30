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
    private static final String PRESS_OUTLINE="press_outline", LASER_OUTLINE="laser_outline";
    private static final String PRESS_FRAME="press_frame";
    private static final Map<String,VoxelShape[]> SHAPES=load();

    static VoxelShape pressFrame(Direction front){return SHAPES.get(PRESS_FRAME)[front.ordinal()];}

    static VoxelShape shape(MachineKind kind,Direction front){return SHAPES.get(kind.id)[front.ordinal()];}
    static VoxelShape outline(MachineKind kind,Direction front){
        return SHAPES.get(kind==MachineKind.PRESS?PRESS_OUTLINE:LASER_OUTLINE)[front.ordinal()];
    }

    private static Map<String,VoxelShape[]> load(){
        try(var stream=FabricationShapes.class.getResourceAsStream("/assets/mainframe/construction/fabrication_shapes.json")){
            if(stream==null)throw new IOException("Missing fabrication shapes");
            var reader=new InputStreamReader(stream,StandardCharsets.UTF_8);
            Map<String,double[][]> boxes=new Gson().fromJson(reader,new TypeToken<Map<String,double[][]>>(){}.getType());
            var press=boxes.get(MachineKind.PRESS.id);
            var laser=boxes.get(MachineKind.LASER.id);
            // The ram moves through the work area. Only the fixed frame gets a hover outline.
            var frame=java.util.Arrays.stream(press)
                    .filter(b -> !(b[0]>=5 && b[3]<=11 && b[2]>=4 && b[5]<=10 && b[1]>=8))
                    .toArray(double[][]::new);
            // A single stationary target spans the work bed, including the travel of the tool.
            return Map.of(MachineKind.PRESS.id, AttachmentShapes.rotate(press),
                    PRESS_FRAME, AttachmentShapes.rotate(frame),
                    PRESS_OUTLINE, withWorkArea(press, new double[]{3,3,2,13,14,12}),
                    MachineKind.LASER.id, AttachmentShapes.rotate(laser),
                    LASER_OUTLINE, withWorkArea(laser, new double[]{2,2,2,14,14,13}));
        }catch(IOException error){
            throw new ExceptionInInitializerError(error);
        }
    }
    private static VoxelShape[] withWorkArea(double[][] boxes, double[] area){
        var outline=java.util.Arrays.copyOf(boxes,boxes.length+1);
        outline[boxes.length]=area;
        return AttachmentShapes.rotate(outline);
    }
    private FabricationShapes(){}
}
