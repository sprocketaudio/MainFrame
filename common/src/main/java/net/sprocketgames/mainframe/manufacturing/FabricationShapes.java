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
    private static final Map<String,VoxelShape[]> SHAPES=load();

    static VoxelShape shape(MachineKind kind,Direction front){return SHAPES.get(kind.id)[front.ordinal()];}

    private static Map<String,VoxelShape[]> load(){
        try(var stream=FabricationShapes.class.getResourceAsStream("/assets/mainframe/construction/fabrication_shapes.json")){
            if(stream==null)throw new IOException("Missing fabrication shapes");
            var reader=new InputStreamReader(stream,StandardCharsets.UTF_8);
            Map<String,double[][]> boxes=new Gson().fromJson(reader,new TypeToken<Map<String,double[][]>>(){}.getType());
            return Map.of(MachineKind.PRESS.id,AttachmentShapes.rotate(boxes.get(MachineKind.PRESS.id)),
                    MachineKind.LASER.id,AttachmentShapes.rotate(boxes.get(MachineKind.LASER.id)));
        }catch(IOException error){
            throw new ExceptionInInitializerError(error);
        }
    }
    private FabricationShapes(){}
}
