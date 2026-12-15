package net.sprocketgames.mainframe.hardware.power;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.ThermalPlant;
import net.sprocketgames.mainframe.hardware.CpuInspectionPacket.Row;
import net.sprocketgames.mainframe.hardware.CpuInspectionPacket.Tone;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import static net.sprocketgames.mainframe.hardware.power.ThermalMeasurements.*;
import static net.sprocketgames.mainframe.hardware.power.ThermalStationReadout.*;

/** Rows for the existing local inspection window. */
public final class ThermalPanel {
    private final List<Row> rows;
    private ThermalPanel(List<Row> rows){this.rows=rows;}

    public static boolean fill(ServerLevel world,BlockPos pos,UUID viewer,List<Row> rows){
        var block=world.getBlockState(pos).getBlock();
        if(block instanceof ReservoirBlock tank && tank.hasMachineMenu(world.getBlockState(pos))){
            if(!(world.getBlockEntity(pos) instanceof ReservoirNode node) || !AccessPolicy.canUse(node.owner,viewer))return false;
            var v=ReservoirNetwork.reservoirPanel(world,pos,viewer);
            if(v.length==0)return false;
            rows.addAll(reservoir(v));
            return true;
        }
        if(!(block instanceof ThermalStationBlock))return false;
        var v=ThermalMeasurements.inspect(world,pos,viewer);
        if(v.length==0)return false;
        rows.addAll(station(v));
        return true;
    }

    static List<Row> reservoir(long[] v){
        var rows=new ArrayList<Row>();
        var panel=new ThermalPanel(rows);
        if(v.length>=11)panel.tank(v);
        else panel.line(v[0]==10?tr("forming"):warning("incomplete"));
        return rows;
    }

    public static List<Row> station(long[] v){
        var rows=new ArrayList<Row>();
        var panel=new ThermalPanel(rows);
        panel.line(status(v));
        if(v[KIND]==CHAMBER)panel.boiler(v);
        if(v[KIND]==ARRAY)panel.array(v);
        return rows;
    }

    private void section(String name){rows.add(new Row(false,Tone.SECTION,"",tr(name)));}
    private void line(Component text){rows.add(new Row(false,Tone.VALUE,"",text));}
    private void field(String key,Component value){rows.add(new Row(false,Tone.VALUE,"mainframe.thermal."+key,value));}
    private void pair(Component left,Component right){rows.add(new Row(false,Tone.PAIR,"",left,null,right));}
    private void flow(Temperatures pair){rows.add(new Row(false,Tone.FLOW,"",pair.first(),null,pair.second()));}
    private void bar(double value,double total){
        if(total>0)rows.add(new Row(false,Tone.METER,"",Component.literal(Double.toString(Math.clamp(value/total,0,1)))));
    }
    private void phaseBar(String key,long progress){
        long shown=phaseDisplay(progress);
        field(key,tr("percent",percent(shown)));
        bar(shown,10000);
    }
    private void boiler(long[] v){
        var notice=boilerNotice(v);
        if(notice!=null)line(notice);
        section("fuel_title");
        var fuelId=v[FUEL]>=0?v[FUEL]:v[QUEUED];
        if(v[FUEL]>=0){
            var current=ThermalPlant.Fuel.values()[(int)v[FUEL]];
            String id=current.item;
            if(current==ThermalPlant.Fuel.CHARCOAL_BLOCK){
                id="minecraft:charcoal";
                for(var item:BuiltInRegistries.ITEM.getTagOrEmpty(PowerRegistration.CHARCOAL_BLOCKS)){
                    id=BuiltInRegistries.ITEM.getKey(item.value()).toString();break;
                }
            }
            rows.add(new Row(false,Tone.FUEL,id,fuel(v[FUEL]),null,tr("fuel_time",decimal(v[SECONDS]))));
            bar(v[SECONDS]*20,1000L*current.ticks);
        }else field("in_firebox",tr("none"));
        field("queued_fuel",v[QUEUED]<0?tr("none"):tr("stack",fuel(v[QUEUED]),count(v[QUEUED_COUNT])));
        section("thermal_title");
        field("internal",tr("degrees",decimal(v[INTERNAL])).withStyle(ChatFormatting.GOLD));
        if(v[INLET]!=NA){
            var temperatures=path(v);
            flow(temperatures);
            pair(tr("delta",temperatures.delta()),tr("flow",decimal(v[FLOW])));
        }else{
            if(v[MEDIUM]>0)field("medium",medium(v[MEDIUM]));
            if(v[TANK_TEMPERATURE]!=NA)field("average",tr("degrees",decimal(boilerTemperature(v,TANK_TEMPERATURE))));
            if(v[CONNECTED]!=0)field("circulation",tr("flow_rate",decimal(v[FLOW])));
        }
        if(vaporising(v))field("vaporisation_target",tr("degrees",decimal(VAPORISATION_TARGET)));
        else if(v[LIMIT]!=NA && v[USABLE]!=0)field("limit",tr("degrees",decimal(v[LIMIT])));
        section("heat_title");
        pair(tr("combustion",decimal(v[FIRED])),tr("heat_delivered",decimal(v[HEAT])));
        if(fuelId>=0 && v[USABLE]!=0){
            int capacity=ThermalPlant.Fuel.values()[(int)fuelId].heat;
            pair(tr("fire_capacity",count(capacity)),tr("util",count(Math.round(v[FIRED]/(10.0*capacity)))));
            bar(v[FIRED],capacity*1000L);
        }
        if(v[CONDENSATION]>0)phaseBar("condensation",v[CONDENSATION]);
        else if(v[PROGRESS]!=NA && (v[MEDIUM]==1 || vaporised(v)))
            phaseBar("progress",v[MEDIUM]==1?Math.min(v[PROGRESS],9990):v[PROGRESS]);
        if(v[BUFFERED]==0 && (v[FEED]==0 || v[MEDIUM]!=2) && v[FEED_POWER]==0)return;
        section("feed_title");
        pair(tr("feed_water",count(v[BUFFERED]),count(ThermalStationNode.FEED_CAPACITY)),
                tr("steam_rate",count(v[PRODUCED])));
        bar(v[BUFFERED],ThermalStationNode.FEED_CAPACITY);
        if(v[FEED]==0)line(warning("feed_missing"));
        else if(v[SPACE]==NA)line(tr("feed_steam"));
        else{
            field("steam_tank",tr("volume",count(v[TANK_CAPACITY]-v[SPACE]),count(v[TANK_CAPACITY])));
            bar(v[TANK_CAPACITY]-v[SPACE],v[TANK_CAPACITY]);
            if(v[SPACE]==0)line(tr("feed_full"));
            else if(v[BUFFERED]==0 && v[FEED_POWER]==0)line(tr("feed_empty"));
            else{
                pair(tr("feed_room",count(v[SPACE])),tr("next",percent(v[NEXT])));
                bar(v[NEXT],10000);
                if(v[FEED_POWER]>0)pair(tr("reheat",decimal(v[HEAT]-v[FEED_POWER])),tr("feed_heat",decimal(v[FEED_POWER])));
            }
        }
    }
    private void array(long[] v){
        var notes=new ArrayList<Component>();
        limitations(v,notes);
        notes.forEach(this::line);
        section("generation_title");
        field("generated",tr("rate",count(v[GENERATION])).withStyle(ChatFormatting.GREEN));
        field("delivered",tr("rate",count(v[DELIVERY])));
        if(!paused(v))field("available",tr("rate",count(v[POTENTIAL])));
        field("installed_output",tr("rate",count(v[OUTPUT])));
        field("fill",tr("buffer",count(v[STORED]),count(ThermalPlant.BUFFER)));
        bar(v[STORED],ThermalPlant.BUFFER);
        if(v[HOT]!=NA){
            section("thermal_title");
            var temperatures=sides(v);
            pair(temperatures.first(),temperatures.second());
            field("difference_label",tr("degrees",temperatures.delta()));
        }
        section("conversion_title");
        if(v[EFFICIENCY]!=NA)field("converted",tr("percent",percent(v[EFFICIENCY])));
        pair(tr("extracted",decimal(v[DRAWN])),tr("rejected",decimal(v[REJECTED])));
        field("active_cells",tr("cells",count(v[ACTIVE]),count(v[INSTALLED])));
    }
    private void tank(long[] v){
        line(circulation(v));
        section("contents");
        field("fill",contents(v));
        bar(v[1],v[2]);
        field("fill_percent",tr("percent",percent(Math.round(10000.0*v[1]/Math.max(1,v[2])))));
        if(v[1]>0)field("average",tr("degrees",decimal(tankTemperature(v,v[3]))));
        field("reserve",tr("mb",count(v[5])));
        if(v.length>TANK_CHANGE){
            if(v[TANK_CONDENSATION]>0){
                if(v[TANK_CHANGE]!=0)line(condensationStatus(v[TANK_CHANGE]));
                phaseBar("condensation",v[TANK_CONDENSATION]);
            }else if(v[TANK_PROGRESS]!=NA)phaseBar("progress",v[TANK_PROGRESS]);
        }
        if(v[8]==NA)return;
        section("circuit");
        var temperatures=branches(v);
        flow(temperatures);
        field("difference_label",tr("degrees",temperatures.delta()));
        field(v[10]>=0?"gain":"loss",tr("hu",decimal(Math.abs(v[10]))));
        if(v[6]>0)field("circuit_heat",tr("hu",decimal(v[6])));
    }
}
