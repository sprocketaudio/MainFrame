package net.sprocketgames.basecontrol.terminal;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.sprocketgames.basecontrol.core.StarterRule.Input;
import net.sprocketgames.basecontrol.hardware.ControlRoomLibrary.*;
import net.sprocketgames.basecontrol.hardware.power.PowerSystem;

final class DashboardTemplates {
    private final List<Widget> widgets=new ArrayList<>();

    static Board apply(String id,Board board){
        var layout=new DashboardTemplates();
        int height=switch(id){
            case "blank" -> 144;
            case "computer" -> layout.computer();
            case "energy" -> layout.energy();
            case "stock" -> layout.stock();
            case "machine" -> layout.machine();
            default -> throw new IllegalArgumentException("Unknown template: "+id);
        };
        return Scheme.DEFAULT.apply(board.edit(board.name(),id.equals("blank")?240:320,height,layout.widgets));
    }

    private void heading(String template){
        widgets.add(new Widget(Kind.TEXT,6,4,308,26,label("template."+template),null,null,"",0,1)
                .appearance(Format.DEFAULT.lettering(2,Alignment.LEFT)));
    }

    private static String label(String key){return Component.translatable("basecontrol.station."+key).getString();}
    private static Format source(Input input){return source(input,"",false);}
    private static Format source(Input input,String resource,boolean usedCapacity){
        return Format.DEFAULT.withHint(new SourceHint(input,resource,usedCapacity));
    }
    private void tile(Kind kind,String name,int x,int y,int w,int h,long maximum,Format format){
        tile(kind,name,x,y,w,h,maximum,format,null,null);
    }
    private void tile(Kind kind,String name,int x,int y,int w,int h,long maximum,Format format,Long warning,Long critical){
        widgets.add(new Widget(kind,x,y,w,h,label("tile."+name),null,null,"",0,maximum,0,warning,critical,format));
    }
    private int computer(){
        heading("computer");
        tile(Kind.GAUGE,"cpu",6,32,128,88,10000,source(Input.CPU_WORK,"",true));
        var temperature=source(Input.CPU_TEMPERATURE).toggle(DisplayOption.WARN_ABOVE).toggle(DisplayOption.CRITICAL_ABOVE);
        long throttle=PowerSystem.THROTTLE_START;
        tile(Kind.VALUE,"temperature",138,32,176,54,100,temperature,throttle*9/10-1,throttle);
        tile(Kind.VALUE,"supply",138,90,176,30,64,source(Input.CPU_SUPPLY));
        tile(Kind.BAR,"memory",6,124,152,46,100,source(Input.CPU_FREE_RULES,"",true));
        tile(Kind.BAR,"recording_used",162,124,152,46,100,source(Input.CPU_FREE_STORAGE,"",true));
        return 176;
    }
    private int energy(){
        heading("energy");
        tile(Kind.BAR,"battery",6,32,308,70,10000,source(Input.FE_PERCENT),3000L,1000L);
        tile(Kind.VALUE,"stored_energy",6,106,184,48,1,source(Input.STORED_FE).numbers(-1,true,true,20));
        tile(Kind.STATUS,"reserve",194,106,120,48,3000,source(Input.FE_PERCENT),3000L,1000L);
        tile(Kind.VALUE,"incoming_energy",6,158,152,38,1,source(Input.ENERGY_FLOW));
        tile(Kind.VALUE,"outgoing_energy",162,158,152,38,1,source(Input.ENERGY_FLOW));
        return 202;
    }
    private int stock(){
        heading("stock");
        stockRow(32,"iron","minecraft:iron_ingot");
        stockRow(81,"copper","minecraft:copper_ingot");
        tile(Kind.VALUE,"deliveries",6,130,152,47,1,source(Input.ITEM_FLOW));
        tile(Kind.BAR,"tank_level",162,130,152,47,10000,source(Input.FLUID_PERCENT));
        return 183;
    }
    private void stockRow(int y,String metal,String item){
        widgets.add(new Widget(Kind.ICON,6,y,44,45,"",null,null,item,0,1)
                .appearance(Format.DEFAULT.toggle(DisplayOption.HIDE_TITLE)));
        var stock=source(Input.ITEM_COUNT,item,false);
        tile(Kind.VALUE,metal+"_stock",54,y,142,45,1,stock);
        tile(Kind.STATUS,"in_stock",200,y,114,45,1,stock,null,1L);
    }
    private int machine(){
        heading("machine");
        var enable=source(Input.REDSTONE_INPUT).tones(new Colours(null,0xff74827e,null));
        tile(Kind.STATUS,"enable_signal",6,32,100,47,1,enable,1L,null);
        tile(Kind.STATUS,"feed_stock",6,83,100,47,1,source(Input.ITEM_COUNT),null,1L);
        tile(Kind.VALUE,"throughput",110,32,204,47,1,source(Input.ITEM_FLOW));
        tile(Kind.INDICATOR,"line_override",110,83,204,47,1,Format.DEFAULT);
        tile(Kind.TOGGLE,"feed_override",6,134,152,46,1,Format.DEFAULT);
        tile(Kind.PULSE,"pulse_output",162,134,152,46,1,Format.DEFAULT);
        return 186;
    }
}
