package net.sprocketgames.mainframe.terminal;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.sprocketgames.mainframe.core.LogicProgram;
import net.sprocketgames.mainframe.core.ComputingResources;
import net.sprocketgames.mainframe.core.GraphicsCard;
import net.sprocketgames.mainframe.core.HardwareSurvey;
import net.sprocketgames.mainframe.core.BridgeTopology;
import net.sprocketgames.mainframe.core.StarterRule.Input;

/** Descriptions reference the same input, node and application identities as the running desktop. */
public final class DesktopReference {
    enum Section { ALL, GETTING_STARTED, HARDWARE, APPLICATIONS, SENSORS, ACTUATORS, NODES, EXAMPLES, INTEGRATIONS }
    public record Entry(Section section,String group,String id,String title,String text,Input input,String action,
                 List<String> equipment,List<String> resources,List<Part> parts) {
        String searchText(){
            var words=new StringBuilder(title).append(' ').append(text).append(' ').append(id).append(' ').append(DesktopReference.text(group));
            for(var part:parts)words.append(' ').append(DesktopReference.text(part.heading)).append(' ').append(part.body);
            for(String item:equipment)words.append(' ').append(DesktopResource.lookup("item",item).label());
            for(String id:resources)words.append(' ').append(DesktopResource.lookup(resourceFamily(this),id).label());
            return words.toString().toLowerCase(Locale.ROOT);
        }
    }
    public record Part(String heading,String body){}
    private static Part part(String heading,String key,Object... values){return new Part(heading,text(key,values));}
    private static Entry topic(Section section,String id,Part... parts){
        return new Entry(section,key(section),id,text(id),text(id+".intro"),null,"",List.of(),List.of(),List.of(parts));
    }
    static String key(Enum<?> value){return value.name().toLowerCase(Locale.ROOT);}
    static String text(String key,Object... args){return Component.translatable("mainframe.help."+key,args).getString();}
    static String measurement(Input input){return Component.translatable("gui.mainframe.input."+input.ordinal()).getString();}
    static String provider(Input input){
        return switch(input){
            case AE2_MONITOR_ITEMS -> "ae2";
            case CREATE_RPM -> "create";
            case MEKANISM_JOULES,MEKANISM_CHEMICAL,MEKANISM_CHEMICAL_FLOW,CHEMICAL_CAPACITY,CHEMICAL_PERCENT -> "mekanism";
            default -> "";
        };
    }
    static String resourceFamily(Entry entry){
        return entry.section()==Section.SENSORS && entry.input()!=null?DesktopResource.family(entry.input()):"item";
    }
    static String group(Input input){
        return switch(input){
            case STORED_FE,FE_CAPACITY,FE_PERCENT,ENERGY_FLOW,MEKANISM_JOULES -> "energy";
            case ITEM_COUNT,ITEM_FLOW,AE2_MONITOR_ITEMS -> "items";
            case STORED_FLUID,FLUID_CAPACITY,FLUID_PERCENT,FLUID_FLOW,COOLANT_VOLUME,COOLANT_CAPACITY,COOLANT_FILL,COOLANT_TEMPERATURE,COOLANT_CIRCULATION,COOLANT_HEAT -> "fluids";
            case MEKANISM_CHEMICAL,MEKANISM_CHEMICAL_FLOW,CHEMICAL_CAPACITY,CHEMICAL_PERCENT -> "chemicals";
            case PLAYER_NEARBY,REDSTONE_INPUT -> "environment";
            case CREATE_RPM -> "rotation";
            default -> "computer";
        };
    }
    private static List<String> equipment(Input input,List<String> providers){
        return switch(input){
            case ITEM_COUNT -> providers.contains("mekanism")?List.of("minecraft:chest","minecraft:barrel","mekanism:basic_energy_cube"):List.of("minecraft:chest","minecraft:barrel");
            case STORED_FE,FE_CAPACITY,FE_PERCENT -> providers.contains("mekanism")?List.of("mainframe:power_controller","mekanism:basic_energy_cube"):List.of("mainframe:power_controller");
            case MEKANISM_JOULES -> List.of("mekanism:basic_energy_cube");
            case COOLANT_VOLUME,COOLANT_CAPACITY,COOLANT_FILL,COOLANT_TEMPERATURE,COOLANT_CIRCULATION,COOLANT_HEAT -> List.of("mainframe:coolant_reservoir","mainframe:reservoir_glass");
            case STORED_FLUID,FLUID_CAPACITY,FLUID_PERCENT -> List.of("minecraft:water_bucket");
            case ITEM_FLOW,FLUID_FLOW,ENERGY_FLOW,MEKANISM_CHEMICAL_FLOW -> List.of("mainframe:resource_interface");
            case MEKANISM_CHEMICAL,CHEMICAL_PERCENT,CHEMICAL_CAPACITY -> List.of("mekanism:basic_chemical_tank");
            case AE2_MONITOR_ITEMS -> List.of("ae2:storage_monitor");
            case CREATE_RPM -> List.of("create:shaft");
            case PLAYER_NEARBY -> List.of("mainframe:sensor","minecraft:stone");
            case REDSTONE_INPUT -> List.of("minecraft:redstone_block");
            default -> List.of("mainframe:cpu_control");
        };
    }
    private static String equipmentText(Input input){
        return switch(input){
            case ITEM_FLOW,FLUID_FLOW,ENERGY_FLOW,MEKANISM_CHEMICAL_FLOW -> "flow";
            case COOLANT_VOLUME,COOLANT_CAPACITY,COOLANT_FILL,COOLANT_TEMPERATURE,COOLANT_CIRCULATION,COOLANT_HEAT -> "reservoir";
            case AE2_MONITOR_ITEMS -> "ae2";
            case MEKANISM_JOULES -> "joules";
            case PLAYER_NEARBY -> "players";
            case REDSTONE_INPUT -> "redstone";
            default -> group(input);
        };
    }
    static final String CPU_HARDWARE = "hardware.cpu";
    static List<net.sprocketgames.mainframe.hardware.BoardLayout> constructionExamples(String article) {
        return switch(article) {
            case CPU_HARDWARE, "start.board" -> List.of(net.sprocketgames.mainframe.hardware.BoardLayout.COMPACT);
            case "hardware.ram" -> List.of(net.sprocketgames.mainframe.hardware.BoardLayout.BANK_SINGLE);
            case "hardware.power" -> List.of(net.sprocketgames.mainframe.hardware.BoardLayout.POWER_BASIC,
                    net.sprocketgames.mainframe.hardware.BoardLayout.POWER_ADVANCED);
            case "hardware.cooling" -> List.of(net.sprocketgames.mainframe.hardware.BoardLayout.TANK_SMALL);
            case "power_generation" -> List.of(net.sprocketgames.mainframe.hardware.BoardLayout.GENERATOR_BASIC);
            case "hardware.network" -> List.of(net.sprocketgames.mainframe.hardware.BoardLayout.NETWORK_SOCKET);
            case "hardware.graphics" -> List.of(net.sprocketgames.mainframe.hardware.BoardLayout.GRAPHICS_DESKTOP);
            case "production.partitions" -> List.of(net.sprocketgames.mainframe.hardware.BoardLayout.DRIVE_SMALL);
            case "tablet" -> List.of(net.sprocketgames.mainframe.hardware.BoardLayout.ARRAY_LOCAL);
            default -> List.of();
        };
    }
    public static Entry cpuHardwareArticle(){
        return new Entry(Section.HARDWARE,"hardware",CPU_HARDWARE,text(CPU_HARDWARE),text("cpu.overview"),
                null,"",List.of(),List.of(),List.of(part("cpu.construction","cpu.build"),
                part("cpu.board","cpu.connections"),part("cpu.components","cpu.parts"),
                part("processing_capacity","cpu.capacity"),part("cpu.utilisation","cpu.example"),
                part("cpu.thermal","cpu.cooling"),part("cpu.liquid","cpu.loop"),part("cpu.diagnostics","cpu.checks")));
    }
    private static Entry sensorArticle(Input input,List<String> providers){
        String mod=provider(input);
        String id="input."+key(input), group=group(input);
        var parts=new ArrayList<Part>();
        parts.add(part("compatible","works."+equipmentText(input)));
        if(input==Input.ITEM_COUNT && providers.contains("mekanism"))parts.add(part("cube","cube.body"));
        String instructions=switch(input){
            case STORED_FE,FE_CAPACITY,FE_PERCENT -> "use.energy";
            default -> input.selectable()?"use.select":"use.sensor";
        };
        parts.add(part("how",instructions));
        parts.add(part("try",id+".try"));
        if(!mod.isEmpty())parts.add(part("requires","integration."+mod));
        List<String> resources=input.fluid()?List.of("minecraft:water","minecraft:lava"):input.chemical()?List.of("mekanism:oxygen"):List.of();
        return new Entry(Section.SENSORS,group,id,measurement(input),text(id),input,"",equipment(input,providers),resources,List.copyOf(parts));
    }
    static List<Entry> catalog(List<String> providers){
        var entries=new ArrayList<Entry>();
        entries.add(topic(Section.GETTING_STARTED,"start.first",
                part("first.workshop","first.rule"),part("first.expand","first.next")));
        entries.add(topic(Section.GETTING_STARTED,"start.board",
                part("cpu.construction","board.tiles"),part("board.circuits","board.traces"),part("board.boot","board.desktop")));
        entries.add(topic(Section.GETTING_STARTED,"start.faults",
                part("board.boot","faults.boot"),part("faults.devices","faults.cables"),part("faults.limits","faults.work")));
        entries.add(topic(Section.GETTING_STARTED,"start.access",
                part("access.team","access.permissions"),part("access.loaded","access.routes")));
        entries.add(topic(Section.HARDWARE,"hardware.ram",
                part("cpu.construction","ram.build"),part("upgrade","ram.capacity",ComputingResources.memory(ComputingResources.OS_MB))));
        entries.add(topic(Section.HARDWARE,"hardware.power",
                part("cpu.construction","power.cabinet"),part("how","power.supply")));
        entries.add(topic(Section.HARDWARE,"power_generation",
                new Part("power_generation.first",text("power_generation.first.body")+"\n\n"+text("power_generation.first.connect")),
                new Part("power_generation.improve",text("power_generation.improve.body")+"\n\n"+
                        text("power_generation.improve.fins")+"\n\n"+text("power_generation.improve.ice")),
                new Part("power_generation.cables",text("power_generation.cables.body")+"\n\n"+text("power_generation.cables.compatibility"))));
        entries.add(topic(Section.HARDWARE,"hardware.cooling",
                part("cooling.placement","cooling.conductors"),part("cooling.plumbing","cooling.flow"),
                part("cooling.readings","cooling.exchange"),part("cooling.water","cooling.reservoir")));
        entries.add(topic(Section.HARDWARE,"hardware.network",
                part("cpu.construction","network.build",HardwareSurvey.ADDRESSES_PER_CONTROLLER),part("how","network.devices")));
        entries.add(topic(Section.HARDWARE,"hardware.cables",part("cables.rules","cables.rules_body"),
                part("cables.sockets","cables.socket_colours"),part("cables.patch","cables.leads"),
                part("cables.route","cables.bends"),part("cables.disconnect","cables.remove")));
        entries.add(topic(Section.HARDWARE,"hardware.concealed",part("cables.install","cables.reel"),
                part("cables.socket","cables.wall"),part("cables.reverse","cables.reversal")));
        entries.add(topic(Section.HARDWARE,"hardware.wireless",
                part("how","wireless.pair",BridgeTopology.RANGE),part("faults.devices","wireless.diagnose")));
        entries.add(topic(Section.HARDWARE,"hardware.displays",
                part("how","display.terminal"),part("upgrade","display.panels")));
        entries.add(topic(Section.HARDWARE,"hardware.devices",
                part("how","devices.mount"),part("settings_heading","devices.control")));
        entries.add(cpuHardwareArticle());
        entries.add(new Entry(Section.HARDWARE,"hardware","hardware.broadcast",text("group"),
                text("broadcast.overview"),null,"",List.of("mainframe:group_hub","mainframe:sensor","mainframe:actuator"),
                List.of(),List.of(part("how","broadcast.connect"),part("try","broadcast.example"))));
        entries.add(new Entry(Section.HARDWARE,"hardware","hardware.router",text("hardware.router"),
                text("router.overview"),null,"",List.of("mainframe:network_router","mainframe:network_cable"),
                List.of(),List.of(part("how","router.connect"),part("settings_heading","router.master"))));
        entries.add(new Entry(Section.HARDWARE,"hardware","hardware.freestanding",text("hardware.freestanding"),
                text("freestanding.overview"),null,"",List.of("mainframe:freestanding_network_switch",
                "mainframe:freestanding_display_bus"),List.of(),
                List.of(part("how","freestanding.connect"),part("compatible","freestanding.cables"))));
        entries.add(new Entry(Section.HARDWARE,"hardware","hardware.graphics",text("hardware.graphics"),text("gpu.overview"),
                null,"",List.of("mainframe:graphics_controller","mainframe:graphics_processor","mainframe:graphics_capacity","mainframe:graphics_output"),
                List.of(),List.of(part("cpu.construction","gpu.build"),part("cpu.components","gpu.electronics"),
                new Part("processing_capacity",text("gpu.compute",ComputingResources.gpu(GraphicsCard.PROCESSOR_CAPACITY),
                        ComputingResources.memory(GraphicsCard.MEMORY_CAPACITY),GraphicsCard.DISPLAY_SLOTS_PER_MEMORY)),
                part("cpu.thermal","gpu.cooling"))));
        for(var input:Input.values()){
            if(input.systemOnly())continue;
            String mod=provider(input);
            if(!mod.isEmpty() && !providers.contains(mod))continue;
            entries.add(sensorArticle(input,providers));
        }
        for(String action:List.of("redstone","gate")){
            var equipment=action.equals("gate")?List.of("mainframe:actuator","mainframe:resource_interface"):List.of("mainframe:actuator","minecraft:redstone_lamp","minecraft:piston");
            entries.add(new Entry(Section.ACTUATORS,"actuators",action,text(action),text(action+"_hint"),null,action,equipment,List.of(),
                    List.of(part("compatible",action+".works"),part("how",action+".use"),part("try",action+".try"))));
        }
        for(String provider:providers){
            String id="integration."+provider;
            entries.add(new Entry(Section.INTEGRATIONS,"integrations",id,text("mod."+provider),text(id),null,"",List.of(),List.of(),
                    List.of(part("compatible",id+".works"),part("how",id+".use"))));
        }
        for(var kind:LogicProgram.Kind.values()){
            String id="node."+key(kind);
            entries.add(new Entry(Section.NODES,"nodes",id,Component.translatable("mainframe.station.node."+key(kind)).getString(),text(id),null,"",
                    kind==LogicProgram.Kind.TREND?List.of("mainframe:drive_controller","mainframe:drive_platter"):List.of(),List.of(),
                    List.of(part("settings_heading",id+".settings"),part("try",id+".try"),part("missing","missing."+ (kind==LogicProgram.Kind.CLOCK?"clock":"signal")))));
        }
        for(String name:List.of("light","stock","generator","filter","cycle","fall")){
            String id="example."+name;
            List<String> gear=switch(name){
                case "light" -> List.of("mainframe:sensor","mainframe:actuator","minecraft:redstone_lamp");
                case "stock" -> List.of("minecraft:barrel","minecraft:oak_log","mainframe:sensor","mainframe:actuator");
                case "generator" -> List.of("minecraft:coal","mainframe:sensor","mainframe:actuator");
                case "filter" -> List.of("mainframe:resource_interface","minecraft:gold_ingot","minecraft:iron_ingot");
                case "cycle" -> List.of("mainframe:actuator","minecraft:piston");
                default -> List.of("mainframe:drive_controller","mainframe:drive_platter","minecraft:redstone_lamp");
            };
            entries.add(new Entry(Section.EXAMPLES,"examples",id,text(id),text(id+".intro"),null,"",gear,List.of(),
                    List.of(part("needs",id+".needs"),part("settings_heading",id+".body"),part("expect",id+".result"))));
        }
        for(var app:StationScreenBase.App.values()){
            String name=key(app),id="app."+name;
            entries.add(new Entry(Section.APPLICATIONS,"applications",id,Component.translatable("mainframe.station."+name).getString(),
                    text(id),null,"",switch(app){
                        case ANALYTICS -> List.of("mainframe:drive_controller","mainframe:drive_platter");
                        case MINING -> List.of("mainframe:graphics_processor","mainframe:drive_platter");
                        case MANUFACTURING -> List.of("mainframe:material_synthesiser","mainframe:induction_furnace");
                        case EDIT,PROGRAMS -> List.of("mainframe:ram");
                        case DEVICES -> List.of("mainframe:network_controller","mainframe:sensor","mainframe:actuator");
                        case PORT -> List.of("mainframe:resource_interface");default -> List.of();
                    },List.of(),List.of(part("requires",id+".requires"),part("upgrade",id+".upgrade"),part("workload","demand."+name))));
        }
        entries.add(new Entry(Section.HARDWARE,"hardware","production.partitions",text("production.partitions"),text("production.partitions.body"),null,"",
                List.of("mainframe:drive_controller","mainframe:drive_platter"),List.of(),List.of(part("how","production.partitions.use"))));
        for(String machine:List.of("material_synthesiser","induction_furnace")){
            String id="production."+machine;
            entries.add(new Entry(Section.HARDWARE,"hardware",id,Component.translatable("block.mainframe."+machine).getString(),
                    text(id),null,"",List.of("mainframe:"+machine),List.of(),
                    machine.equals("induction_furnace")?List.of(part("how",id+".use"),part("power_processing",id+".work"),
                            part("expanding_production",id+".expand")):List.of(part("how",id+".use"),part("workload",id+".work"))));
        }
        entries.add(new Entry(Section.HARDWARE,"hardware","production.io",text("production.io"),text("production.io.body"),null,"",
                List.of("mainframe:material_synthesiser","mainframe:induction_furnace"),List.of(),
                List.of(part("how","production.io.use"),part("try","production.io.buffers"))));
        entries.add(new Entry(Section.EXAMPLES,"examples","production.line",text("production.line"),text("production.line.body"),null,"",
                List.of("mainframe:material_synthesiser","mainframe:induction_furnace"),List.of("minecraft:raw_iron","minecraft:raw_copper"),
                List.of(part("how","production.line.use"),part("try","production.line.buffers"))));
        entries.add(new Entry(Section.APPLICATIONS,"applications","tablet",text("tablet"),text("tablet.body"),null,"",
                List.of("mainframe:tablet","mainframe:communications_array"),List.of(),
                List.of(part("requires","tablet.requires"),part("cpu.construction","tablet.array"),
                        part("upgrade","tablet.upgrade",HardwareSurvey.BLOCKS_PER_ANTENNA,
                                HardwareSurvey.BLOCKS_PER_ANTENNA*HardwareSurvey.MAX_ANTENNAS_PER_ARRAY),part("workload","tablet.demand"))));
        entries.sort(java.util.Comparator.comparing(Entry::title,String.CASE_INSENSITIVE_ORDER).thenComparing(Entry::id));
        return List.copyOf(entries);
    }
    static List<String> related(String id){
        return switch(id){
            case "start.first" -> List.of("hardware.devices","start.board","start.faults");
            case "start.board" -> List.of(CPU_HARDWARE,"hardware.ram","hardware.power","hardware.displays");
            case "start.faults" -> List.of("start.board","hardware.cables","hardware.cooling","app.processes");
            case "start.access" -> List.of("hardware.router","hardware.wireless","tablet");
            case CPU_HARDWARE -> List.of("start.board","hardware.cooling","hardware.graphics");
            case "hardware.network","hardware.cables" -> List.of("hardware.concealed","hardware.freestanding","hardware.wireless","hardware.router");
            case "hardware.devices" -> List.of("redstone","gate","hardware.broadcast","example.light");
            case "hardware.displays" -> List.of("hardware.graphics","app.displays","app.monitor","tablet");
            case "hardware.cooling" -> List.of(CPU_HARDWARE,"hardware.graphics","input.coolant_temperature");
            case "app.mining","app.manufacturing" -> List.of("production.partitions","production.line","production.material_synthesiser","production.induction_furnace");
            case "app.analytics" -> List.of("production.partitions","app.monitor","node.trend");
            case "app.programs","app.edit" -> List.of("hardware.devices","example.light","example.stock");
            default -> List.of();
        };
    }
    private DesktopReference(){}
}
