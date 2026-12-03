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
    CUSTOM(10,9,"compact",List.of(
            "..#####...",
            "..#####...",
            "..######..",
            "########..",
            "########..",
            "##########",
            "#########.",
            "....#####.",
            "......###.")),
    COMPACT(8,8,"compact",List.of()),
    EXPANDED(11,10,"expanded",List.of()),
    HIGH_PERFORMANCE(17,15,"high_performance",List.of());

    public enum Stage { FOUNDATION, CPU, POWER, MEMORY, NETWORK, GRAPHICS, COOLING, STORAGE, COMMUNICATIONS }
    public record Cell(BlockPos pos, String id, Set<Stage> stages, Map<String,String> properties) {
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
            return face==null || state.hasProperty(BlockStateProperties.FACING)
                    && state.getValue(BlockStateProperties.FACING)==worldFacing(face,orientation);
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
    private final BlockPos controlOffset;
    public final List<Cell> cells;
    public final Map<String,Integer> materials;

    BoardLayout(int width,int depth,String example,List<String> footprint) {
        this.width=width;
        this.depth=depth;
        var parts=new ArrayList<Cell>();
        for(int z=0;z<depth;z++)for(int x=0;x<width;x++){
            char tile=footprint.isEmpty() ? '#' : footprint.get(z).charAt(x);
            if(tile!='.')parts.add(new Cell(new BlockPos(x,0,z),"motherboard_tile",
                    Set.of(Stage.FOUNDATION),Map.of()));
        }
        loadExample(example,parts);
        controlOffset=parts.stream().filter(cell->cell.id().equals("cpu_control")).findFirst().orElseThrow().pos();
        cells=List.copyOf(parts);
        height=parts.stream().mapToInt(cell->cell.pos().getY()+1).max().orElseThrow();
        var counts=new TreeMap<String,Integer>();
        parts.forEach(cell->counts.merge(cell.id(),1,Integer::sum));
        materials=Collections.unmodifiableMap(counts);
    }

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
