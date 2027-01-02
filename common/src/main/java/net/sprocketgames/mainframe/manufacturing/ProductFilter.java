package net.sprocketgames.mainframe.manufacturing;

import java.util.List;

/** Product identity is independent of the machine or recipe used to make it. */
public enum ProductFilter {
    ALL(""), CRAFTABLE(""),
    COMPONENTS("integrated_circuit"), CPU("processor"),
    GRAPHICS("graphics_processor"), STORAGE("drive_platter"),
    POWER("battery_cell"), COOLING("cooling_fin"),
    SOFTWARE("cartography_module"), AUGMENTS("blink_augment"),
    OTHER("minecraft:paper");

    public static final List<ProductFilter> OPTIONS=List.of(values());
    public final String icon;
    ProductFilter(String icon){
        this.icon=icon.isEmpty() || icon.contains(":")?icon:"mainframe:"+icon;
    }
    public int bit(){return 1<<ordinal();}
    public static ProductFilter category(String item){
        if(!item.startsWith("mainframe:"))return OTHER;
        String id=item.substring(10);
        if(id.endsWith("_augment"))return AUGMENTS;
        if(id.endsWith("_module"))return SOFTWARE;
        if(id.startsWith("combustion_") || id.startsWith("thermoelectric_"))return POWER;
        return switch(id){
            case "processor","ram","dense_ram","parallel_unit" -> CPU;
            case "graphics_processor","matrix_processor","graphics_capacity" -> GRAPHICS;
            case "drive_platter" -> STORAGE;
            case "cooling_fin","coolant_pipe" -> COOLING;
            case "battery_cell","power_regulator","advanced_power_regulator" -> POWER;
            case "advanced_integrated_circuit","integrated_circuit","dimensional_resonator",
                    "dimensional_transposer","circuit_trace","conductive_plate","circuit_board",
                    "hardware_casing","silicon_wafer","optical_lens" -> COMPONENTS;
            default -> OTHER;
        };
    }
}
