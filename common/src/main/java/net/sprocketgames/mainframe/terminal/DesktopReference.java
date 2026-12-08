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
    enum HelpGroup { GETTING_STARTED, COMPUTING_HARDWARE, POWER_AND_COOLING, WIRING_AND_NETWORKING, PRODUCTION, AUTOMATION, MAINFRAME_OS, MONITORING, INTEGRATIONS }
    record Chapter(String slug) {}
    static final List<Chapter> CHAPTERS=List.of(
            new Chapter("help_discovery"),new Chapter("first_steps"),new Chapter("power"),
            new Chapter("furnaces"),new Chapter("basic_automation"),new Chapter("wiring"),
            new Chapter("electronics"),new Chapter("hardware"),new Chapter("modular_computer"),new Chapter("peripherals"),
            new Chapter("operating_system"),new Chapter("gpu_mining"),new Chapter("material_synthesis"),
            new Chapter("advanced_automation"),new Chapter("monitoring"),new Chapter("beyond_foundations"));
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
    static HelpGroup helpGroup(Entry entry){
        String id=entry.id();
        if(id.startsWith("integration."))return HelpGroup.INTEGRATIONS;
        if(id.equals("hardware.devices") || id.equals("hardware.resource_interface"))return HelpGroup.AUTOMATION;
        if(id.startsWith("input.coolant"))return HelpGroup.POWER_AND_COOLING;
        if(id.startsWith("input.") || id.startsWith("redstone") || id.startsWith("gate") || id.startsWith("node.") || id.startsWith("example."))return HelpGroup.AUTOMATION;
        if(id.startsWith("production.") || id.equals("app.manufacturing") || id.equals("app.mining"))return HelpGroup.PRODUCTION;
        if(id.startsWith("power_") || id.equals("hardware.power") || id.equals("hardware.cooling"))return HelpGroup.POWER_AND_COOLING;
        if(id.equals("tablet") || id.equals("hardware.broadcast") || id.startsWith("hardware.cable") || id.startsWith("hardware.concealed") || id.startsWith("hardware.network") || id.startsWith("hardware.router") || id.startsWith("hardware.wireless") || id.startsWith("hardware.freestanding"))return HelpGroup.WIRING_AND_NETWORKING;
        if(id.equals("start.faults") || id.equals("app.monitor") || id.equals("app.analytics") || id.equals("app.processes"))return HelpGroup.MONITORING;
        if(id.equals("start.access"))return HelpGroup.WIRING_AND_NETWORKING;
        if(id.startsWith("chapter."))return HelpGroup.GETTING_STARTED;
        if(id.startsWith("app."))return HelpGroup.MAINFRAME_OS;
        return HelpGroup.COMPUTING_HARDWARE;
    }
    private static final java.util.Map<String,Integer> REFERENCE_RANKS = referenceRanks();

    private static java.util.Map<String,Integer> referenceRanks(){
        var ranks=new java.util.HashMap<String,Integer>();
        var ordered=List.of(
                "start.first","start.board","hardware.cpu","hardware.ram","hardware.graphics",
                "hardware.displays","power_generation","hardware.power","hardware.cooling","input.coolant_capacity",
                "input.coolant_volume","input.coolant_fill","input.coolant_circulation","input.coolant_temperature","input.coolant_heat",
                "hardware.cables","hardware.network","hardware.freestanding","hardware.concealed","hardware.broadcast",
                "hardware.wireless","hardware.router","tablet","start.access","production.induction_furnace",
                "production.mineral_extractor","production.recovery","production.industrial_press","production.laser_fabricator",
                "app.manufacturing","app.mining","production.partitions","production.material_synthesiser","production.io",
                "production.line","hardware.devices","hardware.resource_interface","redstone","gate","node.sensor",
                "node.threshold","node.and","node.or","node.not","node.delay",
                "node.clock","node.trend","node.action","example.light","example.generator",
                "example.stock","example.filter","example.cycle","example.fall","input.player_nearby",
                "input.redstone_input","input.item_count","input.item_flow","input.ae2_monitor_items","input.stored_fe",
                "input.fe_capacity","input.fe_percent","input.energy_flow","input.mekanism_joules","input.stored_fluid",
                "input.fluid_capacity","input.fluid_percent","input.fluid_flow","input.mekanism_chemical","input.chemical_capacity",
                "input.chemical_percent","input.mekanism_chemical_flow","input.create_rpm","input.cpu_work","input.cpu_utilisation",
                "input.cpu_temperature","input.cpu_supply","input.cpu_backup_draw","input.cpu_free_addresses","input.ram_installed",
                "input.ram_reserved","input.cpu_free_rules","input.gpu_effective_capacity","input.gpu_work","input.gpu_utilisation",
                "input.gpu_throttling","input.gpu_peak_temperature","input.vram_installed","input.vram_reserved","input.storage_installed",
                "input.storage_occupied","input.cpu_free_storage","input.stored_signatures","input.mining_work","input.manufacturing_jobs",
                "input.manufacturing_inputs","input.manufacturing_outputs","app.hardware","app.devices","app.port",
                "app.programs","app.edit","app.displays","app.settings","app.help",
                "app.processes","app.monitor","app.analytics","start.faults","integration.ae2",
                "integration.create","integration.mekanism");
        for(int i=0;i<ordered.size();i++)ranks.put(ordered.get(i),i);
        return java.util.Map.copyOf(ranks);
    }

    static boolean ranked(Entry entry){return REFERENCE_RANKS.containsKey(entry.id());}
    static boolean showsLiveSummary(Entry entry){return entry.id().equals("app.hardware") || entry.id().equals("app.processes");}
    static boolean showsIntroEquipment(Entry entry){
        return switch(entry.id()){
            case "hardware.broadcast","hardware.graphics","hardware.router" -> true;
            default -> false;
        };
    }
    static String groupKey(HelpGroup group){return "group."+key(group);}
    static String chapterTitle(int chapter){return text("guide.chapter."+CHAPTERS.get(chapter).slug());}
    static List<Entry> chapters(){
        return java.util.stream.IntStream.range(0,CHAPTERS.size()).mapToObj(DesktopReference::guidedChapter).toList();
    }
    static Entry guidedChapter(int chapter){
        var topic=CHAPTERS.get(chapter);
        String id="chapter."+topic.slug();
        return new Entry(Section.GETTING_STARTED,"getting_started",id,chapterTitle(chapter),
                text("guide.chapter."+topic.slug()+".body"),null,"",List.of(),List.of(),List.of());
    }
    static String text(String key,Object... args){return Component.translatable("mainframe.help."+key,args).getString();}
    static String measurement(Input input){return Component.translatable("gui.mainframe.input."+input.ordinal()).getString();}
    static String measurementArticleKey(Input input){
        return switch(input){
            case CPU_UTILISATION -> "cpu_utilisation";
            case RAM_USED -> "ram_reserved";
            case RAM_CAPACITY -> "ram_installed";
            case GPU_WORK -> "gpu_work";
            case GPU_CAPACITY -> "gpu_effective_capacity";
            case GPU_UTILISATION -> "gpu_utilisation";
            case VRAM_USED -> "vram_reserved";
            case VRAM_CAPACITY -> "vram_installed";
            case GPU_TEMPERATURE -> "gpu_peak_temperature";
            case GPU_THROTTLING -> "gpu_throttling";
            case STORAGE_USED -> "storage_occupied";
            case STORAGE_CAPACITY -> "storage_installed";
            case MINING_WORK -> "mining_work";
            case MINING_STORAGE -> "stored_signatures";
            case MANUFACTURING_WORKING -> "manufacturing_jobs";
            case MANUFACTURING_INPUT -> "manufacturing_inputs";
            case MANUFACTURING_OUTPUT -> "manufacturing_outputs";
            default -> key(input);
        };
    }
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
            case STORED_FLUID,FLUID_CAPACITY,FLUID_PERCENT -> List.of();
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
    public static Entry generatorArticle(){return catalog(List.of()).stream().filter(e->e.id().equals("power_generation")).findFirst().orElseThrow();}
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
        List<String> resources=input.fluid()?List.of("minecraft:water","minecraft:lava"):input.chemical()?List.of("mekanism:oxygen"):List.of();
        return new Entry(Section.SENSORS,group,id,measurement(input),text(id),input,"",equipment(input,providers),resources,List.copyOf(parts));
    }
    static List<Entry> catalog(List<String> providers){
        var entries=new ArrayList<Entry>();
        entries.add(topic(Section.GETTING_STARTED,"start.first",
                part("first.power","first.power.body"),
                part("first.manufacturing","first.manufacturing.body"),
                part("first.workshop","first.rule"),
                part("first.automation_settings","first.automation_settings.body"),
                part("first.expand","first.next")));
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
        entries.add(topic(Section.HARDWARE,"hardware.resource_interface",
                part("hardware.resource_interface.connect_heading","hardware.resource_interface.connect"),
                part("hardware.resource_interface.configure_heading","hardware.resource_interface.configure"),
                part("hardware.resource_interface.preview_heading","hardware.resource_interface.preview")));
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
            if(input.systemOnly()){
                String id="input."+measurementArticleKey(input);
                entries.add(new Entry(Section.SENSORS,group(input),id,measurement(input),text(id),null,"",
                        List.of(),List.of(),List.of(part("how",id+".how"),part("try",id+".try"))));
                continue;
            }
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
                        case MANUFACTURING -> List.of("mainframe:material_synthesiser","mainframe:induction_furnace",
                                "mainframe:mineral_extractor","mainframe:industrial_press","mainframe:laser_fabricator");
                        case EDIT,PROGRAMS -> List.of("mainframe:ram");
                        case DEVICES -> List.of("mainframe:network_controller","mainframe:sensor","mainframe:actuator");
                        case PORT -> List.of("mainframe:resource_interface");default -> List.of();
                    },List.of(),app==StationScreenBase.App.HELP?List.of(part("app.help.opening","app.help.opening.body"),
                            part("app.help.readings","app.help.readings.body")):
                    List.of(part("requires",id+".requires"),
                            part(app==StationScreenBase.App.MANUFACTURING?"app.manufacturing.transfer_heading":"upgrade",id+".upgrade"),
                            part(switch(app){
                                case HARDWARE -> "app.hardware.fault_heading";
                                case MINING -> "app.mining.progress_heading";
                                default -> "workload";
                            },"demand."+name))));
        }
        entries.add(new Entry(Section.HARDWARE,"hardware","production.partitions",text("production.partitions"),text("production.partitions.body"),null,"",
                List.of("mainframe:drive_controller","mainframe:drive_platter"),List.of(),List.of(part("how","production.partitions.use"))));
        for(String machine:List.of("material_synthesiser","induction_furnace")){
            String id="production."+machine;
            entries.add(new Entry(Section.HARDWARE,"hardware",id,Component.translatable("block.mainframe."+machine).getString(),
                    text(id),null,"",List.of("mainframe:"+machine),List.of(),
                    machine.equals("induction_furnace")?List.of(part("how",id+".use"),
                            part("production.induction_furnace.recovery_heading","production.induction_furnace.recovery"),
                            part("power_processing",id+".work"),part("expanding_production",id+".expand")):
                            List.of(part("how",id+".use"),part("production.material_synthesiser.processing_heading",id+".work"))));
        }
        entries.add(new Entry(Section.HARDWARE,"hardware","production.mineral_extractor",
                Component.translatable("block.mainframe.mineral_extractor").getString(),
                text("production.mineral_extractor"),null,"",List.of("mainframe:mineral_extractor"),List.of(),
                List.of(part("how","production.mineral_extractor.use"),
                        part("power_processing","production.mineral_extractor.work"),
                        part("production.mineral_extractor.materials_heading","production.mineral_extractor.materials"))));
        entries.add(new Entry(Section.HARDWARE,"hardware","production.recovery",
                text("production.recovery"),text("production.recovery.body"),null,"",
                List.of("mainframe:thermal_regulator","mainframe:resonance_controller",
                        "mainframe:reagent_injector","mainframe:attachment_connector",
                        "mainframe:mineral_flux","mainframe:cinder_salts"),List.of(),
                List.of(part("needs","production.recovery.equipment"),
                        part("production.recovery.mount_heading","production.recovery.mount"),
                        part("production.recovery.modes_heading","production.recovery.modes"),
                        part("production.recovery.reagents_heading","production.recovery.reagents"),
                        part("production.recovery.waiting_heading","production.recovery.waiting"))));
        for(String machine:List.of("industrial_press","laser_fabricator")){
            String id="production."+machine;
            entries.add(new Entry(Section.HARDWARE,"hardware",id,Component.translatable("block.mainframe."+machine).getString(),
                    text(id),null,"",List.of("mainframe:"+machine),List.of(),List.of(part("how",id+".use"),part("power_processing",id+".work"))));
        }
        entries.add(new Entry(Section.HARDWARE,"hardware","production.io",text("production.io"),text("production.io.body"),null,"",
                List.of("mainframe:material_synthesiser","mainframe:induction_furnace"),List.of(),
                List.of(part("how","production.io.use"),part("production.io.buffer_heading","production.io.buffers"))));
        entries.add(new Entry(Section.EXAMPLES,"examples","production.line",text("production.line"),text("production.line.body"),null,"",
                List.of("mainframe:material_synthesiser","mainframe:induction_furnace"),List.of("minecraft:iron_ore","minecraft:copper_ore"),
                List.of(part("how","production.line.use"),part("try","production.line.buffers"))));
        entries.add(new Entry(Section.APPLICATIONS,"applications","tablet",text("tablet"),text("tablet.body"),null,"",
                List.of("mainframe:tablet","mainframe:communications_array"),List.of(),
                List.of(part("requires","tablet.requires"),part("cpu.construction","tablet.array"),
                        part("upgrade","tablet.upgrade",HardwareSurvey.BLOCKS_PER_ANTENNA,
                                HardwareSurvey.BLOCKS_PER_ANTENNA*HardwareSurvey.MAX_ANTENNAS_PER_ARRAY))));
        entries.sort(java.util.Comparator.comparingInt((Entry entry)->REFERENCE_RANKS.getOrDefault(entry.id(),Integer.MAX_VALUE))
                .thenComparing(Entry::title,String.CASE_INSENSITIVE_ORDER).thenComparing(Entry::id));
        return List.copyOf(entries);
    }
    private DesktopReference(){}
}
