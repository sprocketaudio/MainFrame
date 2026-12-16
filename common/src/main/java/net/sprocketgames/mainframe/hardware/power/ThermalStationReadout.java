package net.sprocketgames.mainframe.hardware.power;

import java.util.*;
import static net.sprocketgames.mainframe.hardware.power.ThermalMeasurements.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.sprocketgames.mainframe.core.StarterRule.Input;
import net.sprocketgames.mainframe.core.StarterRule.Reading;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.sprocketgames.mainframe.hardware.HardwareDiagnosis;
import net.sprocketgames.mainframe.manufacturing.ProductionCatalogue;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

public final class ThermalStationReadout {
    private ThermalStationReadout(){}
    public static BlockPos controlTarget(ServerLevel world,BlockPos pos,UUID actor){
        var node=ThermalStations.member(world,pos);
        if(node==null)return pos;
        return node.permitted(actor) && node.assembly.allowed(world,actor) && node.assembly.allowed(world,node.owner)
                ?node.getBlockPos():null;
    }
    public static void actuator(ServerLevel world,BlockPos device,BlockPos target,boolean attached){
        if(world.getServer().isSameThread())ThermalStations.mount(world,device,target,attached);
    }
    public static Class<? extends Block> blockClass(){return ThermalStationBlock.class;}
    public static Class<? extends Block> finClass(){return SupplyBlock.CoolingFin.class;}
    public static long[] inspect(ServerLevel world,BlockPos pos,UUID viewer){
        if(LoadedWorld.blockEntity(world,pos) instanceof ThermalStationNode port && port.permitted(viewer)){
            if(port.kind()==ThermalStationBlock.Kind.OUTPUT)
                return new long[]{OUTLET_JACK,port.deliveryTick==world.getGameTime()?port.sent:0};
            if(port.kind()==ThermalStationBlock.Kind.FUEL){
                var fuel=ThermalStationNode.fuel(port.inventory.getItem(0));
                return new long[]{INPUT_BIN,fuel==null?-1:fuel.ordinal(),port.queuedCount()};
            }
        }
        return ThermalMeasurements.inspect(world,pos,viewer);
    }
    private static final int OUTLET_JACK=5,INPUT_BIN=6;
    static String count(long value){return String.format(Locale.US,"%,d",value);}
    static String decimal(long value){
        if(value==NA)return "·";
        if(Math.abs(value)<50)return "0.0";
        return String.format(Locale.US,"%,.1f",java.math.BigDecimal.valueOf(value,3));
    }
    static String percent(long value){return decimal(value*10);}
    static Component fuel(long id){
        if(id==ThermalPlant.Fuel.CHARCOAL_BLOCK.ordinal())return tr("charcoal_block");
        return id<0?tr("none"):ProductionCatalogue.stack(ThermalPlant.Fuel.values()[(int)id].item,1).getHoverName();
    }
    static Component medium(long kind){
        return Component.translatable(kind==3?"mainframe.thermal.mixed":kind==2?"fluid.mainframe.steam":
                kind==1?"block.minecraft.water":"mainframe.thermal.none");
    }
    static net.minecraft.network.chat.MutableComponent tr(String key,Object... args){
        return Component.translatable("mainframe.thermal."+key,args);
    }
    private static final int AMBER=HardwareDiagnosis.Severity.WARNING.colour() & 0xffffff;
    static Component warning(String key){return tr(key).withColor(AMBER);}
    static Component condensationStatus(long change){
        return change<0?warning("condensing"):tr("reheating").withStyle(ChatFormatting.GREEN);
    }
    static boolean changingSteam(long[] v){
        return v[MEDIUM]==2 && v[CONDENSATION]>0 && v[PHASE_CHANGE]!=0;
    }
    static Component status(long[] v){
        if(v[KIND]==CHAMBER && changingSteam(v))return condensationStatus(v[PHASE_CHANGE]);
        return equipmentStatus(v);
    }
    // A cooling circuit can still have a disabled or unfuelled boiler.
    static Component boilerNotice(long[] v){
        if(!changingSteam(v))return null;
        return switch(STATUS.get((int)v[STATE])){
            case "burning","heating" -> v[FEED_POWER]>0?equipmentStatus(v):null;
            default -> equipmentStatus(v);
        };
    }
    private static Component equipmentStatus(long[] v){
        String key=STATUS.get((int)v[STATE]);
        if(v[KIND]==ARRAY && v[BUFFER_LIMIT]!=0 && v[OUTPUT_LIMIT]==0)key="full";
        if(v[KIND]==CHAMBER){
            if(vaporised(v))return tr("vaporised",decimal(VAPORISATION_TARGET)).withStyle(ChatFormatting.GREEN);
            if(v[FEED_POWER]>0)key="replenishing";
            else if(key.equals("burning") && v[FIRED]==0 && v[HEAT]>0)key="residual";
            else if(key.equals("burning") && v[HEAT]>0){
                if(v[MEDIUM]==2)key="heating_steam";
                else if(v[MEDIUM]==1)key="heating_water";
            }
        }
        return switch(key){
            case "generating","heating","burning","heating_water","heating_steam","vaporising","replenishing","residual" -> tr(key).withStyle(ChatFormatting.GREEN);
            case "disabled","signal","hot","full","forming","commissioning" -> tr(key).withStyle(ChatFormatting.GRAY);
            case "unsafe_loop","incomplete","duplicate_output" -> tr(key).withStyle(ChatFormatting.RED);
            default -> warning(key);
        };
    }
    // Samples are in thousandths. Keep a gap that rounds to 0.0 or 0.1 °C neutral.
    static Component temperature(long value,long other){
        var text=tr("degrees",decimal(value));
        if(value==NA || other==NA || Math.abs(value-other)<150)return text;
        return text.withStyle(value>other?ChatFormatting.GOLD:ChatFormatting.AQUA);
    }
    static String change(long before,long after){
        long difference=after-before;
        return (difference>=50?"+":"")+decimal(difference);
    }
    record Temperatures(Component first,Component second,String delta){
        Component flowLine(){return tr("flow_pair",first,second,delta);}
    }
    static Temperatures sides(long[] v){
        var hot=temperature(v[HOT],v[COLD]);
        var cold=temperature(v[COLD],v[HOT]);
        if(v[KIND]==ARRAY){
            hot=tr("hot_side",medium(v[HOT_MEDIUM]),hot);
            cold=tr("cold_side",medium(v[COLD_MEDIUM]),cold);
        }
        return new Temperatures(hot,cold,decimal(v[HOT]-v[COLD]));
    }
    // The conversion tick still carries the last Water pass's status, but the tank is already Steam.
    static boolean vaporised(long[] v){
        return v[KIND]==CHAMBER && v[MEDIUM]==2 && STATUS.get((int)v[STATE]).equals("vaporising");
    }
    // Keep a partial transition between 0.1% and 99.9% at the panel's precision.
    static long phaseDisplay(long progress){
        return progress>0 && progress<10000?Math.clamp(progress,10,9990):progress;
    }
    static Temperatures path(long[] v){
        long in=boilerTemperature(v,INLET),out=boilerTemperature(v,OUTLET);
        return new Temperatures(tr("inlet",medium(v[MEDIUM]),temperature(in,out)),
                tr("outlet",temperature(out,in)),change(in,out));
    }
    static Temperatures branches(long[] v){
        long supply=tankTemperature(v,v[8]),returned=tankTemperature(v,v[9]);
        return new Temperatures(tr("supply",temperature(supply,returned)),
                tr("return",temperature(returned,supply)),change(supply,returned));
    }
    public static List<Component> lines(long[] v){
        if(v.length<2)return List.of();
        var lines=new ArrayList<Component>();
        switch((int)v[KIND]){
            case OUTLET_JACK -> lines.add(tr("jack",count(v[1]),count(ThermalPlant.OUTPUT_RATE)));
            case INPUT_BIN -> lines.add(v[1]<0?tr("empty_input"):tr("queued",fuel(v[1]),count(v[2])));
            case BANK -> {
                if(v[OBSTRUCTED]==1)lines.add(warning("blocked_fin"));
                if(v[JUNCTION]==NA)lines.add(tr("bank_idle").withStyle(ChatFormatting.GRAY));
                else{
                    lines.add(tr("bank",decimal(v[JUNCTION])));
                    lines.add(tr("bank_parts",count(v[CONTACTS]),count(v[FINS])));
                    if(v[RECEIVED]>0)lines.add(tr("absorbed",decimal(v[RECEIVED])));
                    if(v[RETURNED]>0)lines.add(tr("returned",decimal(v[RETURNED])));
                    if(v[AMBIENT]>0)lines.add(tr("bank_air",decimal(v[AMBIENT])));
                }
            }
            case CELL -> {
                if(v[HOT]==NA)return List.of(warning("two_loops"));
                var pair=sides(v);
                lines.add(tr("local_pair",pair.first(),pair.second(),pair.delta()));
                lines.add(tr("cell_output",count(v[GENERATION])));
                if(v[EFFICIENCY]!=NA)lines.add(tr("efficiency",percent(v[EFFICIENCY])));
                if(paused(v))lines.add(status(v));
            }
            case CHAMBER -> {
                lines.add(status(v));
                var notice=boilerNotice(v);
                if(notice!=null)lines.add(notice);
                lines.add(tr("chamber_fuel",decimal(v[INTERNAL]),fuel(v[FUEL])));
                if(v[INLET]!=NA)lines.add(path(v).flowLine());
                else if(v[TANK_TEMPERATURE]!=NA)lines.add(tr("fluid_temperature",decimal(boilerTemperature(v,TANK_TEMPERATURE))));
                if(v[CONDENSATION]>0)lines.add(tr("condensation_amount",percent(phaseDisplay(v[CONDENSATION]))));
                if(v[HEAT]>0 || v[INLET]!=NA)lines.add(tr("heat",decimal(v[HEAT])));
                if(v[FEED_POWER]>0)lines.add(tr("feed",count(v[BUFFERED]),count(ThermalStationNode.FEED_CAPACITY),count(v[PRODUCED])));
            }
            case ARRAY -> {
                lines.add(status(v));
                lines.add(tr("generation",count(v[GENERATION]),count(v[DELIVERY])));
                if(v[HOT]!=NA){
                    var pair=sides(v);
                    lines.add(tr("side_pair",pair.first(),pair.second()));
                    lines.add(tr("delta",pair.delta()));
                }
                limitations(v,lines);
            }
            default -> lines.add(status(v));
        }
        return lines;
    }
    static void limitations(long[] v,List<Component> lines){
        if(v[OUTPUT_LIMIT]!=0 && v[DELIVERY]>=v[OUTPUT] && v[OUTPUT]>0)lines.add(warning("max_output"));
        if(v[MEASURED]<v[INSTALLED] && v[MEASURED]>0)lines.add(warning("partial"));
        if(v[COMMISSIONING]!=0 && !STATUS.get((int)v[STATE]).equals("commissioning"))lines.add(tr("commissioning"));
    }
    static Component cooling(String key,Object... args){return Component.translatable("mainframe.cooling."+key,args);}
    static Component circulation(long[] v){
        if(v[4]>0)return cooling("active",count(v[4])).copy().withStyle(ChatFormatting.GREEN);
        if(v[1]<v[5])return cooling("low").copy().withColor(AMBER);
        return cooling("idle").copy().withStyle(ChatFormatting.GRAY);
    }
    static Component contents(long[] v){
        return cooling(v[1]==0?"empty":v[7]==1?"steam_inventory":"inventory",count(v[1]),count(v[2]));
    }
    public static List<Component> coolingLines(long[] v){
        if(v.length==0)return List.of();
        if(v[0]==1 && (v.length==8 || v.length>=11)){
            var lines=new ArrayList<Component>();
            lines.add(contents(v));
            if(v[1]>0)lines.add(cooling("temperature",decimal(tankTemperature(v,v[3]))));
            lines.add(circulation(v));
            if(v.length>TANK_CHANGE && v[TANK_CONDENSATION]>0){
                if(v[TANK_CHANGE]!=0)lines.add(condensationStatus(v[TANK_CHANGE]));
                lines.add(tr("condensation_amount",percent(phaseDisplay(v[TANK_CONDENSATION]))));
            }
            if(v.length>=11 && v[8]!=NA)lines.add(branches(v).flowLine());
            lines.add(cooling("reserve",count(v[5])));
            if(v[4]>0 && v[6]>0)lines.add(cooling("surface",decimal(v[6])));
            return lines;
        }
        if(v[0]==2 && v.length>=4){
            long temperature=v[3]==0 && v.length>PIPE_PROGRESS?displayedWater(v[2],v[PIPE_PROGRESS]):v[2];
            return List.of(cooling(v[3]==1?"steam_flow":"water_flow",decimal(v[1]),decimal(temperature)));
        }
        var state=cooling("status."+v[0]).copy();
        return List.of(v[0]==10 || v[0]==3 || v[0]==9?state.withStyle(ChatFormatting.GRAY):state.withColor(AMBER));
    }
    public static void discover(ServerLevel world,BlockPos pos,UUID viewer,Set<Input> inputs){
        ThermalMeasurements.discover(world,pos,viewer,inputs);
    }
    public static Reading read(ServerLevel world,BlockPos pos,UUID viewer,Input input){
        return ThermalMeasurements.read(world,pos,viewer,input);
    }
}
