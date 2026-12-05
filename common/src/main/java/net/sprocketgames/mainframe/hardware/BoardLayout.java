package net.sprocketgames.mainframe.hardware;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/** Coordinates describe the unrotated example in its own footprint. */
public enum BoardLayout {
    CUSTOM(9,8,"compact",List.of(
            "######...",
            "######...",
            "######...",
            "#########",
            "#########",
            "#########",
            "#########",
            "#########")),
    COMPACT(9,8,"compact",List.of()),
    EXPANDED(11,10,"expanded",List.of()),
    HIGH_PERFORMANCE(17,15,"high_performance",List.of()),
    POWER_BASIC("power",1,4), POWER_BACKUP("power",1,3),
    POWER_ADVANCED("advanced_power",1,4), POWER_ADVANCED_BACKUP("advanced_power",1,3),
    GRAPHICS_DESKTOP("graphics",4,1), GRAPHICS_MINING("graphics",3,2),
    BANK_SINGLE("memory",2,1), BANK_SHARED("memory",3,3),
    DRIVE_SMALL("storage",3,1), DRIVE_LARGE("storage",3,2),
    NETWORK_SOCKET("network",2,1),
    ARRAY_LOCAL("communications",2,1), ARRAY_DIMENSIONAL("communications",2,3),
    TANK_SMALL("reservoir",1,1), TANK_CIRCULATION("reservoir",3,2),
    GENERATOR_BASIC("thermoelectric_generator",1,1),
    GENERATOR_IMPROVED("thermoelectric_generator",3,1),
    GENERATOR_EXTENDED("thermoelectric_generator",5,2);

    public enum Stage { FOUNDATION, CPU, POWER, MEMORY, NETWORK, GRAPHICS, COOLING, STORAGE, COMMUNICATIONS }
    public record Cell(BlockPos pos, String id, Set<Stage> stages, Map<String,String> properties) {
        boolean fluidSource(){return id.equals("minecraft:water") || id.equals("minecraft:lava");}
        String materialId(){return fluidSource()?id+"_bucket":id;}
        public boolean inStage(int focus){
            return focus==0 || stages.contains(Stage.values()[focus-1]);
        }
        public Direction face(){
            return properties.containsKey("facing") ? Direction.byName(properties.get("facing")) : null;
        }
        public BlockState state(Block block){
            var result=block.defaultBlockState();
            for(var entry:properties.entrySet()){
                var property=block.getStateDefinition().getProperty(entry.getKey());
                if(property==null)throw new IllegalStateException("Invalid property "+entry.getKey()+" for "+id);
                result=withValue(result,property,entry.getValue());
            }
            return result;
        }
        private static <T extends Comparable<T>> BlockState withValue(BlockState state,Property<T> property,String value){
            return state.setValue(property,property.getValue(value).orElseThrow());
        }
        public boolean matches(BlockState state){return matches(state,0);}
        boolean matches(BlockState state,int orientation) {
            return sameBlock(state,orientation) && (!HardwareBlocks.isTrace(state)
                    || HardwareBlocks.SurfaceTrace.isolatedFaces(state)==isolatedFaces(state.getBlock(),orientation));
        }
        boolean sameBlock(BlockState state,int orientation){
            if(!BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("mainframe:"+id))return false;
            if (state.hasProperty(CpuParts.Ram.ALONG_X)) {
                Direction along = Boolean.parseBoolean(properties.get("along_x")) ? Direction.EAST : Direction.SOUTH;
                return state.getValue(CpuParts.Ram.ALONG_X) == (worldFacing(along,orientation).getAxis()==Direction.Axis.X);
            }
            var face=face();
            if(face==null)return true;
            var facing=state.hasProperty(BlockStateProperties.FACING)?BlockStateProperties.FACING:BlockStateProperties.HORIZONTAL_FACING;
            return state.hasProperty(facing) && state.getValue(facing)==worldFacing(face,orientation);
        }
        int isolatedFaces(Block block,int orientation){
            int stored=HardwareBlocks.SurfaceTrace.isolatedFaces(state(block));
            int result=0;
            for(var direction:Direction.values()){
                if((stored & (1<<direction.ordinal()))!=0)result|=1<<worldFacing(direction,orientation).ordinal();
            }
            return result;
        }
    }

    public final int width,depth,height;
    public final String topic;
    private final BlockPos controlOffset;
    public final List<Cell> cells;
    public final Map<String,Integer> materials;

    BoardLayout(int width,int depth,String example,List<String> footprint) {
        this("computer",width,depth,example,footprint);
    }
    BoardLayout(String topic,int width,int depth){
        this(topic,width,depth,null,List.of());
    }
    BoardLayout(String topic,int width,int depth,String example,List<String> footprint){
        this.topic=topic;
        this.width=width;
        this.depth=depth;
        var parts=new ArrayList<Cell>();
        if(wholeComputer())for(int z=0;z<depth;z++)for(int x=0;x<width;x++){
            char tile=footprint.isEmpty() ? '#' : footprint.get(z).charAt(x);
            if(tile!='.')parts.add(new Cell(new BlockPos(x,0,z),"motherboard_tile",
                    Set.of(Stage.FOUNDATION),Map.of()));
        }
        loadExample(example==null?key():example,parts);
        controlOffset=wholeComputer()?parts.stream().filter(cell->cell.id().equals("cpu_control")).findFirst().orElseThrow().pos():BlockPos.ZERO;
        cells=List.copyOf(parts);
        height=parts.stream().mapToInt(cell->cell.pos().getY()+1).max().orElseThrow();
        var counts=new TreeMap<String,Integer>();
        parts.forEach(cell->counts.merge(cell.materialId(),1,Integer::sum));
        materials=Collections.unmodifiableMap(counts);
    }

    public boolean wholeComputer(){return topic.equals("computer");}

    Direction previewFront(){
        String frontBlock=wholeComputer()?"terminal":
                topic.equals("thermoelectric_generator")?"thermoelectric_generator":null;
        if(frontBlock!=null)return cells.stream().filter(cell->cell.id().equals(frontBlock))
                .map(Cell::face).filter(face->face!=null && face.getAxis().isHorizontal())
                .findFirst().orElse(Direction.SOUTH);
        // These layouts run north-south, so the east face shows the full assembly.
        return switch(this){
            case POWER_BASIC, POWER_BACKUP, POWER_ADVANCED, POWER_ADVANCED_BACKUP, ARRAY_DIMENSIONAL -> Direction.EAST;
            default -> Direction.SOUTH;
        };
    }

    public static BoardLayout forController(String id){
        return switch(id){
            case "cpu_control", "motherboard_tile" -> COMPACT;
            case "power_controller" -> POWER_BASIC;
            case "advanced_power_controller" -> POWER_ADVANCED;
            case "network_controller" -> NETWORK_SOCKET;
            case "graphics_controller" -> GRAPHICS_DESKTOP;
            case "drive_controller" -> DRIVE_SMALL;
            case "communications_array" -> ARRAY_LOCAL;
            case "ram" -> BANK_SINGLE;
            case "dense_ram" -> BANK_SHARED;
            case "coolant_reservoir" -> TANK_SMALL;
            case "thermoelectric_generator" -> GENERATOR_BASIC;
            default -> null;
        };
    }
    List<BoardLayout> examples(){return java.util.Arrays.stream(values()).filter(v->v.topic.equals(topic)).toList();}

    private static void loadExample(String name,List<Cell> parts){
        String path="/assets/mainframe/board_layouts/"+name+".txt";
        try(var input=BoardLayout.class.getResourceAsStream(path)){
            if(input==null)throw new IllegalStateException("Missing board layout "+path);
            try(var reader=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))){
                String line;
                while((line=reader.readLine())!=null){
                    if(line.isBlank() || line.startsWith("#"))continue;
                    String[] columns=line.strip().split("\\s+");
                    var pos=new BlockPos(Integer.parseInt(columns[0]),Integer.parseInt(columns[1]),Integer.parseInt(columns[2]));
                    var stages=EnumSet.noneOf(Stage.class);
                    for(String stage:columns[3].split("\\+"))stages.add(Stage.valueOf(stage));
                    var properties=new LinkedHashMap<String,String>();
                    if(columns.length==6)for(String property:columns[5].split(",")){
                        String[] assignment=property.split("=",2);
                        properties.put(assignment[0],assignment[1]);
                    }
                    parts.add(new Cell(pos,columns[4],Set.copyOf(stages),Map.copyOf(properties)));
                }
            }
        }catch(IOException e){
            throw new IllegalStateException("Could not read board layout "+path,e);
        }
    }

    BlockPos worldPosition(BlockPos control,BlockPos cell,int orientation){
        int x=cell.getX()-controlOffset.getX(),y=cell.getY()-controlOffset.getY(),z=cell.getZ()-controlOffset.getZ();
        return switch(Direction.values()[orientation]){
            case NORTH -> control.offset(-x,y,-z);
            case EAST -> control.offset(z,y,-x);
            case WEST -> control.offset(-z,y,x);
            default -> control.offset(x,y,z);
        };
    }
    private static Direction worldFacing(Direction face,int orientation){
        if(!face.getAxis().isHorizontal())return face;
        return switch(Direction.values()[orientation]){
            case NORTH -> face.getOpposite();
            case EAST -> face.getCounterClockWise();
            case WEST -> face.getClockWise();
            default -> face;
        };
    }
    public String key(){return name().toLowerCase(Locale.ROOT);}
}
