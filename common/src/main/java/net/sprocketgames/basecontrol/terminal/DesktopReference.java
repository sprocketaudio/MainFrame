package net.sprocketgames.basecontrol.terminal;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.sprocketgames.basecontrol.core.LogicProgram;
import net.sprocketgames.basecontrol.core.StarterRule.Input;

/** Descriptions reference the same input, node and application identities as the running desktop. */
final class DesktopReference {
    enum Section { ALL, SENSORS, ACTUATORS, INTEGRATIONS, NODES, EXAMPLES, APPLICATIONS }
    record Entry(Section section,String group,String id,String title,String text,Input input,String action,
                 List<String> equipment,List<String> resources,List<Part> parts) {
        String searchText(){
            var words=new StringBuilder(title).append(' ').append(text).append(' ').append(id).append(' ').append(DesktopReference.text(group));
            for(var part:parts)words.append(' ').append(part.body);
            for(String item:equipment)words.append(' ').append(DesktopResource.lookup("item",item).label());
            for(String id:resources)words.append(' ').append(DesktopResource.lookup(resourceFamily(this),id).label());
            return words.toString().toLowerCase(Locale.ROOT);
        }
    }
    record Part(String heading,String body){}
    private static Part part(String heading,String key){return new Part(heading,text(key));}
    static String key(Enum<?> value){return value.name().toLowerCase(Locale.ROOT);}
    static String text(String key,Object... args){return Component.translatable("basecontrol.help."+key,args).getString();}
    static String measurement(Input input){return Component.translatable("gui.basecontrol.input."+input.ordinal()).getString();}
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
            case STORED_FLUID,FLUID_CAPACITY,FLUID_PERCENT,FLUID_FLOW -> "fluids";
            case MEKANISM_CHEMICAL,MEKANISM_CHEMICAL_FLOW,CHEMICAL_CAPACITY,CHEMICAL_PERCENT -> "chemicals";
            case PLAYER_NEARBY,REDSTONE_INPUT -> "environment";
            case CREATE_RPM -> "rotation";
            default -> "computer";
        };
    }
    private static List<String> equipment(Input input,List<String> providers){
        return switch(input){
            case ITEM_COUNT -> providers.contains("mekanism")?List.of("minecraft:chest","minecraft:barrel","mekanism:basic_energy_cube"):List.of("minecraft:chest","minecraft:barrel");
            case STORED_FE,FE_CAPACITY,FE_PERCENT -> providers.contains("mekanism")?List.of("basecontrol:power_controller","mekanism:basic_energy_cube"):List.of("basecontrol:power_controller");
            case MEKANISM_JOULES -> List.of("mekanism:basic_energy_cube");
            case STORED_FLUID,FLUID_CAPACITY,FLUID_PERCENT -> List.of("basecontrol:water_cooler");
            case ITEM_FLOW,FLUID_FLOW,ENERGY_FLOW,MEKANISM_CHEMICAL_FLOW -> List.of("basecontrol:resource_interface");
            case MEKANISM_CHEMICAL,CHEMICAL_PERCENT,CHEMICAL_CAPACITY -> List.of("mekanism:basic_chemical_tank");
            case AE2_MONITOR_ITEMS -> List.of("ae2:storage_monitor");
            case CREATE_RPM -> List.of("create:shaft");
            case PLAYER_NEARBY -> List.of("basecontrol:sensor","minecraft:stone");
            case REDSTONE_INPUT -> List.of("minecraft:redstone_block");
            default -> List.of("basecontrol:cpu_control");
        };
    }
    private static String equipmentText(Input input){
        return switch(input){
            case ITEM_FLOW,FLUID_FLOW,ENERGY_FLOW,MEKANISM_CHEMICAL_FLOW -> "flow";
            case AE2_MONITOR_ITEMS -> "ae2";
            case MEKANISM_JOULES -> "joules";
            case PLAYER_NEARBY -> "players";
            case REDSTONE_INPUT -> "redstone";
            default -> group(input);
        };
    }
    static List<Entry> catalog(List<String> providers){
        var entries=new ArrayList<Entry>();
        for(var input:Input.values()){
            String mod=provider(input);
            if(!mod.isEmpty() && !providers.contains(mod))continue;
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
            entries.add(new Entry(Section.SENSORS,group,id,measurement(input),text(id),input,"",equipment(input,providers),resources,List.copyOf(parts)));
        }
        for(String action:List.of("redstone","gate")){
            var equipment=action.equals("gate")?List.of("basecontrol:actuator","basecontrol:resource_interface"):List.of("basecontrol:actuator","minecraft:redstone_lamp","minecraft:piston");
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
            entries.add(new Entry(Section.NODES,"nodes",id,Component.translatable("basecontrol.station.node."+key(kind)).getString(),text(id),null,"",
                    kind==LogicProgram.Kind.TREND?List.of("basecontrol:drive_controller","basecontrol:drive_platter"):List.of(),List.of(),
                    List.of(part("settings_heading",id+".settings"),part("try",id+".try"),part("missing","missing."+ (kind==LogicProgram.Kind.CLOCK?"clock":"signal")))));
        }
        for(String name:List.of("light","stock","generator","filter","cycle","fall")){
            String id="example."+name;
            List<String> gear=switch(name){
                case "light" -> List.of("basecontrol:sensor","basecontrol:actuator","minecraft:redstone_lamp");
                case "stock" -> List.of("minecraft:barrel","minecraft:oak_log","basecontrol:sensor","basecontrol:actuator");
                case "generator" -> List.of("minecraft:coal","basecontrol:sensor","basecontrol:actuator");
                case "filter" -> List.of("basecontrol:resource_interface","minecraft:gold_ingot","minecraft:iron_ingot");
                case "cycle" -> List.of("basecontrol:actuator","minecraft:piston");
                default -> List.of("basecontrol:drive_controller","basecontrol:drive_platter","minecraft:redstone_lamp");
            };
            entries.add(new Entry(Section.EXAMPLES,"examples",id,text(id),text(id+".intro"),null,"",gear,List.of(),
                    List.of(part("needs",id+".needs"),part("settings_heading",id+".body"),part("expect",id+".result"))));
        }
        for(var app:StationScreenBase.App.values()){
            String name=key(app),id="app."+name;
            entries.add(new Entry(Section.APPLICATIONS,"applications",id,Component.translatable("basecontrol.station."+name).getString(),
                    text(id),null,"",switch(app){
                        case ANALYTICS -> List.of("basecontrol:drive_controller","basecontrol:drive_platter");
                        case EDIT,PROGRAMS -> List.of("basecontrol:ram");
                        case DEVICES -> List.of("basecontrol:network_controller","basecontrol:sensor","basecontrol:actuator");
                        case PORT -> List.of("basecontrol:resource_interface");default -> List.of();
                    },List.of(),List.of(part("requires",id+".requires"),part("upgrade",id+".upgrade"),part("workload","demand."+name))));
        }
        entries.add(new Entry(Section.APPLICATIONS,"applications","tablet",text("tablet"),text("tablet.body"),null,"",
                List.of("basecontrol:tablet","basecontrol:communications_array"),List.of(),
                List.of(part("requires","tablet.requires"),part("upgrade","tablet.upgrade"),part("workload","tablet.demand"))));
        entries.sort(java.util.Comparator.comparing(Entry::title,String.CASE_INSENSITIVE_ORDER).thenComparing(Entry::id));
        return List.copyOf(entries);
    }
    private DesktopReference(){}
}
