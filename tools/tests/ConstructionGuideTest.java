package net.sprocketgames.mainframe.hardware;

import java.util.HashMap;
import java.util.HashSet;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.HardwareSurvey.*;

/** Surveys the cells actually drawn by the construction viewer, without opening a game. */
public final class ConstructionGuideTest {
    private static final Cell AIR = new Cell(Part.OTHER);
    private static final List<String> FACES = List.of("down","up","north","south","west","east");
    private final BoardLayout layout;
    private final Map<Pos, Cell> world = new HashMap<>();
    private final Set<Pos> sockets = new HashSet<>();
    private Pos controller;

    private ConstructionGuideTest(BoardLayout layout) { this.layout = layout; }

    private void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(layout + ": " + message);
    }

    private void put(Pos p, Cell cell) {
        check(world.putIfAbsent(p,cell) == null,"overlapping cells at " + p);
    }

    private void readModel() {
        for (var block : layout.cells) {
            var point = block.pos();
            var p = new Pos(point.getX(),point.getY(),point.getZ());
            check(p.x()>=0 && p.x()<layout.width && p.z()>=0 && p.z()<layout.depth && p.y()>=0,"outside footprint " + p);
            var id = block.id();
            Part part = id.startsWith("reservoir_") || id.equals("coolant_reservoir") ? Part.OTHER
                    : id.equals("terminal") ? Part.DESK_TERMINAL : Part.valueOf(id.toUpperCase(Locale.ROOT));
            int axis = Boolean.parseBoolean(block.properties().get("along_x")) ? 2 : 1;
            int facing = FACES.indexOf(block.properties().getOrDefault("facing",""));
            int mask = 0;
            if (part==Part.CIRCUIT_TRACE || part==Part.CONTACT_BRIDGE) {
                check(facing==1,"traces must face up");
                axis=0;
                int[] directions={4,5,2,3};
                var edges=List.of("u_minus","u_plus","v_minus","v_plus");
                for(int i=0;i<4;i++)if ("3".equals(block.properties().get(edges.get(i)))) mask |= 1<<directions[i];
            }
            put(p,new Cell(part,axis,facing,mask,part!=Part.OTHER));
            if(part==Part.CPU_CONTROL)controller=p;
            if(part==Part.HARDWARE_CONNECTOR)sockets.add(p);
        }
    }

    private void attachFixture() {
        // Join each example's loose connector(s) to a matching CPU face along a straight trace.
        int z=sockets.stream().mapToInt(Pos::z).min().orElseThrow();
        controller=new Pos(-4,1,z);
        for(int x=-4;x<=-2;x++)for(int y=0;y<3;y++)for(int k=z;k<z+3;k++){
            var p=new Pos(x,y,k);
            var part=p.equals(controller)?Part.CPU_CONTROL:x==-4 && y==2 && k==z?Part.PROCESSOR:Part.HARDWARE_CASING;
            put(p,new Cell(part));
        }
        for(var socket:sockets){
            check(socket.x()==0,"fixture socket must face west");
            world.put(new Pos(-2,socket.y(),socket.z()),new Cell(Part.HARDWARE_CONNECTOR));
            put(new Pos(-1,socket.y(),socket.z()),new Cell(Part.CIRCUIT_TRACE,0,1));
        }
        for(int x=-4;x<layout.width;x++)for(int k=0;k<Math.max(layout.depth,z+3);k++)
            put(new Pos(x,-1,k),new Cell(Part.MOTHERBOARD_TILE));
    }

    private void verify() {
        if (layout.topic.equals("thermoelectric_generator")) {
            verifyGenerator();
            return;
        }
        readModel();
        if (layout.topic.equals("reservoir")) {
            check(world.size()==layout.width*layout.height*layout.depth,"reservoir must be a filled cuboid");
            for(var entry:world.entrySet()){
                int face=entry.getValue().facing();
                if(face>=0) check(!world.containsKey(entry.getKey().relative(face)),"port faces into the tank");
            }
            return;
        }
        if(!layout.wholeComputer())attachFixture();
        for(var entry:world.entrySet()){
            var part=entry.getValue().part();
            if(part==Part.CIRCUIT_TRACE || part==Part.CONTACT_BRIDGE)
                check(world.getOrDefault(entry.getKey().relative(0),AIR).part()==Part.MOTHERBOARD_TILE,"unsupported trace at "+entry.getKey());
        }
        var survey = new HardwareSurvey(controller,p->world.getOrDefault(p,AIR),65_536,128);
        while(survey.status()==Status.INSPECTING)survey.advance(256);
        var result=survey.result();
        check(result.status()==Status.FORMED,result.status()+" at "+result.location());
        check(result.inspection().warnings().isEmpty(),result.inspection().warnings().toString());
        check(result.inspection().assemblyFaults().isEmpty(),result.inspection().assemblyFaults().toString());
        check(result.networkControllers().size()==count("network_controller"),"network controller missing");
        check(result.powerControllers().size()==count("power_controller")+count("advanced_power_controller"),"power cabinet missing");
        check(result.graphicsControllers().size()==count("graphics_controller"),"graphics card missing");
        check(result.drives().size()==count("drive_controller") && result.platters().size()==count("drive_platter"),"drive or platter missing");
        check(result.communications().size()==count("communications_array") && result.quantumAntennas().size()==count("quantum_antenna"),"array missing");
        check(result.memoryMb()==1024*(count("ram")+4*count("dense_ram")),"RAM absent from survey");
        var protectedParts = EnumSet.of(Part.MOTHERBOARD_TILE, Part.CPU_CONTROL, Part.PROCESSOR,
                Part.HARDWARE_CASING, Part.HARDWARE_INSPECTION_CASING, Part.HARDWARE_CONNECTOR,
                Part.RAM, Part.DENSE_RAM, Part.POWER_CONTROLLER, Part.ADVANCED_POWER_CONTROLLER,
                Part.DRIVE_CONTROLLER, Part.DRIVE_PLATTER, Part.NETWORK_CONTROLLER, Part.COMMUNICATIONS_ARRAY,
                Part.ANTENNA_ELEMENT, Part.QUANTUM_ANTENNA, Part.GRAPHICS_CONTROLLER,
                Part.GRAPHICS_OUTPUT, Part.GRAPHICS_CAPACITY, Part.GRAPHICS_PROCESSOR, Part.COOLING_FIN);
        var snowMembers = Set.copyOf(result.hardwarePositions());
        for (var entry : world.entrySet()) {
            var part = entry.getValue().part();
            boolean motherboardSupport = part != Part.MOTHERBOARD_TILE
                    || entry.getKey().y() == result.inspection().motherboard().y();
            if (protectedParts.contains(part) && motherboardSupport)
                check(snowMembers.contains(entry.getKey()), "snow protection missing for " + part + " at " + entry.getKey());
            if (!motherboardSupport || part == Part.OTHER || part == Part.DESK_TERMINAL
                    || part == Part.CIRCUIT_TRACE || part == Part.CONTACT_BRIDGE)
                check(!snowMembers.contains(entry.getKey()), "unrelated block in snow sweep " + entry.getKey());
        }
        check(result.coolingFins().size()==count("cooling_fin"),"CPU fins not dissipating");
        if(layout.wholeComputer()){
            check(result.processing()>0 && result.memoryMb()>=128 && !result.powerControllers().isEmpty(),"boot requirements");
            check(count("terminal")==1 && result.inspection().cards().values().stream().anyMatch(card->card.displaySlots()>0 && !card.displayOutputs().isEmpty()),"desktop hardware");
        }
    }
    private void verifyGenerator() {
        var cells = new HashMap<net.minecraft.core.BlockPos, BoardLayout.Cell>();
        for (var cell : layout.cells)
            check(cells.putIfAbsent(cell.pos(), cell) == null, "overlapping generator cells");
        var generator = layout.cells.stream().filter(c -> c.id().equals("thermoelectric_generator")).findFirst().orElseThrow();
        var front = generator.face();
        var pos = generator.pos();
        var left = front.getCounterClockWise();
        var right = front.getClockWise();
        check(cells.get(pos.below()).id().equals("minecraft:lava") && count("minecraft:lava_bucket")==1, "lava source");
        check(!cells.containsKey(pos.relative(front)) && !cells.containsKey(pos.relative(front.getOpposite())), "clear front and rear");
        var up = net.minecraft.core.Direction.UP;
        int fins = switch (layout) {
            case GENERATOR_BASIC -> 1;
            case GENERATOR_IMPROVED -> 3;
            case GENERATOR_EXTENDED -> 6;
            default -> throw new AssertionError(layout);
        };
        check(count("thermoelectric_generator")==1 && count("cooling_fin")==fins, "material counts");
        if (layout == BoardLayout.GENERATOR_EXTENDED) {
            check(count("thermal_conductor")==2, "two conductors");
            for (var side : List.of(left,right)) {
                var conductor = pos.relative(side);
                check(cells.get(conductor).id().equals("thermal_conductor"), "side conductor");
                for (var face : List.of(up,side,front)) checkFin(cells,conductor.relative(face),face);
            }
        } else {
            checkFin(cells,pos.above(),up);
            if (fins==3) for (var side : List.of(left,right)) checkFin(cells,pos.relative(side),side);
        }
    }

    private void checkFin(Map<net.minecraft.core.BlockPos, BoardLayout.Cell> cells,
                          net.minecraft.core.BlockPos pos, net.minecraft.core.Direction face) {
        var cell = cells.get(pos);
        check(cell!=null && cell.id().equals("cooling_fin") && cell.face()==face
                && !cells.containsKey(pos.relative(face)), "exposed fin at " + pos);
    }
    private int count(String id){return layout.materials.getOrDefault(id,0);}

    public static void main(String[] args) {
        var water=new BoardLayout.Cell(net.minecraft.core.BlockPos.ZERO,"minecraft:water",Set.of(),Map.of());
        if(!water.fluidSource() || !water.materialId().equals("minecraft:water_bucket"))
            throw new AssertionError("Water sources must be selectable fluid cells with a Water Bucket material");
        verifyFluidVertexOffset();
        var itemGuides = new HashMap<>(Map.of(
                "cpu_control", BoardLayout.COMPACT,
                "power_controller", BoardLayout.POWER_BASIC,
                "advanced_power_controller", BoardLayout.POWER_ADVANCED,
                "network_controller", BoardLayout.NETWORK_SOCKET,
                "graphics_controller", BoardLayout.GRAPHICS_DESKTOP,
                "drive_controller", BoardLayout.DRIVE_SMALL,
                "communications_array", BoardLayout.ARRAY_LOCAL,
                "ram", BoardLayout.BANK_SINGLE,
                "dense_ram", BoardLayout.BANK_SHARED,
                "coolant_reservoir", BoardLayout.TANK_SMALL));
        itemGuides.put("thermoelectric_generator", BoardLayout.GENERATOR_BASIC);
        itemGuides.put("motherboard_tile", BoardLayout.COMPACT);
        var reachable = EnumSet.noneOf(BoardLayout.class);
        itemGuides.forEach((item, layout) -> {
            var actual = BoardLayout.forController(item);
            if (actual != layout) throw new AssertionError("Incorrect item guide for " + item);
            reachable.addAll(actual.examples());
        });
        if (!reachable.equals(EnumSet.allOf(BoardLayout.class)) || BoardLayout.forController("processor") != null) {
            throw new AssertionError("Unexpected item shortcut coverage: " + reachable);
        }
        for(var example:BoardLayout.values()){
            new ConstructionGuideTest(example).verify();
            verifyFrontView(example);
            verifyPerspective(example);
            System.out.println("Verified " + example.key());
        }
    }

    private static void verifyFrontView(BoardLayout layout) {
        var front=switch(layout){
            case GENERATOR_BASIC, GENERATOR_IMPROVED, GENERATOR_EXTENDED -> net.minecraft.core.Direction.NORTH;
            case HIGH_PERFORMANCE, POWER_BASIC, POWER_BACKUP, POWER_ADVANCED, POWER_ADVANCED_BACKUP,
                    ARRAY_DIMENSIONAL -> net.minecraft.core.Direction.EAST;
            default -> net.minecraft.core.Direction.SOUTH;
        };
        var eye=BoardGuide.view(layout,BoardGuide.openingYaw(layout),32).invert().getTranslation(new org.joml.Vector3f())
                .sub(layout.width/2f,layout.height/2f,layout.depth/2f);
        eye.y=0;
        if(eye.normalize().dot(front.getStepX(),0,front.getStepZ())<.999f)
            throw new AssertionError(layout + ": default camera must face the front, centred horizontally");
    }

    private static void verifyPerspective(BoardLayout layout) {
        for(int yaw=0;yaw<360;yaw+=45)for(int pitch : new int[]{-80,0,32,85}){
            var view=BoardGuide.view(layout,yaw,pitch);
            float nearest=Float.POSITIVE_INFINITY,farthest=0;
            for(int corner=0;corner<8;corner++){
                var point=new org.joml.Vector3f(
                        (corner&1)*layout.width,((corner>>1)&1)*layout.height,((corner>>2)&1)*layout.depth);
                float depth=-view.transformPosition(point).z;
                nearest=Math.min(nearest,depth);
                farthest=Math.max(farthest,depth);
            }
            // Apparent size varies inversely with depth. No layout should be exaggerated by more than 5:3.
            if(nearest<=.5f || farthest>=128 || farthest/nearest>1.67f)
                throw new AssertionError(layout + ": perspective at yaw " + yaw + ", pitch " + pitch);
        }
    }

    private static void verifyFluidVertexOffset() {
        var pose=new com.mojang.blaze3d.vertex.PoseStack();
        pose.translate(2,3,4);
        float[] transformed=new float[3];
        var type=com.mojang.blaze3d.vertex.VertexConsumer.class;
        var sink=(com.mojang.blaze3d.vertex.VertexConsumer)java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(),new Class<?>[]{type},(proxy,method,args)->{
                    if(method.isDefault())return java.lang.reflect.InvocationHandler.invokeDefault(proxy,method,args);
                    if(method.getName().equals("addVertex") && args.length==3)
                        for(int i=0;i<3;i++)transformed[i]=(Float)args[i];
                    return proxy;
                });
        new GuideFluidVertices(sink,pose.last(),new net.minecraft.core.BlockPos(17,0,-1)).addVertex(1,.75f,15);
        if(!java.util.Arrays.equals(transformed,new float[]{19,3.75f,3}))
            throw new AssertionError("Fluid coordinates must account for section boundaries and the preview camera");
    }
}
