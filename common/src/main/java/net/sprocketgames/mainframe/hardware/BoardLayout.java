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
    EXPANDED(13,11,"expanded",List.of()),
    HIGH_PERFORMANCE(13,11,"high_performance",List.of()),
    POWER_BASIC("power",1,4), POWER_BACKUP("power",1,3),
    POWER_ADVANCED("advanced_power",1,4), POWER_ADVANCED_BACKUP("advanced_power",1,3),
    GRAPHICS_DESKTOP("graphics",4,1), GRAPHICS_MINING("graphics",3,2),
    BANK_SINGLE("memory",2,1), BANK_SHARED("memory",3,3),
    DRIVE_SMALL("storage",3,1), DRIVE_LARGE("storage",3,2),
    NETWORK_SOCKET("network",2,1),
    ARRAY_LOCAL("communications",2,1), ARRAY_DIMENSIONAL("communications",2,1),
    TANK_CIRCULATION("reservoir",3,2),
    GENERATOR_BASIC("thermoelectric_generator",1,1),
    GENERATOR_IMPROVED("thermoelectric_generator",3,1),
    GENERATOR_EXTENDED("thermoelectric_generator",5,2),
    GRAPHICS_SIMULATION("graphics",3,6), COMBUSTION_CHAMBER("combustion_chamber",3,3), THERMAL_ARRAY("thermal_array",4,5),
    THERMAL_STATION("thermal_station",13,17), COOLING_LOOP("cooling_loop",13,14), STEAM_POWER("steam_power",13,17),
    CPU_STARTER("cpu",2,2), CPU_PARALLEL("cpu",3,3), BIO_CHAMBER("bio_chamber",5,5);

    public enum Stage { FOUNDATION, CPU, POWER, MEMORY, NETWORK, GRAPHICS, COOLING, STORAGE, COMMUNICATIONS,
        VESSELS, FITTINGS, CHANNELS, PACKAGES, MANIFOLDS, CHAMBER_BASE, CHAMBER_CORE, CHAMBER_SHELL,
        CONVERSION, CONTACTS, HOT_RUN, COLD_RUN, RADIATOR }

    static final List<BoardLayout> THERMAL = List.of(GENERATOR_BASIC, TANK_CIRCULATION, COOLING_LOOP,
            COMBUSTION_CHAMBER, THERMAL_ARRAY, THERMAL_STATION, STEAM_POWER);
    static final List<BoardLayout> COMPUTER = List.of(CPU_STARTER, BANK_SINGLE, GRAPHICS_DESKTOP, POWER_BASIC, DRIVE_SMALL, NETWORK_SOCKET, COMPACT);

    BoardLayout section(){
        return switch(this){
            case CPU_STARTER, CPU_PARALLEL -> CPU_STARTER;
            case BANK_SINGLE, BANK_SHARED -> BANK_SINGLE;
            case GRAPHICS_DESKTOP, GRAPHICS_MINING, GRAPHICS_SIMULATION -> GRAPHICS_DESKTOP;
            case POWER_BASIC, POWER_BACKUP, POWER_ADVANCED, POWER_ADVANCED_BACKUP -> POWER_BASIC;
            case GENERATOR_BASIC, GENERATOR_IMPROVED, GENERATOR_EXTENDED -> GENERATOR_BASIC;
            case DRIVE_SMALL, DRIVE_LARGE -> DRIVE_SMALL;
            case NETWORK_SOCKET, ARRAY_LOCAL, ARRAY_DIMENSIONAL -> NETWORK_SOCKET;
            case CUSTOM, COMPACT, EXPANDED, HIGH_PERFORMANCE -> COMPACT;
            default -> this;
        };
    }

    boolean thermal(){return THERMAL.contains(section());}
    List<BoardLayout> sections(){return thermal()?THERMAL:COMPUTER;}

    List<BoardLayout> variants(){
        return switch(section()){
            case CPU_STARTER -> List.of(CPU_STARTER, CPU_PARALLEL);
            case BANK_SINGLE -> List.of(BANK_SINGLE, BANK_SHARED);
            case GRAPHICS_DESKTOP -> List.of(GRAPHICS_DESKTOP, GRAPHICS_MINING, GRAPHICS_SIMULATION);
            case POWER_BASIC -> List.of(POWER_BASIC, POWER_BACKUP, POWER_ADVANCED, POWER_ADVANCED_BACKUP);
            case GENERATOR_BASIC -> List.of(GENERATOR_BASIC, GENERATOR_IMPROVED, GENERATOR_EXTENDED);
            case DRIVE_SMALL -> List.of(DRIVE_SMALL, DRIVE_LARGE);
            case NETWORK_SOCKET -> List.of(NETWORK_SOCKET, ARRAY_LOCAL, ARRAY_DIMENSIONAL);
            case COMPACT -> List.of(COMPACT, EXPANDED, HIGH_PERFORMANCE, CUSTOM);
            case BIO_CHAMBER -> List.of(BIO_CHAMBER);
            default -> List.of();
        };
    }

    String selectorKey(BoardLayout value,boolean primary){
        if(primary)return thermal() && value!=GENERATOR_BASIC?value.key():"section_"+value.key();
        return "tab_"+value.key();
    }

    boolean hasExampleNote(){
        return switch(this){
            case COMPACT, CUSTOM, CPU_STARTER, CPU_PARALLEL, BANK_SINGLE, BANK_SHARED,
                    GRAPHICS_DESKTOP, GRAPHICS_SIMULATION, TANK_CIRCULATION, THERMAL_ARRAY, BIO_CHAMBER -> true;
            default -> false;
        };
    }

    // Only the closed-shell close-up illustrates the retrofit. The base plan stays buildable without it.
    public BlockPos feedPreview(int stage){
        if((this!=COMBUSTION_CHAMBER && this!=STEAM_POWER) || stage!=Stage.CHAMBER_SHELL.ordinal()+1)return null;
        for(var cell:cells)if(cell.id().equals("coolant_pipe") && cell.stages().contains(Stage.CHAMBER_CORE))
            return cell.pos().above();
        return null;
    }
    enum Placement { MATCH, MISSING, WRONG_BLOCK, ALIGN_X, ALIGN_Z, FACE, TRACE_EDGES }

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
        // Reference layouts still check the exact state, including the terminal screen direction.
        public boolean matches(BlockState state){return placement(state,0,false)==Placement.MATCH;}
        Placement overlayPlacement(BlockState state,int orientation){
            return placement(state,orientation,true);
        }
        private Placement placement(BlockState state,int orientation,boolean overlay){
            if(state.isAir())return Placement.MISSING;
            if(!BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals("mainframe:"+id))
                return Placement.WRONG_BLOCK;
            if(state.hasProperty(CpuParts.Ram.ALONG_X))return ramPlacement(orientation,state.getValue(CpuParts.Ram.ALONG_X));
            var facing=state.hasProperty(BlockStateProperties.FACING)?BlockStateProperties.FACING:BlockStateProperties.HORIZONTAL_FACING;
            if(!acceptsFacing(orientation,state.hasProperty(facing)?state.getValue(facing):null,overlay))
                return Placement.FACE;
            if(HardwareBlocks.isTrace(state) && HardwareBlocks.SurfaceTrace.isolatedFaces(state)!=isolatedFaces(state.getBlock(),orientation))
                return Placement.TRACE_EDGES;
            return Placement.MATCH;
        }
        Placement ramPlacement(int orientation,boolean alongX){
            Direction along=Boolean.parseBoolean(properties.get("along_x"))?Direction.EAST:Direction.SOUTH;
            boolean wantX=worldFacing(along,orientation).getAxis()==Direction.Axis.X;
            if(alongX==wantX)return Placement.MATCH;
            return wantX?Placement.ALIGN_X:Placement.ALIGN_Z;
        }
        boolean acceptsFacing(int orientation,Direction actual,boolean overlay){
            var face=face();
            return face==null || (overlay && id.equals("terminal")) || actual==worldFacing(face,orientation);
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
            case POWER_BASIC, POWER_BACKUP, POWER_ADVANCED, POWER_ADVANCED_BACKUP -> Direction.EAST;
            default -> Direction.SOUTH;
        };
    }

    public static BoardLayout forController(String id){
        return switch(id){
            case "cpu_control", "processor" -> CPU_STARTER;
            case "parallel_unit" -> CPU_PARALLEL;
            case "ram" -> BANK_SINGLE;
            case "dense_ram" -> BANK_SHARED;
            case "graphics_controller", "graphics_output", "graphics_capacity" -> GRAPHICS_DESKTOP;
            case "graphics_processor" -> GRAPHICS_MINING;
            case "matrix_processor" -> GRAPHICS_SIMULATION;
            case "power_controller", "power_input", "power_cable", "power_distributor", "power_interface", "compact_power_socket", "power_socket", "concealed_power_cable" -> POWER_BASIC;
            case "advanced_power_controller", "advanced_power_input" -> POWER_ADVANCED;
            case "backup_battery" -> POWER_BACKUP;
            case "advanced_backup_battery" -> POWER_ADVANCED_BACKUP;
            case "motherboard_tile", "hardware_connector", "hardware_casing", "hardware_inspection_casing",
                    "circuit_trace", "contact_bridge", "wiring_tool", "terminal", "display_panel", "display_patch_lead",
                    "display_cable", "concealed_display_cable" -> COMPACT;
            case "network_controller", "network_cable", "patch_lead", "concealed_network_cable" -> NETWORK_SOCKET;
            case "drive_controller", "drive_platter" -> DRIVE_SMALL;
            case "communications_array", "antenna_element", "tablet" -> ARRAY_LOCAL;
            case "quantum_antenna" -> ARRAY_DIMENSIONAL;
            case "coolant_reservoir", "reservoir_glass", "reservoir_input",
                    "reservoir_supply", "reservoir_return" -> TANK_CIRCULATION;
            case "coolant_pipe", "coolant_port", "thermal_conductor", "cooling_fin" -> COOLING_LOOP;
            case "thermoelectric_generator" -> GENERATOR_BASIC;
            case "combustion_controller", "combustion_casing", "combustion_fuel_input",
                    "combustion_water_feed","combustion_fluid_input", "combustion_fluid_output" -> COMBUSTION_CHAMBER;
            case "thermoelectric_controller", "thermoelectric_cell", "thermoelectric_output" -> THERMAL_ARRAY;
            default -> null;
        };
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
    static Direction worldFacing(Direction face,int orientation){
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
